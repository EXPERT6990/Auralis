use bytemuck::{Pod, Zeroable, cast_slice};
use wgpu::util::DeviceExt;

use crate::audio::{AudioFrame, SPECTRUM_BINS};
use crate::params::{NcsParams, NcsUniforms, compute_glava_fractal_audio};
use crate::pipeline::VisualizerPipeline;

const FULL_SHADER_SOURCE: &str = include_str!("../shaders/ncs.wgsl");
const LITE_SHADER_SOURCE: &str = include_str!("../shaders/ncs_lite.wgsl");

/// Uniform payload for `shaders/ncs_lite.wgsl` (512 bytes, zero storage buffers needed).
#[repr(C)]
#[derive(Debug, Clone, Copy, Pod, Zeroable)]
struct NcsLiteUniforms {
    base: NcsUniforms,
    spectrum: [f32; SPECTRUM_BINS],
}

/// Checks whether an adapter supports the full atomic compute + fragment writable storage shader.
pub fn adapter_supports_full_atomic(adapter: &wgpu::Adapter) -> bool {
    let downlevel = adapter.get_downlevel_capabilities();
    let limits = adapter.limits();
    downlevel.flags.contains(wgpu::DownlevelFlags::COMPUTE_SHADERS)
        && downlevel.flags.contains(wgpu::DownlevelFlags::FRAGMENT_WRITABLE_STORAGE)
        && limits.max_storage_buffers_per_shader_stage >= 2
        && limits.max_storage_buffers_in_fragment_stage >= 2
        && limits.max_compute_invocations_per_workgroup >= 256
        && limits.max_compute_workgroup_size_x >= 256
        && limits.max_compute_workgroup_size_y >= 16
}

/// Checks whether a created `wgpu::Device` satisfies the limits required by `shaders/ncs.wgsl`.
/// For downlevel-flag checking prior to device creation, prefer `adapter_supports_full_atomic`.
pub fn device_supports_full_atomic(device: &wgpu::Device) -> bool {
    let limits = device.limits();
    limits.max_storage_buffers_per_shader_stage >= 2
        && limits.max_storage_buffers_in_fragment_stage >= 2
        && limits.max_compute_invocations_per_workgroup >= 256
        && limits.max_compute_workgroup_size_x >= 256
        && limits.max_compute_workgroup_size_y >= 16
}

/// Returns safe `wgpu::Limits` matching the adapter: full limits when atomic compute +
/// fragment writable storage is available, otherwise WebGL2/GLES3.0-safe defaults.
pub fn recommended_limits(adapter: &wgpu::Adapter) -> wgpu::Limits {
    let adapter_limits = adapter.limits();
    if adapter_supports_full_atomic(adapter) {
        if adapter_limits.max_storage_buffers_per_shader_stage >= 8
            && adapter_limits.max_storage_buffers_in_fragment_stage >= 8
        {
            wgpu::Limits::default().using_resolution(adapter_limits)
        } else {
            wgpu::Limits::downlevel_defaults().using_resolution(adapter_limits)
        }
    } else {
        wgpu::Limits::downlevel_webgl2_defaults().using_resolution(adapter_limits)
    }
}

struct FullAtomicResources {
    uniform_buf: wgpu::Buffer,
    spectrum_buf: wgpu::Buffer,
    depth_buf: wgpu::Buffer,
    bind_group_layout: wgpu::BindGroupLayout,
    bind_group: wgpu::BindGroup,
    clear_pipeline: wgpu::ComputePipeline,
    scatter_pipeline: wgpu::ComputePipeline,
    render_pipeline: wgpu::RenderPipeline,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
}

impl FullAtomicResources {
    fn new(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        initial_uniforms: &NcsUniforms,
    ) -> Self {
        let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
            label: Some("ncs_wgsl"),
            source: wgpu::ShaderSource::Wgsl(FULL_SHADER_SOURCE.into()),
        });

        let uniform_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("ncs_uniforms"),
            contents: bytemuck::bytes_of(initial_uniforms),
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
        });

        let zeros = [0.0f32; SPECTRUM_BINS];
        let spectrum_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("ncs_spectrum"),
            contents: cast_slice(&zeros),
            usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST,
        });

        let depth_buf = create_depth_buffer(device, width, height);

        let bind_group_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("ncs_bind_group_layout"),
            entries: &[
                wgpu::BindGroupLayoutEntry {
                    binding: 0,
                    visibility: wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Buffer {
                        ty: wgpu::BufferBindingType::Uniform,
                        has_dynamic_offset: false,
                        min_binding_size: None,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 1,
                    visibility: wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Buffer {
                        ty: wgpu::BufferBindingType::Storage { read_only: true },
                        has_dynamic_offset: false,
                        min_binding_size: None,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 2,
                    visibility: wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Buffer {
                        ty: wgpu::BufferBindingType::Storage { read_only: false },
                        has_dynamic_offset: false,
                        min_binding_size: None,
                    },
                    count: None,
                },
            ],
        });

        let bind_group =
            create_bind_group(device, &bind_group_layout, &uniform_buf, &spectrum_buf, &depth_buf);

        let pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("ncs_pipeline_layout"),
            bind_group_layouts: &[Some(&bind_group_layout)],
            immediate_size: 0,
        });

        let clear_pipeline = device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
            label: Some("ncs_clear_pipeline"),
            layout: Some(&pipeline_layout),
            module: &shader,
            entry_point: Some("cs_clear"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            cache: None,
        });

        let scatter_pipeline = device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
            label: Some("ncs_scatter_pipeline"),
            layout: Some(&pipeline_layout),
            module: &shader,
            entry_point: Some("cs_scatter"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            cache: None,
        });

        let render_pipeline =
            create_render_pipeline(device, &pipeline_layout, &shader, target_format, "ncs_render_pipeline");

        Self {
            uniform_buf,
            spectrum_buf,
            depth_buf,
            bind_group_layout,
            bind_group,
            clear_pipeline,
            scatter_pipeline,
            render_pipeline,
            width,
            height,
            target_format,
        }
    }

    fn resize(
        &mut self,
        device: &wgpu::Device,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
    ) {
        if width != self.width || height != self.height {
            self.width = width;
            self.height = height;
            self.depth_buf = create_depth_buffer(device, width, height);
            self.bind_group = create_bind_group(
                device,
                &self.bind_group_layout,
                &self.uniform_buf,
                &self.spectrum_buf,
                &self.depth_buf,
            );
        }

        if format != self.target_format {
            self.target_format = format;
            let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
                label: Some("ncs_wgsl"),
                source: wgpu::ShaderSource::Wgsl(FULL_SHADER_SOURCE.into()),
            });
            let pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
                label: Some("ncs_pipeline_layout"),
                bind_group_layouts: &[Some(&self.bind_group_layout)],
                immediate_size: 0,
            });
            self.render_pipeline =
                create_render_pipeline(device, &pipeline_layout, &shader, format, "ncs_render_pipeline");
        }
    }
}

/// Hybrid NCS visualizer pipeline:
/// - Styles `0` (NCS Sphere) and `2` (Sphere + Edge) use the full atomic compute + scatter pass
///   (`shaders/ncs.wgsl`) when the device supports compute + fragment storage buffers.
/// - Styles `1` (Fluid Edge), `3` (NCS Lite), and `4` (NCS Lite + Edge) — plus automatic fallback
///   on low-end GPUs — run the single-pass uniform-only fragment shader (`shaders/ncs_lite.wgsl`)
///   with zero compute shaders, zero atomics, and zero `depth_buf` memory traffic.
pub struct NcsPipeline {
    lite_uniform_buf: wgpu::Buffer,
    lite_bind_group_layout: wgpu::BindGroupLayout,
    lite_bind_group: wgpu::BindGroup,
    lite_render_pipeline: wgpu::RenderPipeline,
    full_atomic_supported: bool,
    full: Option<FullAtomicResources>,
    active_style: u32,
    grid_side: u32,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
}

impl NcsPipeline {
    pub fn new(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        initial_params: &NcsParams,
    ) -> Self {
        let supported = device_supports_full_atomic(device);
        Self::new_with_capability(device, width, height, target_format, initial_params, supported)
    }

    pub fn new_with_capability(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        initial_params: &NcsParams,
        full_atomic_supported: bool,
    ) -> Self {
        let w = width.max(1);
        let h = height.max(1);
        let full_atomic_supported = full_atomic_supported && device_supports_full_atomic(device);

        let initial_uniforms = initial_params.to_uniforms(w, h, 0.0, 0.0, 0.0, 0.0, 0.0);
        let lite_initial = NcsLiteUniforms {
            base: initial_uniforms,
            spectrum: [0.0f32; SPECTRUM_BINS],
        };

        let lite_shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
            label: Some("ncs_lite_wgsl"),
            source: wgpu::ShaderSource::Wgsl(LITE_SHADER_SOURCE.into()),
        });

        let lite_uniform_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("ncs_lite_uniforms"),
            contents: bytemuck::bytes_of(&lite_initial),
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
        });

        let lite_bind_group_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("ncs_lite_bind_group_layout"),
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

        let lite_bind_group = device.create_bind_group(&wgpu::BindGroupDescriptor {
            label: Some("ncs_lite_bind_group"),
            layout: &lite_bind_group_layout,
            entries: &[wgpu::BindGroupEntry {
                binding: 0,
                resource: lite_uniform_buf.as_entire_binding(),
            }],
        });

        let lite_pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("ncs_lite_pipeline_layout"),
            bind_group_layouts: &[Some(&lite_bind_group_layout)],
            immediate_size: 0,
        });

        let lite_render_pipeline = create_render_pipeline(
            device,
            &lite_pipeline_layout,
            &lite_shader,
            target_format,
            "ncs_lite_render_pipeline",
        );

        let needs_full = style_uses_full_atomic(initial_params.visualizer_style) && full_atomic_supported;
        let full = if needs_full {
            Some(FullAtomicResources::new(device, w, h, target_format, &initial_uniforms))
        } else {
            None
        };

        Self {
            lite_uniform_buf,
            lite_bind_group_layout,
            lite_bind_group,
            lite_render_pipeline,
            full_atomic_supported,
            full,
            active_style: initial_params.visualizer_style.min(4),
            grid_side: initial_params.grid_side(w, h),
            width: w,
            height: h,
            target_format,
        }
    }

    /// Returns true if the GPU lacks compute/storage support and fell back to `ncs_lite.wgsl`.
    pub fn is_lite_fallback(&self) -> bool {
        !self.full_atomic_supported
    }

    /// Ensures the full atomic pipeline is initialized when switching from Lite/Edge into
    /// full NCS Sphere mode on a capable GPU, and frees the full-resolution atomic depth
    /// buffer and pipelines when switching back to Lite/Edge to reclaim VRAM on mobile.
    pub fn prepare_for_params(&mut self, device: &wgpu::Device, params: &NcsParams) {
        self.active_style = params.visualizer_style.min(4);
        if style_uses_full_atomic(self.active_style) && self.full_atomic_supported {
            if self.full.is_none() {
                let initial_uniforms = params.to_uniforms(self.width, self.height, 0.0, 0.0, 0.0, 0.0, 0.0);
                self.full = Some(FullAtomicResources::new(
                    device,
                    self.width,
                    self.height,
                    self.target_format,
                    &initial_uniforms,
                ));
            }
        } else if self.full.is_some() {
            self.full = None;
        }
    }
}

#[inline]
fn style_uses_full_atomic(style: u32) -> bool {
    style == 0 || style == 2
}

impl VisualizerPipeline for NcsPipeline {
    fn name(&self) -> &'static str {
        if self.full_atomic_supported && style_uses_full_atomic(self.active_style) {
            "ncs"
        } else {
            "ncs_lite"
        }
    }

    fn resize(
        &mut self,
        device: &wgpu::Device,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
    ) {
        let w = width.max(1);
        let h = height.max(1);
        self.width = w;
        self.height = h;

        if format != self.target_format {
            self.target_format = format;
            let lite_shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
                label: Some("ncs_lite_wgsl"),
                source: wgpu::ShaderSource::Wgsl(LITE_SHADER_SOURCE.into()),
            });
            let lite_pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
                label: Some("ncs_lite_pipeline_layout"),
                bind_group_layouts: &[Some(&self.lite_bind_group_layout)],
                immediate_size: 0,
            });
            self.lite_render_pipeline = create_render_pipeline(
                device,
                &lite_pipeline_layout,
                &lite_shader,
                format,
                "ncs_lite_render_pipeline",
            );
        }

        if let Some(full) = self.full.as_mut() {
            full.resize(device, w, h, format);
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
        let w = width.max(1);
        let h = height.max(1);
        self.active_style = params.visualizer_style.min(4);
        self.grid_side = params.grid_side(w, h);

        let fractal_audio = compute_glava_fractal_audio(&audio.spectrum, params.fractal_audio_mixing);
        let uniforms = params.to_uniforms_with_fractal(
            w,
            h,
            time,
            audio.bass,
            audio.mid,
            audio.treble,
            audio.energy,
            fractal_audio,
        );

        let use_full = style_uses_full_atomic(self.active_style) && self.full.is_some();
        if use_full {
            if let Some(full) = self.full.as_ref() {
                queue.write_buffer(&full.uniform_buf, 0, bytemuck::bytes_of(&uniforms));
                queue.write_buffer(&full.spectrum_buf, 0, cast_slice(&audio.spectrum));
            }
        } else {
            let lite = NcsLiteUniforms {
                base: uniforms,
                spectrum: audio.spectrum,
            };
            queue.write_buffer(&self.lite_uniform_buf, 0, bytemuck::bytes_of(&lite));
        }
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        width: u32,
        height: u32,
    ) {
        if style_uses_full_atomic(self.active_style) {
            if let Some(full) = self.full.as_ref() {
                let pixels = (width.max(1) as u64) * (height.max(1) as u64);
                let clear_groups = ((pixels + 255) / 256) as u32;
                let scatter_groups = (self.grid_side + 15) / 16;

                {
                    let mut pass = encoder.begin_compute_pass(&wgpu::ComputePassDescriptor {
                        label: Some("ncs_clear_pass"),
                        timestamp_writes: None,
                    });
                    pass.set_pipeline(&full.clear_pipeline);
                    pass.set_bind_group(0, &full.bind_group, &[]);
                    pass.dispatch_workgroups(clear_groups, 1, 1);
                }

                {
                    let mut pass = encoder.begin_compute_pass(&wgpu::ComputePassDescriptor {
                        label: Some("ncs_scatter_pass"),
                        timestamp_writes: None,
                    });
                    pass.set_pipeline(&full.scatter_pipeline);
                    pass.set_bind_group(0, &full.bind_group, &[]);
                    pass.dispatch_workgroups(scatter_groups, scatter_groups, 1);
                }

                {
                    let mut pass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
                        label: Some("ncs_render_pass"),
                        color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                            view: target,
                            resolve_target: None,
                            ops: wgpu::Operations {
                                load: wgpu::LoadOp::Clear(wgpu::Color::BLACK),
                                store: wgpu::StoreOp::Store,
                            },
                            depth_slice: None,
                        })],
                        depth_stencil_attachment: None,
                        timestamp_writes: None,
                        occlusion_query_set: None,
                        multiview_mask: None,
                    });
                    pass.set_pipeline(&full.render_pipeline);
                    pass.set_bind_group(0, &full.bind_group, &[]);
                    pass.draw(0..3, 0..1);
                }
                return;
            }
        }

        // Ultra-low-cost single-pass path (zero compute shaders, zero atomics).
        let mut pass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
            label: Some("ncs_lite_render_pass"),
            color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                view: target,
                resolve_target: None,
                ops: wgpu::Operations {
                    load: wgpu::LoadOp::Clear(wgpu::Color::BLACK),
                    store: wgpu::StoreOp::Store,
                },
                depth_slice: None,
            })],
            depth_stencil_attachment: None,
            timestamp_writes: None,
            occlusion_query_set: None,
            multiview_mask: None,
        });
        pass.set_pipeline(&self.lite_render_pipeline);
        pass.set_bind_group(0, &self.lite_bind_group, &[]);
        pass.draw(0..3, 0..1);
    }
}

fn create_depth_buffer(device: &wgpu::Device, width: u32, height: u32) -> wgpu::Buffer {
    let byte_size = ((width.max(1) as u64) * (height.max(1) as u64) * 4).max(16);
    device.create_buffer(&wgpu::BufferDescriptor {
        label: Some("ncs_depth_atomic_buf"),
        size: byte_size,
        usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST,
        mapped_at_creation: false,
    })
}

fn create_bind_group(
    device: &wgpu::Device,
    layout: &wgpu::BindGroupLayout,
    uniform_buf: &wgpu::Buffer,
    spectrum_buf: &wgpu::Buffer,
    depth_buf: &wgpu::Buffer,
) -> wgpu::BindGroup {
    device.create_bind_group(&wgpu::BindGroupDescriptor {
        label: Some("ncs_bind_group"),
        layout,
        entries: &[
            wgpu::BindGroupEntry {
                binding: 0,
                resource: uniform_buf.as_entire_binding(),
            },
            wgpu::BindGroupEntry {
                binding: 1,
                resource: spectrum_buf.as_entire_binding(),
            },
            wgpu::BindGroupEntry {
                binding: 2,
                resource: depth_buf.as_entire_binding(),
            },
        ],
    })
}

fn create_render_pipeline(
    device: &wgpu::Device,
    layout: &wgpu::PipelineLayout,
    shader: &wgpu::ShaderModule,
    target_format: wgpu::TextureFormat,
    label: &str,
) -> wgpu::RenderPipeline {
    device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
        label: Some(label),
        layout: Some(layout),
        vertex: wgpu::VertexState {
            module: shader,
            entry_point: Some("vs_main"),
            buffers: &[],
            compilation_options: wgpu::PipelineCompilationOptions::default(),
        },
        fragment: Some(wgpu::FragmentState {
            module: shader,
            entry_point: Some("fs_main"),
            targets: &[Some(wgpu::ColorTargetState {
                format: target_format,
                blend: Some(wgpu::BlendState::ALPHA_BLENDING),
                write_mask: wgpu::ColorWrites::ALL,
            })],
            compilation_options: wgpu::PipelineCompilationOptions::default(),
        }),
        primitive: wgpu::PrimitiveState::default(),
        depth_stencil: None,
        multisample: wgpu::MultisampleState::default(),
        multiview_mask: None,
        cache: None,
    })
}
