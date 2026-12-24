use bytemuck::{Pod, Zeroable};
use wgpu::util::DeviceExt;

use crate::audio::{AudioFrame, SPECTRUM_BINS};
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;

const FLUID_SHADER_SOURCE: &str = include_str!("../shaders/fluid.wgsl");
const SIM_FORMAT: wgpu::TextureFormat = wgpu::TextureFormat::Rgba16Float;
const SIM_W: u32 = 160;
const SIM_H: u32 = 160;
const DYE_W: u32 = 320;
const DYE_H: u32 = 320;
const PRESSURE_ITERS: usize = 12;

/// Uniform payload matching `FluidUniforms` in `shaders/fluid.wgsl` (16-byte aligned).
#[repr(C)]
#[derive(Debug, Clone, Copy, Pod, Zeroable)]
struct FluidUniforms {
    resolution: [f32; 2],
    time: f32,
    dt: f32,
    audio_main: [f32; 4],
    color: [f32; 4],
    glow_color: [f32; 4],
    sim_cfg: [f32; 4],
    params_cfg: [f32; 4],
    tex_inv: [f32; 4],
    flags: [u32; 4],
    spectrum: [f32; SPECTRUM_BINS],
}

impl FluidUniforms {
    fn from_params(
        params: &NcsParams,
        width: u32,
        height: u32,
        time: f32,
        dt: f32,
        audio: &AudioFrame,
    ) -> Self {
        let swirl = (0.35 + params.flow[3].abs() * 2.8 + params.rotation_speed.abs() * 1.4).clamp(0.1, 3.0);
        let force_k = (0.85 + params.fractal_audio_multiplier * 0.28).clamp(0.35, 4.2);
        let splat_r = (0.0018 + params.sphere_feather * 0.0038).clamp(0.0015, 0.009);
        let curl_str = (18.0 + params.noise_multiplier * 18.0).clamp(6.0, 52.0);
        let packed_flags = (if params.edge_dynamic { 1u32 } else { 0u32 })
            | (if params.transparent_background { 2u32 } else { 0u32 });

        Self {
            resolution: [width.max(1) as f32, height.max(1) as f32],
            time,
            dt,
            audio_main: [audio.bass, audio.mid, audio.treble, audio.energy],
            color: [params.color[0], params.color[1], params.color[2], params.opacity],
            glow_color: [
                params.glow_color[0],
                params.glow_color[1],
                params.glow_color[2],
                params.glow_intensity,
            ],
            sim_cfg: [0.988, 0.982, curl_str, splat_r],
            params_cfg: [swirl, force_k, params.glow_size_ratio, params.glow_mix_alpha],
            tex_inv: [
                1.0 / SIM_W as f32,
                1.0 / SIM_H as f32,
                1.0 / DYE_W as f32,
                1.0 / DYE_H as f32,
            ],
            flags: [
                params.visualizer_style,
                params.color_theme.min(1),
                if params.color_tracking { 1 } else { 0 },
                packed_flags,
            ],
            spectrum: audio.spectrum,
        }
    }
}

struct TexTarget {
    _tex: wgpu::Texture,
    view: wgpu::TextureView,
}

impl TexTarget {
    fn new(device: &wgpu::Device, width: u32, height: u32, label: &str) -> Self {
        let tex = device.create_texture(&wgpu::TextureDescriptor {
            label: Some(label),
            size: wgpu::Extent3d {
                width,
                height,
                depth_or_array_layers: 1,
            },
            mip_level_count: 1,
            sample_count: 1,
            dimension: wgpu::TextureDimension::D2,
            format: SIM_FORMAT,
            usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::TEXTURE_BINDING,
            view_formats: &[],
            texture_binding_view_dimension: None,
        });
        let view = tex.create_view(&wgpu::TextureViewDescriptor::default());
        Self { _tex: tex, view }
    }
}

/// Music-reactive Eulerian Navier-Stokes fluid simulation pipeline (`shaders/fluid.wgsl`).
///
/// Uses pure ping-pong `Rgba16Float` fragment passes (zero compute shaders, zero atomics,
/// zero storage buffers) so it runs smoothly across Vulkan, GLES, Android, and Desktop.
pub struct FluidPipeline {
    uniform_buf: wgpu::Buffer,
    bg_uniform: wgpu::BindGroup,
    bgl_tex: wgpu::BindGroupLayout,
    sampler: wgpu::Sampler,

    // Ping-pong simulation fields
    vel_a: TexTarget,
    vel_b: TexTarget,
    dye_a: TexTarget,
    dye_b: TexTarget,
    curl: TexTarget,
    div: TexTarget,
    pres_a: TexTarget,
    pres_b: TexTarget,

    // Prebuilt bind groups matching each pass input pair
    bg_vel_a: wgpu::BindGroup,
    bg_vel_b: wgpu::BindGroup,
    bg_dye_a: wgpu::BindGroup,
    bg_vel_a_curl: wgpu::BindGroup,
    bg_pres_a_div: wgpu::BindGroup,
    bg_pres_b_div: wgpu::BindGroup,
    bg_vel_b_pres: wgpu::BindGroup,
    bg_dye_b_vel_a: wgpu::BindGroup,
    bg_dye_a_vel_a: wgpu::BindGroup,

    // Render pipelines
    p_splat_vel: wgpu::RenderPipeline,
    p_splat_dye: wgpu::RenderPipeline,
    p_curl: wgpu::RenderPipeline,
    p_vorticity: wgpu::RenderPipeline,
    p_divergence: wgpu::RenderPipeline,
    p_pressure: wgpu::RenderPipeline,
    p_grad_sub: wgpu::RenderPipeline,
    p_advect_vel: wgpu::RenderPipeline,
    p_advect_dye: wgpu::RenderPipeline,
    p_composite: wgpu::RenderPipeline,

    shader: wgpu::ShaderModule,
    layout: wgpu::PipelineLayout,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
    last_time: f32,
}

impl FluidPipeline {
    pub fn new(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        params: &NcsParams,
    ) -> Self {
        let shader = device.create_shader_module(wgpu::ShaderModuleDescriptor {
            label: Some("fluid_wgsl"),
            source: wgpu::ShaderSource::Wgsl(FLUID_SHADER_SOURCE.into()),
        });

        let initial = FluidUniforms::from_params(params, width, height, 0.0, 1.0 / 60.0, &AudioFrame::default());
        let uniform_buf = device.create_buffer_init(&wgpu::util::BufferInitDescriptor {
            label: Some("fluid_uniforms"),
            contents: bytemuck::bytes_of(&initial),
            usage: wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST,
        });

        let bgl_uniform = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("fluid_bgl_uniform"),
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

        let bgl_tex = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("fluid_bgl_tex"),
            entries: &[
                tex_entry(0),
                tex_entry(1),
                wgpu::BindGroupLayoutEntry {
                    binding: 2,
                    visibility: wgpu::ShaderStages::FRAGMENT,
                    ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::Filtering),
                    count: None,
                },
            ],
        });

        let bg_uniform = device.create_bind_group(&wgpu::BindGroupDescriptor {
            label: Some("fluid_bg_uniform"),
            layout: &bgl_uniform,
            entries: &[wgpu::BindGroupEntry {
                binding: 0,
                resource: uniform_buf.as_entire_binding(),
            }],
        });

        let sampler = device.create_sampler(&wgpu::SamplerDescriptor {
            label: Some("fluid_linear_sampler"),
            address_mode_u: wgpu::AddressMode::ClampToEdge,
            address_mode_v: wgpu::AddressMode::ClampToEdge,
            mag_filter: wgpu::FilterMode::Linear,
            min_filter: wgpu::FilterMode::Linear,
            ..Default::default()
        });

        let vel_a = TexTarget::new(device, SIM_W, SIM_H, "fluid_vel_a");
        let vel_b = TexTarget::new(device, SIM_W, SIM_H, "fluid_vel_b");
        let dye_a = TexTarget::new(device, DYE_W, DYE_H, "fluid_dye_a");
        let dye_b = TexTarget::new(device, DYE_W, DYE_H, "fluid_dye_b");
        let curl = TexTarget::new(device, SIM_W, SIM_H, "fluid_curl");
        let div = TexTarget::new(device, SIM_W, SIM_H, "fluid_div");
        let pres_a = TexTarget::new(device, SIM_W, SIM_H, "fluid_pres_a");
        let pres_b = TexTarget::new(device, SIM_W, SIM_H, "fluid_pres_b");

        let bg_vel_a = make_tex_bg(device, &bgl_tex, &vel_a.view, &vel_a.view, &sampler, "fluid_bg_vel_a");
        let bg_vel_b = make_tex_bg(device, &bgl_tex, &vel_b.view, &vel_b.view, &sampler, "fluid_bg_vel_b");
        let bg_dye_a = make_tex_bg(device, &bgl_tex, &dye_a.view, &dye_a.view, &sampler, "fluid_bg_dye_a");
        let bg_vel_a_curl = make_tex_bg(device, &bgl_tex, &vel_a.view, &curl.view, &sampler, "fluid_bg_vel_a_curl");
        let bg_pres_a_div = make_tex_bg(device, &bgl_tex, &pres_a.view, &div.view, &sampler, "fluid_bg_pres_a_div");
        let bg_pres_b_div = make_tex_bg(device, &bgl_tex, &pres_b.view, &div.view, &sampler, "fluid_bg_pres_b_div");
        let bg_vel_b_pres = make_tex_bg(device, &bgl_tex, &vel_b.view, &pres_a.view, &sampler, "fluid_bg_vel_b_pres");
        let bg_dye_b_vel_a = make_tex_bg(device, &bgl_tex, &dye_b.view, &vel_a.view, &sampler, "fluid_bg_dye_b_vel_a");
        let bg_dye_a_vel_a = make_tex_bg(device, &bgl_tex, &dye_a.view, &vel_a.view, &sampler, "fluid_bg_dye_a_vel_a");

        let layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
            label: Some("fluid_layout"),
            bind_group_layouts: &[Some(&bgl_uniform), Some(&bgl_tex)],
            immediate_size: 0,
        });

        let p_splat_vel = make_pipe(device, &layout, &shader, "fs_splat_vel", SIM_FORMAT, "fluid_splat_vel");
        let p_splat_dye = make_pipe(device, &layout, &shader, "fs_splat_dye", SIM_FORMAT, "fluid_splat_dye");
        let p_curl = make_pipe(device, &layout, &shader, "fs_curl", SIM_FORMAT, "fluid_curl");
        let p_vorticity = make_pipe(device, &layout, &shader, "fs_vorticity", SIM_FORMAT, "fluid_vorticity");
        let p_divergence = make_pipe(device, &layout, &shader, "fs_divergence", SIM_FORMAT, "fluid_divergence");
        let p_pressure = make_pipe(device, &layout, &shader, "fs_pressure", SIM_FORMAT, "fluid_pressure");
        let p_grad_sub = make_pipe(device, &layout, &shader, "fs_grad_sub", SIM_FORMAT, "fluid_grad_sub");
        let p_advect_vel = make_pipe(device, &layout, &shader, "fs_advect_vel", SIM_FORMAT, "fluid_advect_vel");
        let p_advect_dye = make_pipe(device, &layout, &shader, "fs_advect_dye", SIM_FORMAT, "fluid_advect_dye");
        let p_composite = make_pipe(device, &layout, &shader, "fs_composite", target_format, "fluid_composite");

        Self {
            uniform_buf,
            bg_uniform,
            bgl_tex,
            sampler,
            vel_a,
            vel_b,
            dye_a,
            dye_b,
            curl,
            div,
            pres_a,
            pres_b,
            bg_vel_a,
            bg_vel_b,
            bg_dye_a,
            bg_vel_a_curl,
            bg_pres_a_div,
            bg_pres_b_div,
            bg_vel_b_pres,
            bg_dye_b_vel_a,
            bg_dye_a_vel_a,
            p_splat_vel,
            p_splat_dye,
            p_curl,
            p_vorticity,
            p_divergence,
            p_pressure,
            p_grad_sub,
            p_advect_vel,
            p_advect_dye,
            p_composite,
            shader,
            layout,
            width: width.max(1),
            height: height.max(1),
            target_format,
            last_time: 0.0,
        }
    }

    fn run_pass(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        pipeline: &wgpu::RenderPipeline,
        bg_tex: &wgpu::BindGroup,
        target: &wgpu::TextureView,
        label: &str,
    ) {
        let mut rpass = encoder.begin_render_pass(&wgpu::RenderPassDescriptor {
            label: Some(label),
            color_attachments: &[Some(wgpu::RenderPassColorAttachment {
                view: target,
                depth_slice: None,
                resolve_target: None,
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
        rpass.set_pipeline(pipeline);
        rpass.set_bind_group(0, &self.bg_uniform, &[]);
        rpass.set_bind_group(1, bg_tex, &[]);
        rpass.draw(0..3, 0..1);
    }
}

impl VisualizerPipeline for FluidPipeline {
    fn name(&self) -> &'static str {
        "navier_stokes_fluid"
    }

    fn resize(&mut self, device: &wgpu::Device, width: u32, height: u32, format: wgpu::TextureFormat) {
        self.width = width.max(1);
        self.height = height.max(1);
        if format != self.target_format {
            self.p_composite = make_pipe(device, &self.layout, &self.shader, "fs_composite", format, "fluid_composite");
            self.target_format = format;
        }
        // Keep field references alive for future dynamic sim-res scaling.
        let _ = (&self.bgl_tex, &self.sampler, &self.bg_dye_a, &self.bg_vel_a, &self.bg_vel_b);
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
        let raw_dt = (time - self.last_time).clamp(1.0 / 240.0, 1.0 / 20.0);
        self.last_time = time;
        let uniforms = FluidUniforms::from_params(params, self.width, self.height, time, raw_dt, audio);
        queue.write_buffer(&self.uniform_buf, 0, bytemuck::bytes_of(&uniforms));
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        _width: u32,
        _height: u32,
    ) {
        // 1. Splat musical velocity jets: vel_b -> vel_a
        self.run_pass(encoder, &self.p_splat_vel, &self.bg_vel_b, &self.vel_a.view, "fluid_splat_vel");

        // 2. Splat musical dye bursts: dye_a -> dye_b
        self.run_pass(encoder, &self.p_splat_dye, &self.bg_dye_a, &self.dye_b.view, "fluid_splat_dye");

        // 3. Curl of vel_a -> curl
        self.run_pass(encoder, &self.p_curl, &self.bg_vel_a, &self.curl.view, "fluid_curl");

        // 4. Vorticity confinement: (vel_a, curl) -> vel_b
        self.run_pass(encoder, &self.p_vorticity, &self.bg_vel_a_curl, &self.vel_b.view, "fluid_vorticity");

        // 5. Divergence of vel_b -> div
        self.run_pass(encoder, &self.p_divergence, &self.bg_vel_b, &self.div.view, "fluid_divergence");

        // 6. Jacobi pressure projection (12 iterations, ends in pres_a)
        for i in 0..PRESSURE_ITERS {
            if i % 2 == 0 {
                self.run_pass(encoder, &self.p_pressure, &self.bg_pres_a_div, &self.pres_b.view, "fluid_pres_b");
            } else {
                self.run_pass(encoder, &self.p_pressure, &self.bg_pres_b_div, &self.pres_a.view, "fluid_pres_a");
            }
        }

        // 7. Subtract pressure gradient: (vel_b, pres_a) -> vel_a (divergence-free!)
        self.run_pass(encoder, &self.p_grad_sub, &self.bg_vel_b_pres, &self.vel_a.view, "fluid_grad_sub");

        // 8. Advect velocity: vel_a -> vel_b (ready for next frame's splat!)
        self.run_pass(encoder, &self.p_advect_vel, &self.bg_vel_a, &self.vel_b.view, "fluid_advect_vel");

        // 9. Advect dye using incompressible vel_a: (dye_b, vel_a) -> dye_a
        self.run_pass(encoder, &self.p_advect_dye, &self.bg_dye_b_vel_a, &self.dye_a.view, "fluid_advect_dye");

        // 10. Composite final HDR dye + bloom + optional Fluid Edge + transparent alpha
        self.run_pass(encoder, &self.p_composite, &self.bg_dye_a_vel_a, target, "fluid_composite");
    }
}

fn tex_entry(binding: u32) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility: wgpu::ShaderStages::FRAGMENT,
        ty: wgpu::BindingType::Texture {
            sample_type: wgpu::TextureSampleType::Float { filterable: true },
            view_dimension: wgpu::TextureViewDimension::D2,
            multisampled: false,
        },
        count: None,
    }
}

fn make_tex_bg(
    device: &wgpu::Device,
    layout: &wgpu::BindGroupLayout,
    a: &wgpu::TextureView,
    b: &wgpu::TextureView,
    sampler: &wgpu::Sampler,
    label: &str,
) -> wgpu::BindGroup {
    device.create_bind_group(&wgpu::BindGroupDescriptor {
        label: Some(label),
        layout,
        entries: &[
            wgpu::BindGroupEntry {
                binding: 0,
                resource: wgpu::BindingResource::TextureView(a),
            },
            wgpu::BindGroupEntry {
                binding: 1,
                resource: wgpu::BindingResource::TextureView(b),
            },
            wgpu::BindGroupEntry {
                binding: 2,
                resource: wgpu::BindingResource::Sampler(sampler),
            },
        ],
    })
}

fn make_pipe(
    device: &wgpu::Device,
    layout: &wgpu::PipelineLayout,
    shader: &wgpu::ShaderModule,
    entry: &str,
    format: wgpu::TextureFormat,
    label: &str,
) -> wgpu::RenderPipeline {
    device.create_render_pipeline(&wgpu::RenderPipelineDescriptor {
        label: Some(label),
        layout: Some(layout),
        vertex: wgpu::VertexState {
            module: shader,
            entry_point: Some("vs_main"),
            compilation_options: wgpu::PipelineCompilationOptions::default(),
            buffers: &[],
        },
        fragment: Some(wgpu::FragmentState {
            module: shader,
            entry_point: Some(entry),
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
    })
}
