use std::ffi::c_void;
use std::ptr::NonNull;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

use raw_window_handle::{AndroidDisplayHandle, AndroidNdkWindowHandle, RawDisplayHandle, RawWindowHandle};

use crate::audio::{AudioFrame, AudioProcessor, FFT_SIZE, FftAnalyzer};
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;
use crate::pipelines::VisualizerRouter;
use crate::pipelines::ncs::{adapter_supports_full_atomic, recommended_limits};

struct SharedState {
    params: NcsParams,
    audio: AudioFrame,
    last_audio_at: Option<Instant>,
    is_playing: bool,
    width: u32,
    height: u32,
    needs_resize: bool,
    status: String,
    pcm_ring: Vec<f32>,
    pcm_dirty: bool,
}

/// Manages a dedicated render thread driving `NcsPipeline` onto an Android `ANativeWindow`.
///
/// Tries Vulkan first and automatically falls back to GLES if Vulkan surface/device creation
/// fails on a given Android driver.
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
            is_playing: false,
            width: width.max(1),
            height: height.max(1),
            needs_resize: false,
            status: "Initializing GPU...".to_string(),
            pcm_ring: vec![0.0_f32; FFT_SIZE],
            pcm_dirty: false,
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

    /// Appends normalized mono PCM samples (`[-1.0, 1.0]`) from Android `AudioPlaybackCapture`.
    pub fn push_pcm(&self, samples: &[f32]) {
        if samples.is_empty() {
            return;
        }
        if let Ok(mut guard) = self.state.lock() {
            if !guard.is_playing {
                return;
            }
            let copy_len = samples.len().min(FFT_SIZE);
            let src = &samples[samples.len() - copy_len..];
            guard.pcm_ring.rotate_left(copy_len);
            let tail_start = FFT_SIZE - copy_len;
            guard.pcm_ring[tail_start..].copy_from_slice(src);
            guard.pcm_dirty = true;
            guard.last_audio_at = Some(Instant::now());
        }
    }

    pub fn set_playing(&self, playing: bool) {
        if let Ok(mut guard) = self.state.lock() {
            guard.is_playing = playing;
            if !playing {
                guard.audio = AudioFrame::default();
                guard.pcm_ring.fill(0.0);
                guard.pcm_dirty = false;
            }
        }
    }

    pub fn status(&self) -> String {
        self.state
            .lock()
            .map(|g| g.status.clone())
            .unwrap_or_else(|_| "Status unavailable".to_string())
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

fn try_init_backend(
    raw_window_ptr: *mut c_void,
    backends: wgpu::Backends,
    label: &str,
    state: &Arc<Mutex<SharedState>>,
) -> Result<
    (
        wgpu::Instance,
        wgpu::Surface<'static>,
        wgpu::Device,
        wgpu::Queue,
        wgpu::SurfaceConfiguration,
        Vec<wgpu::CompositeAlphaMode>,
        VisualizerRouter,
    ),
    String,
> {
    let non_null = NonNull::new(raw_window_ptr).ok_or_else(|| "null ANativeWindow".to_string())?;
    let desc = wgpu::InstanceDescriptor {
        backends,
        ..wgpu::InstanceDescriptor::new_without_display_handle()
    };
    let instance = wgpu::Instance::new(desc);

    let window_handle = AndroidNdkWindowHandle::new(non_null);
    let target = wgpu::SurfaceTargetUnsafe::RawHandle {
        raw_display_handle: Some(RawDisplayHandle::Android(AndroidDisplayHandle::new())),
        raw_window_handle: RawWindowHandle::AndroidNdk(window_handle),
    };
    let surface = unsafe { instance.create_surface_unsafe(target) }
        .map_err(|e| format!("{label} surface failed: {e}"))?;

    let adapter = pollster::block_on(instance.request_adapter(&wgpu::RequestAdapterOptions {
        power_preference: wgpu::PowerPreference::default(),
        compatible_surface: Some(&surface),
        force_fallback_adapter: false,
        apply_limit_buckets: false,
    }))
    .map_err(|e| format!("{label} adapter failed: {e}"))?;

    let full_atomic_supported = adapter_supports_full_atomic(&adapter);
    let required_limits = recommended_limits(&adapter);

    let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor {
        label: Some("auralis_android_device"),
        required_features: wgpu::Features::empty(),
        required_limits,
        default_queue: wgpu::QueueDescriptor::default(),
        experimental_features: wgpu::ExperimentalFeatures::disabled(),
        memory_hints: wgpu::MemoryHints::Performance,
        trace: wgpu::Trace::Off,
    }))
    .map_err(|e| format!("{label} device failed: {e}"))?;

    let (width, height, initial_params) = {
        let guard = state.lock().map_err(|_| "state lock poisoned".to_string())?;
        (guard.width, guard.height, guard.params.clone())
    };

    let caps = surface.get_capabilities(&adapter);
    if caps.formats.is_empty() {
        return Err(format!("{label} returned no surface formats"));
    }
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

    let preferred_alpha = if initial_params.transparent_background {
        pick_transparent_alpha(&caps.alpha_modes)
    } else {
        caps.alpha_modes[0]
    };

    let config = wgpu::SurfaceConfiguration {
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT,
        format,
        color_space: wgpu::SurfaceColorSpace::default(),
        width: width.max(2),
        height: height.max(2),
        present_mode,
        alpha_mode: preferred_alpha,
        view_formats: vec![],
        desired_maximum_frame_latency: 2,
    };
    surface.configure(&device, &config);

    let pipeline = VisualizerRouter::new_with_capability(
        &device,
        config.width,
        config.height,
        format,
        &initial_params,
        full_atomic_supported,
    );
    Ok((instance, surface, device, queue, config, caps.alpha_modes, pipeline))
}

fn pick_transparent_alpha(modes: &[wgpu::CompositeAlphaMode]) -> wgpu::CompositeAlphaMode {
    for desired in [
        wgpu::CompositeAlphaMode::PreMultiplied,
        wgpu::CompositeAlphaMode::PostMultiplied,
        wgpu::CompositeAlphaMode::Inherit,
        wgpu::CompositeAlphaMode::Auto,
    ] {
        if modes.contains(&desired) {
            return desired;
        }
    }
    modes[0]
}

fn render_loop(raw_window_ptr: *mut c_void, running: Arc<AtomicBool>, state: Arc<Mutex<SharedState>>) {
    let init_result = try_init_backend(raw_window_ptr, wgpu::Backends::VULKAN, "Vulkan", &state)
        .map(|ok| ("Vulkan active".to_string(), ok))
        .or_else(|vk_err| {
            try_init_backend(raw_window_ptr, wgpu::Backends::GL, "GLES", &state)
                .map(|ok| ("GLES active".to_string(), ok))
                .map_err(|gl_err| format!("{vk_err} | {gl_err}"))
        });

    match init_result {
        Ok((backend_status, (_instance, surface, device, queue, mut config, alpha_modes, mut pipeline))) => {
            let full_status = if pipeline.is_lite_fallback() {
                format!("{backend_status} (Lite fallback)")
            } else {
                backend_status
            };
            if let Ok(mut guard) = state.lock() {
                guard.status = full_status;
            }
            let mut processor = AudioProcessor::default();
            let mut fft = FftAnalyzer::new(44_100);
            let mut pcm_scratch = vec![0.0_f32; FFT_SIZE];
            let start = Instant::now();

            while running.load(Ordering::Relaxed) {
                let frame_start = Instant::now();
                let t = start.elapsed().as_secs_f32();

                let (params, is_playing, has_fresh_audio, direct_audio, resize_to, run_fft) = {
                    let Ok(mut guard) = state.lock() else {
                        break;
                    };
                    let resize = if guard.needs_resize {
                        guard.needs_resize = false;
                        Some((guard.width, guard.height))
                    } else {
                        None
                    };
                    let fresh = guard
                        .last_audio_at
                        .map(|at| at.elapsed().as_secs_f32() < 0.8)
                        .unwrap_or(false);
                    let run_fft = guard.is_playing && guard.pcm_dirty;
                    if run_fft {
                        pcm_scratch.copy_from_slice(&guard.pcm_ring);
                        guard.pcm_dirty = false;
                    }
                    (guard.params.clone(), guard.is_playing, fresh, guard.audio.clone(), resize, run_fft)
                };

                let raw_audio = if !is_playing || !has_fresh_audio {
                    AudioFrame::default()
                } else if run_fft {
                    let analyzed = fft.analyze(&pcm_scratch);
                    if let Ok(mut guard) = state.lock() {
                        guard.audio = analyzed.clone();
                    }
                    analyzed
                } else {
                    direct_audio
                };

                let mut needs_reconfigure = false;
                if let Some((w, h)) = resize_to {
                    if w >= 2 && h >= 2 && (w != config.width || h != config.height) {
                        config.width = w;
                        config.height = h;
                        needs_reconfigure = true;
                        pipeline.resize(&device, w, h, config.format);
                    }
                }
                let desired_alpha = if params.transparent_background {
                    pick_transparent_alpha(&alpha_modes)
                } else {
                    alpha_modes[0]
                };
                if desired_alpha != config.alpha_mode {
                    config.alpha_mode = desired_alpha;
                    needs_reconfigure = true;
                }
                if needs_reconfigure {
                    surface.configure(&device, &config);
                }

                processor.configure(params.audio_dsp_config());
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
                pipeline.prepare_for_params(&device, &params);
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
        Err(err_msg) => {
            if let Ok(mut guard) = state.lock() {
                guard.status = err_msg;
            }
        }
    }

    unsafe {
        ndk_sys::ANativeWindow_release(raw_window_ptr as *mut ndk_sys::ANativeWindow);
    }
}
