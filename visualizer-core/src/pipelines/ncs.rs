use bytemuck::{Pod, Zeroable};
use wgpu::util::DeviceExt;

use crate::audio::{AudioFrame, SPECTRUM_BINS};
use crate::params::{NcsParams, NcsUniforms, compute_audio_ex};
use crate::pipeline::VisualizerPipeline;

const LITE_SHADER_SOURCE: &str = include_str!("../shaders/ncs_lite.wgsl");

/// Uniform payload for `shaders/ncs_lite.wgsl` (624 bytes, zero storage buffers needed).
#[repr(C)]
#[derive(Debug, Clone, Copy, Pod, Zeroable)]
struct NcsLiteUniforms {
    base: NcsUniforms,
    spectrum: [f32; SPECTRUM_BINS],
}

/// AndroidRelease uses the lightweight single-pass shader exclusively (no compute/atomic pass).
pub fn adapter_supports_full_atomic(_adapter: &wgpu::Adapter) -> bool {
    false
}

/// Returns WebGL2/GLES3.0-safe `wgpu::Limits` matching the adapter resolution for maximum
/// compatibility across modern and budget Android/Desktop GPUs.
pub fn recommended_limits(adapter: &wgpu::Adapter) -> wgpu::Limits {
    wgpu::Limits::downlevel_webgl2_defaults().using_resolution(adapter.limits())
}

/// Maps any legacy style IDs (`0` -> `3`, `2` -> `4`) to the single-pass renderer.
fn normalize_lite_style(style: u32) -> u32 {
    match style {
        0 => 3,
        2 => 4,
        1 | 3 | 4 => style,
        _ => 3,
    }
}

/// Lightweight single-pass NCS-Lite & Fluid Edge pipeline (`shaders/ncs_lite.wgsl`).
/// Zero compute shaders, zero atomics, zero storage buffers — one 624-byte uniform buffer.
pub struct NcsPipeline {
    uniform_buf: wgpu::Buffer,
    bind_group_layout: wgpu::BindGroupLayout,
    bind_group: wgpu::BindGroup,
    render_pipeline: wgpu::RenderPipeline,
    target_format: wgpu::TextureFormat,
}

impl NcsPipeline {
    pub fn new_with_capability(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        params: &NcsParams,
        _full_atomic_supported: bool,
    ) -> Self {
        let mut init_params = params.clone();
        init_params.visualizer_style = normalize_lite_style(params.visualizer_style);
        let initial_uniforms = NcsLiteUniforms {
            base: init_params.to_uniforms(width.max(1), height.max(1), 0.0, 0.0, 0.0, 0.0, 0.0),
            spectrum: [0.0; SPECTRUM_BINS],
        };

        let uniform_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("ncs_lite_uniforms"),
            contents: bytemuck::bytes_of(&initial_uniforms),
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
        });

        let bind_group_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("ncs_lite_bgl"),
            entries: &[wgpu::BindGroupLayoutEntry {
                binding: 0,
                visibility: wgpu::ShaderStages::FRAGMENT,
                ty: wgpu::BindingType::Buffer {
                    ty: wgpu::BufferBindingType::Uniform,
                    has_dynamic_offset: false,
                    min_binding_size: None,
                },
                count: None,
            }],
        });

        let bind_group = device.create_bind_group(&wgpu::BindGroupDescriptor {
            label: Some("ncs_lite_bg"),
            layout: &bind_group_layout,
            entries: &[wgpu::BindGroupEntry {
                binding: 0,
                resource: uniform_buf.as_entire_binding(),
            }],
        });

        let render_pipeline = create_lite_pipeline(device, &bind_group_layout, target_format);

        Self {
            uniform_buf,
            bind_group_layout,
            bind_group,
            render_pipeline,
            target_format,
        }
    }

    pub fn is_lite_fallback(&self) -> bool {
        false
    }
}

impl VisualizerPipeline for NcsPipeline {
    fn name(&self) -> &'static str {
        "ncs_lite"
    }

    fn resize(
        &mut self,
        device: &wgpu::Device,
        _width: u32,
        _height: u32,
        format: wgpu::TextureFormat,
    ) {
        if format != self.target_format {
            self.target_format = format;
            self.render_pipeline = create_lite_pipeline(device, &self.bind_group_layout, format);
        }
    }

    fn update(
        &mut self,
        queue: &wgpu::Queue,
        params: &NcsParams,
        audio: &AudioFrame,
        time: f32,
        width: u32,
        height: u32,
    ) {
        let mut effective = params.clone();
        effective.visualizer_style = normalize_lite_style(params.visualizer_style);
        let (audio_radius, fractal_audio) = compute_audio_ex(
            &audio.spectrum,
            audio.bass,
            effective.fractal_audio_mixing,
            effective.audio_exponent,
            &effective.audio_sample_points,
            &effective.audio_sample_diffs,
        );
        let uniforms = NcsLiteUniforms {
            base: effective.to_uniforms_with_fractal(
                width.max(1),
                height.max(1),
                time,
                audio_radius,
                audio.mid,
                audio.treble,
                audio.energy,
                fractal_audio,
            ),
            spectrum: audio.spectrum,
        };
        queue.write_buffer(&self.uniform_buf, 0, bytemuck::bytes_of(&uniforms));
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        _width: u32,
        _height: u32,
    ) {
        let mut pass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
            label: Some("ncs_lite_pass"),
            color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                view: target,
                resolve_target: None,
                depth_slice: None,
                ops: wgpu::Operations {
                    load: wgpu::LoadOp::Clear(wgpu::Color::TRANSPARENT),
                    store: wgpu::StoreOp::Store,
                },
            })],
            depth_stencil_attachment: None,
            timestamp_writes: None,
            occlusion_query_set: None,
            multiview_mask: None,
        });
        pass.set_pipeline(&self.render_pipeline);
        pass.set_bind_group(0, &self.bind_group, &[]);
        pass.draw(0..3, 0..1);
    }
}

fn create_lite_pipeline(
    device: &wgpu::Device,
    bind_group_layout: &wgpu::BindGroupLayout,
    target_format: wgpu::TextureFormat,
) -> wgpu::RenderPipeline {
    let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
        label: Some("ncs_lite_wgsl"),
        source: wgpu::ShaderSource::Wgsl(LITE_SHADER_SOURCE.into()),
    });
    let layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
        label: Some("ncs_lite_layout"),
        bind_group_layouts: &[Some(bind_group_layout)],
        immediate_size: 0,
    });
    device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
        label: Some("ncs_lite_render_pipeline"),
        layout: Some(&layout),
        vertex: wgpu::VertexState {
            module: &shader,
            entry_point: Some("vs_main"),
            buffers: &[],
            compilation_options: wgpu::PipelineCompilationOptions::default(),
        },
        fragment: Some(wgpu::FragmentState {
            module: &shader,
            entry_point: Some("fs_main"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            targets: &[Some(wgpu::ColorTargetState {
                format: target_format,
                blend: None,
                write_mask: wgpu::ColorWrites::ALL,
            })],
        }),
        primitive: wgpu::PrimitiveState::default(),
        depth_stencil: None,
        multisample: wgpu::MultisampleState::default(),
        multiview_mask: None,
        cache: None,
    })
}
