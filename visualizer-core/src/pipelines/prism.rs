use bytemuck::{Pod, Zeroable};
use wgpu::util::DeviceExt;

use crate::audio::{AudioFrame, SPECTRUM_BINS};
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;

const PRISM_SHADER_SOURCE: &str = include_str!("../shaders/prism_ring.wgsl");

/// Uniform buffer for `shaders/prism_ring.wgsl` (16-byte aligned, zero storage buffers).
#[repr(C)]
#[derive(Debug, Clone, Copy, Pod, Zeroable)]
struct PrismUniforms {
    resolution: [f32; 2],
    time: f32,
    bass: f32,
    audio_misc: [f32; 4],
    color: [f32; 4],
    glow_color: [f32; 4],
    particle_cfg: [f32; 4],
    sphere_cfg: [f32; 4],
    counts: [u32; 4],
    spectrum: [f32; SPECTRUM_BINS],
}

impl PrismUniforms {
    fn from_params(
        params: &NcsParams,
        width: u32,
        height: u32,
        time: f32,
        audio: &AudioFrame,
    ) -> Self {
        Self {
            resolution: [width.max(1) as f32, height.max(1) as f32],
            time,
            bass: audio.bass,
            audio_misc: [
                audio.mid,
                audio.treble,
                audio.energy,
                params.radius_audio_multiplier,
            ],
            color: [
                params.color[0],
                params.color[1],
                params.color[2],
                params.opacity,
            ],
            glow_color: [
                params.glow_color[0],
                params.glow_color[1],
                params.glow_color[2],
                params.glow_intensity,
            ],
            particle_cfg: [
                params.particle_size,
                params.particle_density,
                params.glow_size_ratio,
                params.anti_alias,
            ],
            sphere_cfg: [
                params.sphere_radius_ratio,
                params.sphere_feather,
                params.rotation_speed,
                params.fractal_audio_multiplier,
            ],
            counts: [
                params.visualizer_style,
                params.color_theme.min(1),
                if params.color_tracking { 1 } else { 0 },
                (if params.edge_dynamic { 1 } else { 0 })
                    | (if params.transparent_background { 2 } else { 0 }),
            ],
            spectrum: audio.spectrum,
        }
    }
}

/// Dedicated single-pass `VisualizerPipeline` plugin for the iridescent holographic orbital ring.
/// Uses its own WGSL shader (`shaders/prism_ring.wgsl`), zero compute shaders, and zero storage buffers.
pub struct PrismRingPipeline {
    uniform_buf: wgpu::Buffer,
    bind_group: wgpu::BindGroup,
    render_pipeline: wgpu::RenderPipeline,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
}

impl PrismRingPipeline {
    pub fn new(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        params: &NcsParams,
    ) -> Self {
        let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
            label: Some("prism_ring_wgsl"),
            source: wgpu::ShaderSource::Wgsl(PRISM_SHADER_SOURCE.into()),
        });

        let initial = PrismUniforms::from_params(params, width, height, 0.0, &AudioFrame::default());
        let uniform_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("prism_ring_uniforms"),
            contents: bytemuck::bytes_of(&initial),
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
        });

        let bgl = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("prism_ring_bgl"),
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
            label: Some("prism_ring_bg"),
            layout: &bgl,
            entries: &[wgpu::BindGroupEntry {
                binding: 0,
                resource: uniform_buf.as_entire_binding(),
            }],
        });

        let layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("prism_ring_layout"),
            bind_group_layouts: &[Some(&bgl)],
            immediate_size: 0,
        });

        let render_pipeline = device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
            label: Some("prism_ring_render"),
            layout: Some(&layout),
            vertex: wgpu::VertexState {
                module: &shader,
                entry_point: Some("vs_main"),
                compilation_options: wgpu::PipelineCompilationOptions::default(),
                buffers: &[],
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
        });

        Self {
            uniform_buf,
            bind_group,
            render_pipeline,
            width: width.max(1),
            height: height.max(1),
            target_format,
        }
    }
}

impl VisualizerPipeline for PrismRingPipeline {
    fn name(&self) -> &'static str {
        "prism_ring"
    }

    fn resize(&mut self, device: &wgpu::Device, width: u32, height: u32, format: wgpu::TextureFormat) {
        self.width = width.max(1);
        self.height = height.max(1);
        if format != self.target_format {
            let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
                label: Some("prism_ring_wgsl"),
                source: wgpu::ShaderSource::Wgsl(PRISM_SHADER_SOURCE.into()),
            });
            let bgl = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
                label: Some("prism_ring_bgl"),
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
            let layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
                label: Some("prism_ring_layout"),
                bind_group_layouts: &[Some(&bgl)],
                immediate_size: 0,
            });
            self.render_pipeline = device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
                label: Some("prism_ring_render"),
                layout: Some(&layout),
                vertex: wgpu::VertexState {
                    module: &shader,
                    entry_point: Some("vs_main"),
                    compilation_options: wgpu::PipelineCompilationOptions::default(),
                    buffers: &[],
                },
                fragment: Some(wgpu::FragmentState {
                    module: &shader,
                    entry_point: Some("fs_main"),
                    compilation_options: wgpu::PipelineCompilationOptions::default(),
                    targets: &[Some(wgpu::ColorTargetState {
                        format,
                        blend: None,
                        write_mask: wgpu::ColorWrites::ALL,
                    })],
                }),
                primitive: wgpu::PrimitiveState::default(),
                depth_stencil: None,
                multisample: wgpu::MultisampleState::default(),
                multiview_mask: None,
                cache: None,
            });
            self.target_format = format;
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
        self.width = width.max(1);
        self.height = height.max(1);
        let uniforms = PrismUniforms::from_params(params, self.width, self.height, time, audio);
        queue.write_buffer(&self.uniform_buf, 0, bytemuck::bytes_of(&uniforms));
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        _width: u32,
        _height: u32,
    ) {
        let mut rpass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
            label: Some("prism_ring_pass"),
            color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                view: target,
                depth_slice: None,
                resolve_target: None,
                ops: wgpu::Operations {
                    load: wgpu::LoadOp::Clear(wgpu::Color::BLACK),
                    store: wgpu::StoreOp::Store,
                },
            })],
            depth_stencil_attachment: None,
            timestamp_writes: None,
            occlusion_query_set: None,
            multiview_mask: None,
        });
        rpass.set_pipeline(&self.render_pipeline);
        rpass.set_bind_group(0, &self.bind_group, &[]);
        rpass.draw(0..3, 0..1);
    }
}
