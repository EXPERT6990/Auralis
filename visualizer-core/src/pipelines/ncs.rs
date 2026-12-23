use bytemuck::{Pod, Zeroable, cast_slice};
use wgpu::util::DeviceExt;

use crate::audio::{AudioFrame, SPECTRUM_BINS};
use crate::params::{NcsParams, NcsUniforms, compute_wayves_audio_ex};
use crate::pipeline::VisualizerPipeline;

const FULL_SHADER_SOURCE: &str = include_str!("../shaders/ncs.wgsl");
const LITE_SHADER_SOURCE: &str = include_str!("../shaders/ncs_lite.wgsl");
const INTERMEDIATE_FORMAT: wgpu::TextureFormat = wgpu::TextureFormat::Rgba8Unorm;
const MAX_GLOW_PASSES: usize = 3;

/// Uniform payload for `shaders/ncs_lite.wgsl` (624 bytes, zero storage buffers needed).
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
        && limits.max_storage_buffers_per_shader_stage >= 3
        && limits.max_storage_buffers_in_fragment_stage >= 3
        && limits.max_compute_invocations_per_workgroup >= 256
        && limits.max_compute_workgroup_size_x >= 256
        && limits.max_compute_workgroup_size_y >= 16
}

/// Checks whether a created `wgpu::Device` satisfies the limits required by `shaders/ncs.wgsl`.
pub fn device_supports_full_atomic(device: &wgpu::Device) -> bool {
    let limits = device.limits();
    limits.max_storage_buffers_per_shader_stage >= 3
        && limits.max_storage_buffers_in_fragment_stage >= 3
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
    glow_uniform_bufs: [wgpu::Buffer; MAX_GLOW_PASSES],
    spectrum_buf: wgpu::Buffer,
    depth_buf: wgpu::Buffer,
    color_buf: wgpu::Buffer,
    color_buf_full: bool,
    resolve_tex: wgpu::Texture,
    resolve_view: wgpu::TextureView,
    ping_tex: wgpu::Texture,
    ping_view: wgpu::TextureView,
    sampler: wgpu::Sampler,
    bgl_atomic: wgpu::BindGroupLayout,
    bgl_tex: wgpu::BindGroupLayout,
    bg_atomic: wgpu::BindGroup,
    bg_glow_u: [wgpu::BindGroup; MAX_GLOW_PASSES],
    bg_tex_resolve: wgpu::BindGroup,
    bg_tex_ping: wgpu::BindGroup,
    clear_pipeline: wgpu::ComputePipeline,
    scatter_pipeline: wgpu::ComputePipeline,
    resolve_pipeline: wgpu::RenderPipeline,
    glow_mid_pipeline: wgpu::RenderPipeline,
    glow_final_pipeline: wgpu::RenderPipeline,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
    glow_passes: u32,
}

impl FullAtomicResources {
    fn new(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        initial_uniforms: &NcsUniforms,
        color_tracking: bool,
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

        let glow_uniform_bufs: [wgpu::Buffer; MAX_GLOW_PASSES] = std::array::from_fn(|i| {
            device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
                label: Some(&format!("ncs_glow_uniform_{i}")),
                contents: bytemuck::bytes_of(initial_uniforms),
                usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
            })
        });

        let zeros = [0.0f32; SPECTRUM_BINS];
        let spectrum_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("ncs_spectrum"),
            contents: cast_slice(&zeros),
            usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST,
        });

        let depth_buf = create_depth_buffer(device, width, height);
        let color_buf = create_color_buffer(device, width, height, color_tracking);

        let (resolve_tex, resolve_view) = create_intermediate_tex(device, width, height, "ncs_resolve_tex");
        let (ping_tex, ping_view) = create_intermediate_tex(device, width, height, "ncs_glow_ping_tex");
        let sampler = device.create_sampler(&wgpu::SamplerDescriptor {
            label: Some("ncs_linear_sampler"),
            address_mode_u: wgpu::AddressMode::ClampToEdge,
            address_mode_v: wgpu::AddressMode::ClampToEdge,
            mag_filter: wgpu::FilterMode::Linear,
            min_filter: wgpu::FilterMode::Linear,
            ..Default::default()
        });

        let bgl_atomic = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("ncs_bgl_atomic"),
            entries: &[
                uniform_entry(0, wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT),
                storage_entry(1, wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT, true),
                storage_entry(2, wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT, false),
                storage_entry(3, wgpu::ShaderStages::COMPUTE | wgpu::ShaderStages::FRAGMENT, false),
            ],
        });

        let bgl_tex = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("ncs_bgl_tex"),
            entries: &[
                wgpu::BindGroupLayoutEntry {
                    binding: 0,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Texture {
                        sample_type: wgpu::TextureSampleType::Float { filterable: true },
                        view_dimension: wgpu::TextureViewDimension::D2,
                        multisampled: false,
                    },
                    count: None,
                },
                wgpu::BindGroupLayoutEntry {
                    binding: 1,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::Filtering),
                    count: None,
                },
            ],
        });

        let bg_atomic = create_bg_atomic(device, &bgl_atomic, &uniform_buf, &spectrum_buf, &depth_buf, &color_buf);
        let bg_glow_u: [wgpu::BindGroup; MAX_GLOW_PASSES] = std::array::from_fn(|i| {
            create_bg_atomic(device, &bgl_atomic, &glow_uniform_bufs[i], &spectrum_buf, &depth_buf, &color_buf)
        });
        let bg_tex_resolve = create_bg_tex(device, &bgl_tex, &resolve_view, &sampler, "ncs_bg_tex_resolve");
        let bg_tex_ping = create_bg_tex(device, &bgl_tex, &ping_view, &sampler, "ncs_bg_tex_ping");

        let atomic_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("ncs_atomic_layout"),
            bind_group_layouts: &[Some(&bgl_atomic)],
            immediate_size: 0,
        });

        let glow_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("ncs_glow_layout"),
            bind_group_layouts: &[Some(&bgl_atomic), Some(&bgl_tex)],
            immediate_size: 0,
        });

        let clear_pipeline = device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
            label: Some("ncs_clear_pipeline"),
            layout: Some(&atomic_layout),
            module: &shader,
            entry_point: Some("cs_clear"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            cache: None,
        });

        let scatter_pipeline = device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
            label: Some("ncs_scatter_pipeline"),
            layout: Some(&atomic_layout),
            module: &shader,
            entry_point: Some("cs_scatter"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            cache: None,
        });

        let resolve_pipeline = create_render_pipeline_entry(
            device,
            &atomic_layout,
            &shader,
            "fs_resolve",
            INTERMEDIATE_FORMAT,
            false,
            "ncs_resolve_pipeline",
        );

        let glow_mid_pipeline = create_render_pipeline_entry(
            device,
            &glow_layout,
            &shader,
            "fs_glow",
            INTERMEDIATE_FORMAT,
            false,
            "ncs_glow_mid_pipeline",
        );

        let glow_final_pipeline = create_render_pipeline_entry(
            device,
            &glow_layout,
            &shader,
            "fs_glow",
            target_format,
            true,
            "ncs_glow_final_pipeline",
        );

        Self {
            uniform_buf,
            glow_uniform_bufs,
            spectrum_buf,
            depth_buf,
            color_buf,
            color_buf_full: color_tracking,
            resolve_tex,
            resolve_view,
            ping_tex,
            ping_view,
            sampler,
            bgl_atomic,
            bgl_tex,
            bg_atomic,
            bg_glow_u,
            bg_tex_resolve,
            bg_tex_ping,
            clear_pipeline,
            scatter_pipeline,
            resolve_pipeline,
            glow_mid_pipeline,
            glow_final_pipeline,
            width,
            height,
            target_format,
            glow_passes: 1,
        }
    }

    fn ensure_color_buf(&mut self, device: &wgpu::Device, color_tracking: bool) {
        if self.color_buf_full == color_tracking {
            return;
        }
        self.color_buf = create_color_buffer(device, self.width, self.height, color_tracking);
        self.color_buf_full = color_tracking;
        self.rebuild_atomic_bgs(device);
    }

    fn rebuild_atomic_bgs(&mut self, device: &wgpu::Device) {
        self.bg_atomic = create_bg_atomic(
            device,
            &self.bgl_atomic,
            &self.uniform_buf,
            &self.spectrum_buf,
            &self.depth_buf,
            &self.color_buf,
        );
        self.bg_glow_u = std::array::from_fn(|i| {
            create_bg_atomic(
                device,
                &self.bgl_atomic,
                &self.glow_uniform_bufs[i],
                &self.spectrum_buf,
                &self.depth_buf,
                &self.color_buf,
            )
        });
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
            self.color_buf = create_color_buffer(device, width, height, self.color_buf_full);
            let (rt, rv) = create_intermediate_tex(device, width, height, "ncs_resolve_tex");
            let (pt, pv) = create_intermediate_tex(device, width, height, "ncs_glow_ping_tex");
            self.resolve_tex = rt;
            self.resolve_view = rv;
            self.ping_tex = pt;
            self.ping_view = pv;
            self.bg_tex_resolve =
                create_bg_tex(device, &self.bgl_tex, &self.resolve_view, &self.sampler, "ncs_bg_tex_resolve");
            self.bg_tex_ping =
                create_bg_tex(device, &self.bgl_tex, &self.ping_view, &self.sampler, "ncs_bg_tex_ping");
            self.rebuild_atomic_bgs(device);
        }

        if format != self.target_format {
            self.target_format = format;
            let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
                label: Some("ncs_wgsl"),
                source: wgpu::ShaderSource::Wgsl(FULL_SHADER_SOURCE.into()),
            });
            let glow_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
                label: Some("ncs_glow_layout"),
                bind_group_layouts: &[Some(&self.bgl_atomic), Some(&self.bgl_tex)],
                immediate_size: 0,
            });
            self.glow_final_pipeline = create_render_pipeline_entry(
                device,
                &glow_layout,
                &shader,
                "fs_glow",
                format,
                true,
                "ncs_glow_final_pipeline",
            );
        }
    }
}

/// Hybrid NCS visualizer pipeline:
/// - Styles `0` (NCS Sphere) and `2` (Sphere + Edge) use the exact 3-pass atomic compute ->
///   resolve -> multi-pass glow pipeline (`shaders/ncs.wgsl`) when supported.
/// - Styles `1` (Fluid Edge), `3` (NCS Lite), and `4` (NCS Lite + Edge) — plus automatic fallback
///   on low-end GPUs — run the single-pass uniform-only fragment shader (`shaders/ncs_lite.wgsl`).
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
            entries: &[uniform_entry(0, wgpu::ShaderStages::FRAGMENT)],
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

        let lite_render_pipeline = create_render_pipeline_entry(
            device,
            &lite_pipeline_layout,
            &lite_shader,
            "fs_main",
            target_format,
            true,
            "ncs_lite_render_pipeline",
        );

        let needs_full = style_uses_full_atomic(initial_params.visualizer_style) && full_atomic_supported;
        let full = if needs_full {
            Some(FullAtomicResources::new(
                device,
                w,
                h,
                target_format,
                &initial_uniforms,
                initial_params.color_tracking,
            ))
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

    fn prepare_for_params(&mut self, device: &wgpu::Device, params: &NcsParams) {
        self.active_style = params.visualizer_style.min(4);
        if style_uses_full_atomic(self.active_style) && self.full_atomic_supported {
            if let Some(full) = self.full.as_mut() {
                full.ensure_color_buf(device, params.color_tracking);
            } else {
                let initial_uniforms = params.to_uniforms(self.width, self.height, 0.0, 0.0, 0.0, 0.0, 0.0);
                self.full = Some(FullAtomicResources::new(
                    device,
                    self.width,
                    self.height,
                    self.target_format,
                    &initial_uniforms,
                    params.color_tracking,
                ));
            }
        } else if self.full.is_some() {
            self.full = None;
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
            self.lite_render_pipeline = create_render_pipeline_entry(
                device,
                &lite_pipeline_layout,
                &lite_shader,
                "fs_main",
                format,
                true,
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

        let (audio_radius, fractal_audio) = compute_wayves_audio_ex(
            &audio.spectrum,
            audio.bass,
            params.fractal_audio_mixing,
            params.audio_exponent,
            &params.audio_sample_points,
            &params.audio_sample_diffs,
        );
        let uniforms = params.to_uniforms_with_fractal(
            w,
            h,
            time,
            audio_radius,
            audio.mid,
            audio.treble,
            audio.energy,
            fractal_audio,
        );

        let use_full = style_uses_full_atomic(self.active_style) && self.full.is_some();
        if use_full {
            if let Some(full) = self.full.as_mut() {
                let passes = params.glow_passes.clamp(1, MAX_GLOW_PASSES as u32);
                full.glow_passes = passes;
                queue.write_buffer(&full.uniform_buf, 0, bytemuck::bytes_of(&uniforms));
                queue.write_buffer(&full.spectrum_buf, 0, cast_slice(&audio.spectrum));
                for p in 0..(passes as usize) {
                    let mut pass_u = uniforms;
                    pass_u.extra_u[2] = if p + 1 == passes as usize { 1 } else { 0 };
                    queue.write_buffer(&full.glow_uniform_bufs[p], 0, bytemuck::bytes_of(&pass_u));
                }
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

                // 1. Clear atomic depth (+ color) buffers.
                {
                    let mut pass = encoder.begin_compute_pass(&wgpu::ComputePassDescriptor {
                        label: Some("ncs_clear_pass"),
                        timestamp_writes: None,
                    });
                    pass.set_pipeline(&full.clear_pipeline);
                    pass.set_bind_group(0, &full.bg_atomic, &[]);
                    pass.dispatch_workgroups(clear_groups, 1, 1);
                }

                // 2. Scatter particles with 4D periodic Perlin noise into atomic buffers.
                {
                    let mut pass = encoder.begin_compute_pass(&wgpu::ComputePassDescriptor {
                        label: Some("ncs_scatter_pass"),
                        timestamp_writes: None,
                    });
                    pass.set_pipeline(&full.scatter_pipeline);
                    pass.set_bind_group(0, &full.bg_atomic, &[]);
                    pass.dispatch_workgroups(scatter_groups, scatter_groups, 1);
                }

                // 3. Resolve atomic buffers -> resolve_tex.
                {
                    let mut pass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
                        label: Some("ncs_resolve_pass"),
                        color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                            view: &full.resolve_view,
                            resolve_target: None,
                            ops: wgpu::Operations {
                                load: wgpu::LoadOp::Clear(wgpu::Color::TRANSPARENT),
                                store: wgpu::StoreOp::Store,
                            },
                            depth_slice: None,
                        })],
                        depth_stencil_attachment: None,
                        timestamp_writes: None,
                        occlusion_query_set: None,
                        multiview_mask: None,
                    });
                    pass.set_pipeline(&full.resolve_pipeline);
                    pass.set_bind_group(0, &full.bg_atomic, &[]);
                    pass.draw(0..3, 0..1);
                }

                // 4. Multi-pass radial glow (ping-pong resolve_tex <-> ping_tex), final pass -> target.
                let passes = full.glow_passes.clamp(1, MAX_GLOW_PASSES as u32) as usize;
                let mut src_is_resolve = true;
                for p in 0..passes {
                    let is_final = p + 1 == passes;
                    let src_bg = if src_is_resolve {
                        &full.bg_tex_resolve
                    } else {
                        &full.bg_tex_ping
                    };
                    let (dst_view, pipeline) = if is_final {
                        (target, &full.glow_final_pipeline)
                    } else if src_is_resolve {
                        (&full.ping_view, &full.glow_mid_pipeline)
                    } else {
                        (&full.resolve_view, &full.glow_mid_pipeline)
                    };

                    let mut pass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
                        label: Some("ncs_glow_pass"),
                        color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                            view: dst_view,
                            resolve_target: None,
                            ops: wgpu::Operations {
                                load: wgpu::LoadOp::Clear(if is_final {
                                    wgpu::Color::BLACK
                                } else {
                                    wgpu::Color::TRANSPARENT
                                }),
                                store: wgpu::StoreOp::Store,
                            },
                            depth_slice: None,
                        })],
                        depth_stencil_attachment: None,
                        timestamp_writes: None,
                        occlusion_query_set: None,
                        multiview_mask: None,
                    });
                    pass.set_pipeline(pipeline);
                    pass.set_bind_group(0, &full.bg_glow_u[p], &[]);
                    pass.set_bind_group(1, src_bg, &[]);
                    pass.draw(0..3, 0..1);

                    src_is_resolve = !src_is_resolve;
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

fn uniform_entry(binding: u32, visibility: wgpu::ShaderStages) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility,
        ty: wgpu::BindingType::Buffer {
            ty: wgpu::BufferBindingType::Uniform,
            has_dynamic_offset: false,
            min_binding_size: None,
        },
        count: None,
    }
}

fn storage_entry(
    binding: u32,
    visibility: wgpu::ShaderStages,
    read_only: bool,
) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility,
        ty: wgpu::BindingType::Buffer {
            ty: wgpu::BufferBindingType::Storage { read_only },
            has_dynamic_offset: false,
            min_binding_size: None,
        },
        count: None,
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

fn create_color_buffer(
    device: &wgpu::Device,
    width: u32,
    height: u32,
    full_size: bool,
) -> wgpu::Buffer {
    let byte_size = if full_size {
        ((width.max(1) as u64) * (height.max(1) as u64) * 16).max(16)
    } else {
        16
    };
    device.create_buffer(&wgpu::BufferDescriptor {
        label: Some("ncs_color_atomic_buf"),
        size: byte_size,
        usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST,
        mapped_at_creation: false,
    })
}

fn create_intermediate_tex(
    device: &wgpu::Device,
    width: u32,
    height: u32,
    label: &str,
) -> (wgpu::Texture, wgpu::TextureView) {
    let tex = device.create_texture(&wgpu::TextureDescriptor {
        label: Some(label),
        size: wgpu::Extent3d {
            width: width.max(1),
            height: height.max(1),
            depth_or_array_layers: 1,
        },
        mip_level_count: 1,
        sample_count: 1,
        dimension: wgpu::TextureDimension::D2,
        format: INTERMEDIATE_FORMAT,
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::TEXTURE_BINDING,
        view_formats: &[],
        texture_binding_view_dimension: None,
    });
    let view = tex.create_view(&wgpu::TextureViewDescriptor::default());
    (tex, view)
}

fn create_bg_atomic(
    device: &wgpu::Device,
    layout: &wgpu::BindGroupLayout,
    uniform_buf: &wgpu::Buffer,
    spectrum_buf: &wgpu::Buffer,
    depth_buf: &wgpu::Buffer,
    color_buf: &wgpu::Buffer,
) -> wgpu::BindGroup {
    device.create_bind_group(&wgpu::BindGroupDescriptor {
        label: Some("ncs_bg_atomic"),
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
            wgpu::BindGroupEntry {
                binding: 3,
                resource: color_buf.as_entire_binding(),
            },
        ],
    })
}

fn create_bg_tex(
    device: &wgpu::Device,
    layout: &wgpu::BindGroupLayout,
    view: &wgpu::TextureView,
    sampler: &wgpu::Sampler,
    label: &str,
) -> wgpu::BindGroup {
    device.create_bind_group(&wgpu::BindGroupDescriptor {
        label: Some(label),
        layout,
        entries: &[
            wgpu::BindGroupEntry {
                binding: 0,
                resource: wgpu::BindingResource::TextureView(view),
            },
            wgpu::BindGroupEntry {
                binding: 1,
                resource: wgpu::BindingResource::Sampler(sampler),
            },
        ],
    })
}

fn create_render_pipeline_entry(
    device: &wgpu::Device,
    layout: &wgpu::PipelineLayout,
    shader: &wgpu::ShaderModule,
    fs_entry: &str,
    target_format: wgpu::TextureFormat,
    alpha_blend: bool,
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
            entry_point: Some(fs_entry),
            targets: &[Some(wgpu::ColorTargetState {
                format: target_format,
                blend: if alpha_blend {
                    Some(wgpu::BlendState::ALPHA_BLENDING)
                } else {
                    Some(wgpu::BlendState::REPLACE)
                },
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
