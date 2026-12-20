use std::ffi::c_void;
use std::ptr::NonNull;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

use raw_window_handle::{AndroidDisplayHandle, AndroidNdkWindowHandle, RawDisplayHandle, RawWindowHandle};

use crate::audio::{AudioFrame, AudioProcessor, demo_audio_frame};
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;
use crate::pipelines::NcsPipeline;

struct SharedState {
    params: NcsParams,
    audio: AudioFrame,
    last_audio_at: Option<Instant>,
    width: u32,
    height: u32,
    needs_resize: bool,
}

/// Manages a dedicated render thread driving `NcsPipeline` onto an Android `ANativeWindow`.
pub struct AndroidSurfaceRenderer {
    running: Arc<AtomicBool>,
    state: Arc<Mutex<SharedState>>,
    thread: Option<JoinHandle<()>>,
}

impl AndroidSurfaceRenderer {
    /// # Safety
    /// `native_window` must be a valid pointer returned by `ANativeWindow_fromSurface`
    /// with ownership transferred to this renderer (it will call `ANativeWindow_release`
    /// after dropping the `wgpu::Surface`).
    pub unsafe fn start(native_window: *mut ndk_sys::ANativeWindow, width: u32, height: u32) -> Result<Self, String> {
        let win_non_null = NonNull::new(native_window as *mut c_void)
            .ok_or_else(|| "ANativeWindow pointer was null".to_string())?;
        let win_addr = win_non_null.as_ptr() as usize;

        let running = Arc::new(AtomicBool::new(true));
        let state = Arc::new(Mutex::new(SharedState {
            params: NcsParams::fluid_edge(),
            audio: AudioFrame::default(),
            last_audio_at: None,
            width: width.max(1),
            height: height.max(1),
            needs_resize: false,
        }));

        let running_bg = Arc::clone(&running);
        let state_bg = Arc::clone(&state);

        let thread = std::thread::Builder::new()
            .name("auralis-android-wgpu".to_string())
            .spawn(move || {
                let raw_ptr = win_addr as *mut c_void;
                render_loop(raw_ptr, running_bg, state_bg);
            })
            .map_err(|e| format!("Failed to spawn Android render thread: {e}"))?;

        Ok(Self {
            running,
            state,
            thread: Some(thread),
        })
    }

    pub fn resize(&self, width: u32, height: u32) {
        if let Ok(mut guard) = self.state.lock() {
            guard.width = width.max(1);
            guard.height = height.max(1);
            guard.needs_resize = true;
        }
    }

    pub fn update_params(&self, params: NcsParams) {
        if let Ok(mut guard) = self.state.lock() {
            guard.params = params;
        }
    }

    pub fn update_audio(&self, frame: AudioFrame) {
        if let Ok(mut guard) = self.state.lock() {
            guard.audio = frame;
            guard.last_audio_at = Some(Instant::now());
        }
    }

    pub fn stop(mut self) {
        self.running.store(false, Ordering::SeqCst);
        if let Some(handle) = self.thread.take() {
            let _ = handle.join();
        }
    }
}

impl Drop for AndroidSurfaceRenderer {
    fn drop(&mut self) {
        self.running.store(false, Ordering::SeqCst);
        if let Some(handle) = self.thread.take() {
            let _ = handle.join();
        }
    }
}

fn render_loop(raw_window_ptr: *mut c_void, running: Arc<AtomicBool>, state: Arc<Mutex<SharedState>>) {
    let Some(non_null) = NonNull::new(raw_window_ptr) else {
        return;
    };

    let init_result = (|| -> Result<(wgpu::Instance, wgpu::Surface<'static>, wgpu::Device, wgpu::Queue, wgpu::SurfaceConfiguration, NcsPipeline), String> {
        let desc = wgpu::InstanceDescriptor {
            backends: wgpu::Backends::VULKAN | wgpu::Backends::GL,
            ..wgpu::InstanceDescriptor::new_without_display_handle()
        };
        let instance = wgpu::Instance::new(desc);

        let window_handle = AndroidNdkWindowHandle::new(non_null);
        let target = wgpu::SurfaceTargetUnsafe::RawHandle {
            raw_display_handle: Some(RawDisplayHandle::Android(AndroidDisplayHandle::new())),
            raw_window_handle: RawWindowHandle::AndroidNdk(window_handle),
        };
        let surface = unsafe { instance.create_surface_unsafe(target) }
            .map_err(|e| format!("create_surface_unsafe failed: {e}"))?;

        let adapter = pollster::block_on(instance.request_adapter(&wgpu::RequestAdapterOptions {
            power_preference: wgpu::PowerPreference::default(),
            compatible_surface: Some(&surface),
            force_fallback_adapter: false,
            apply_limit_buckets: false,
        }))
        .map_err(|e| format!("No Android GPU adapter: {e}"))?;

        let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor {
            label: Some("auralis_android_device"),
            required_features: wgpu::Features::empty(),
            required_limits: wgpu::Limits::default(),
            default_queue: wgpu::QueueDescriptor::default(),
            experimental_features: wgpu::ExperimentalFeatures::disabled(),
            memory_hints: wgpu::MemoryHints::Performance,
            trace: wgpu::Trace::Off,
        }))
        .map_err(|e| format!("request_device failed: {e}"))?;

        let (width, height, initial_params) = {
            let guard = state.lock().map_err(|_| "state lock poisoned".to_string())?;
            (guard.width, guard.height, guard.params.clone())
        };

        let caps = surface.get_capabilities(&adapter);
        let format = caps
            .formats
            .iter()
            .copied()
            .find(|f| {
                matches!(
                    f,
                    wgpu::TextureFormat::Rgba8UnormSrgb | wgpu::TextureFormat::Bgra8UnormSrgb
                )
            })
            .unwrap_or(caps.formats[0]);

        let present_mode = if caps.present_modes.contains(&wgpu::PresentMode::AutoVsync) {
            wgpu::PresentMode::AutoVsync
        } else {
            caps.present_modes[0]
        };

        let config = wgpu::SurfaceConfiguration {
            usage: wgpu::TextureUsages::RENDER_ATTACHMENT,
            format,
            color_space: wgpu::SurfaceColorSpace::default(),
            width,
            height,
            present_mode,
            alpha_mode: caps.alpha_modes[0],
            view_formats: vec![],
            desired_maximum_frame_latency: 2,
        };
        surface.configure(&device, &config);

        let pipeline = NcsPipeline::new(&device, width, height, format, &initial_params);
        Ok((instance, surface, device, queue, config, pipeline))
    })();

    if let Ok((_instance, surface, device, queue, mut config, mut pipeline)) = init_result {
        let mut processor = AudioProcessor::default();
        let start = Instant::now();

        while running.load(Ordering::Relaxed) {
            let frame_start = Instant::now();
            let t = start.elapsed().as_secs_f32();

            let (params, raw_audio, resize_to) = {
                let Ok(mut guard) = state.lock() else {
                    break;
                };
                let resize = if guard.needs_resize {
                    guard.needs_resize = false;
                    Some((guard.width, guard.height))
                } else {
                    None
                };
                let use_live = guard
                    .last_audio_at
                    .map(|at| at.elapsed().as_secs_f32() < 1.5)
                    .unwrap_or(false);
                let audio = if use_live {
                    guard.audio.clone()
                } else {
                    demo_audio_frame(t)
                };
                (guard.params.clone(), audio, resize)
            };

            if let Some((w, h)) = resize_to {
                if w > 0 && h > 0 {
                    config.width = w;
                    config.height = h;
                    surface.configure(&device, &config);
                    pipeline.resize(&device, w, h, config.format);
                }
            }

            let smooth_audio = processor.process(&raw_audio);
            let output = match surface.get_current_texture() {
                wgpu::CurrentSurfaceTexture::Success(tex)
                | wgpu::CurrentSurfaceTexture::Suboptimal(tex) => tex,
                wgpu::CurrentSurfaceTexture::Lost | wgpu::CurrentSurfaceTexture::Outdated => {
                    surface.configure(&device, &config);
                    std::thread::sleep(Duration::from_millis(8));
                    continue;
                }
                _ => {
                    std::thread::sleep(Duration::from_millis(8));
                    continue;
                }
            };

            let view = output
                .texture
                .create_view(&wgpu::TextureViewDescriptor::default());
            pipeline.update(&queue, &params, smooth_audio, t, config.width, config.height);

            let mut encoder = device.create_command_encoder(&wgpu::CommandEncoderDescriptor {
                label: Some("auralis_android_frame"),
            });
            pipeline.encode(&mut encoder, &view, config.width, config.height);
            queue.submit(std::iter::once(encoder.finish()));
            queue.present(output);

            let fps_cap = params.max_fps;
            if fps_cap > 0 {
                let budget = Duration::from_secs_f64(1.0 / fps_cap as f64);
                let spent = frame_start.elapsed();
                if spent < budget {
                    std::thread::sleep(budget - spent);
                }
            }
        }
        // `surface`, `device`, `queue`, and `pipeline` drop here BEFORE releasing ANativeWindow.
    }

    unsafe {
        ndk_sys::ANativeWindow_release(raw_window_ptr as *mut ndk_sys::ANativeWindow);
    }
}
