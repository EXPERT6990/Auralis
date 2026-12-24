use std::time::Instant;

use crate::audio::{AudioFrame, AudioProcessor, demo_audio_frame};
use crate::audio_capture::LoopbackCapture;
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;
use crate::pipelines::VisualizerRouter;
use crate::pipelines::ncs::{adapter_supports_full_atomic, recommended_limits};

const BYTES_PER_PIXEL: u32 = 4;
const ROW_ALIGNMENT: u32 = wgpu::COPY_BYTES_PER_ROW_ALIGNMENT;

/// Headless `wgpu` renderer used to embed the live NCS visualizer directly inside
/// Compose Desktop (via JNA RGBA pixel upload) with zero OS-window reparenting quirks.
pub struct OffscreenRenderer {
    device: wgpu::Device,
    queue: wgpu::Queue,
    pipeline: VisualizerRouter,
    target_tex: wgpu::Texture,
    target_view: wgpu::TextureView,
    staging_buf: wgpu::Buffer,
    width: u32,
    height: u32,
    padded_bytes_per_row: u32,
    format: wgpu::TextureFormat,
    params: NcsParams,
    processor: AudioProcessor,
    capture: Option<LoopbackCapture>,
    is_playing: bool,
    use_demo_audio: bool,
    last_energy: f32,
    sim_time: f32,
    start: Instant,
}

impl OffscreenRenderer {
    pub fn new(width: u32, height: u32) -> Result<Self, String> {
        let w = width.clamp(64, 1920);
        let h = height.clamp(64, 1080);

        let instance = wgpu::Instance::new(wgpu::InstanceDescriptor::new_without_display_handle());
        let adapter = pollster::block_on(instance.request_adapter(&wgpu::RequestAdapterOptions {
            power_preference: wgpu::PowerPreference::default(),
            compatible_surface: None,
            force_fallback_adapter: false,
            apply_limit_buckets: false,
        }))
        .map_err(|e| format!("No GPU adapter found for offscreen renderer: {e}"))?;

        let full_atomic_supported = adapter_supports_full_atomic(&adapter);
        let required_limits = recommended_limits(&adapter);

        let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor {
            label: Some("auralis_offscreen_device"),
            required_features: wgpu::Features::empty(),
            required_limits,
            default_queue: wgpu::QueueDescriptor::default(),
            experimental_features: wgpu::ExperimentalFeatures::disabled(),
            memory_hints: wgpu::MemoryHints::Performance,
            trace: wgpu::Trace::Off,
        }))
        .map_err(|e| format!("Failed to request offscreen GPU device: {e}"))?;

        let format = wgpu::TextureFormat::Rgba8UnormSrgb;
        let params = NcsParams::fluid_edge();
        let pipeline = VisualizerRouter::new_with_capability(
            &device,
            w,
            h,
            format,
            &params,
            full_atomic_supported,
        );
        let (target_tex, target_view, staging_buf, padded_bytes_per_row) =
            create_targets(&device, w, h, format);

        let capture = LoopbackCapture::start_default().ok();

        Ok(Self {
            device,
            queue,
            pipeline,
            target_tex,
            target_view,
            staging_buf,
            width: w,
            height: h,
            padded_bytes_per_row,
            format,
            params,
            processor: AudioProcessor::default(),
            capture,
            is_playing: false,
            use_demo_audio: false,
            last_energy: 0.0,
            sim_time: 0.0,
            start: Instant::now(),
        })
    }

    pub fn resize(&mut self, width: u32, height: u32) {
        let w = width.clamp(64, 1920);
        let h = height.clamp(64, 1080);
        if w == self.width && h == self.height {
            return;
        }
        self.width = w;
        self.height = h;
        let (tex, view, buf, padded) = create_targets(&self.device, w, h, self.format);
        self.target_tex = tex;
        self.target_view = view;
        self.staging_buf = buf;
        self.padded_bytes_per_row = padded;
        self.pipeline.resize(&self.device, w, h, self.format);
    }

    pub fn update_params(&mut self, params: NcsParams) {
        self.params = params;
    }

    pub fn set_playing(&mut self, playing: bool) {
        self.is_playing = playing;
    }

    pub fn set_demo_audio(&mut self, enabled: bool) {
        self.use_demo_audio = enabled;
    }

    pub fn advance_sim_time(&mut self, dt: f32) {
        self.sim_time += dt.max(0.0);
    }

    pub fn has_live_audio(&self) -> bool {
        self.capture.is_some()
    }

    pub fn last_energy(&self) -> f32 {
        self.last_energy
    }

    /// Renders one frame and writes tightly-packed RGBA8 bytes into `out` (`width * height * 4`).
    pub fn render_rgba(&mut self, out: &mut [u8]) -> Result<(), String> {
        let expected = (self.width as usize) * (self.height as usize) * (BYTES_PER_PIXEL as usize);
        if out.len() < expected {
            return Err("Output RGBA buffer too small".to_string());
        }

        let t = if self.use_demo_audio {
            self.sim_time += 1.0 / 60.0;
            self.sim_time
        } else {
            self.start.elapsed().as_secs_f32()
        };
        self.processor.configure(self.params.audio_dsp_config());
        let raw_audio = if self.use_demo_audio {
            demo_audio_frame(t)
        } else if self.is_playing {
            self.capture
                .as_ref()
                .map(|c| c.latest_frame())
                .unwrap_or_default()
        } else {
            AudioFrame::default()
        };
        let smooth_audio = self.processor.process(&raw_audio);
        self.last_energy = smooth_audio.energy;

        self.pipeline.prepare_for_params(&self.device, &self.params);
        self.pipeline
            .update(&self.queue, &self.params, smooth_audio, t, self.width, self.height);

        let mut encoder = self
            .device
            .create_command_encoder(&wgpu::CommandEncoderDescriptor {
                label: Some("auralis_offscreen_encoder"),
            });

        self.pipeline
            .encode(&mut encoder, &self.target_view, self.width, self.height);

        encoder.copy_texture_to_buffer(
            wgpu::TexelCopyTextureInfo {
                texture: &self.target_tex,
                mip_level: 0,
                origin: wgpu::Origin3d::ZERO,
                aspect: wgpu::TextureAspect::All,
            },
            wgpu::TexelCopyBufferInfo {
                buffer: &self.staging_buf,
                layout: wgpu::TexelCopyBufferLayout {
                    offset: 0,
                    bytes_per_row: Some(self.padded_bytes_per_row),
                    rows_per_image: Some(self.height),
                },
            },
            wgpu::Extent3d {
                width: self.width,
                height: self.height,
                depth_or_array_layers: 1,
            },
        );

        self.queue.submit(std::iter::once(encoder.finish()));

        let slice = self.staging_buf.slice(..);
        let (tx, rx) = std::sync::mpsc::channel();
        slice.map_async(wgpu::MapMode::Read, move |res| {
            let _ = tx.send(res);
        });
        let _ = self.device.poll(wgpu::PollType::Wait {
            submission_index: None,
            timeout: None,
        });
        rx.recv()
            .map_err(|e| format!("Failed waiting for GPU readback: {e}"))?
            .map_err(|e| format!("Buffer map failed: {e}"))?;

        let mapped = slice
            .get_mapped_range()
            .map_err(|e| format!("get_mapped_range failed: {e}"))?;
        let unpadded = (self.width * BYTES_PER_PIXEL) as usize;
        let padded = self.padded_bytes_per_row as usize;
        for row in 0..(self.height as usize) {
            let src_start = row * padded;
            let dst_start = row * unpadded;
            out[dst_start..dst_start + unpadded]
                .copy_from_slice(&mapped[src_start..src_start + unpadded]);
        }
        drop(mapped);
        self.staging_buf.unmap();
        Ok(())
    }
}

fn create_targets(
    device: &wgpu::Device,
    width: u32,
    height: u32,
    format: wgpu::TextureFormat,
) -> (wgpu::Texture, wgpu::TextureView, wgpu::Buffer, u32) {
    let tex = device.create_texture(&wgpu::TextureDescriptor {
        label: Some("auralis_offscreen_target"),
        size: wgpu::Extent3d {
            width,
            height,
            depth_or_array_layers: 1,
        },
        mip_level_count: 1,
        sample_count: 1,
        dimension: wgpu::TextureDimension::D2,
        format,
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::COPY_SRC,
        view_formats: &[],
        texture_binding_view_dimension: None,
    });
    let view = tex.create_view(&wgpu::TextureViewDescriptor::default());

    let unpadded = width * BYTES_PER_PIXEL;
    let padded = ((unpadded + ROW_ALIGNMENT - 1) / ROW_ALIGNMENT) * ROW_ALIGNMENT;
    let buf = device.create_buffer(&wgpu::BufferDescriptor {
        label: Some("auralis_offscreen_staging"),
        size: (padded as u64) * (height as u64),
        usage: wgpu::BufferUsages::COPY_DST | wgpu::BufferUsages::MAP_READ,
        mapped_at_creation: false,
    });

    (tex, view, buf, padded)
}
