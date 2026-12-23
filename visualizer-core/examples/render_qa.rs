use auralis_visualizer_core::{
    AudioProcessor, NcsParams, NcsPipeline, PresetId, VisualizerPipeline, demo_audio_frame,
};
use auralis_visualizer_core::pipelines::ncs::{adapter_supports_full_atomic, recommended_limits};

fn save_ppm(path: &std::path::Path, w: u32, h: u32, rgba: &[u8]) {
    let mut out = Vec::with_capacity((w * h * 3) as usize + 32);
    out.extend_from_slice(format!("P6\n{w} {h}\n255\n").as_bytes());
    for chunk in rgba.chunks_exact(4) {
        out.push(chunk[0]);
        out.push(chunk[1]);
        out.push(chunk[2]);
    }
    std::fs::write(path, out).expect("write ppm");
}

fn render_preset(
    device: &wgpu::Device,
    queue: &wgpu::Queue,
    pipeline: &mut NcsPipeline,
    tex: &wgpu::Texture,
    view: &wgpu::TextureView,
    staging: &wgpu::Buffer,
    padded: u32,
    w: u32,
    h: u32,
    params: &NcsParams,
    time: f32,
    label: &str,
    out_dir: &std::path::Path,
) {
    let mut proc = AudioProcessor::default();
    proc.configure(params.audio_dsp_config());
    let mut audio_out = demo_audio_frame(time);
    for step in 0..8 {
        let frame = demo_audio_frame((time - 0.14 + step as f32 * 0.02).max(0.0));
        audio_out = proc.process(&frame).clone();
    }

    pipeline.prepare_for_params(device, params);
    let t0 = std::time::Instant::now();
    pipeline.update(queue, params, &audio_out, time, w, h);

    let mut encoder = device.create_command_encoder(&wgpu::CommandEncoderDescriptor {
        label: Some("qa_encoder"),
    });
    pipeline.encode(&mut encoder, view, w, h);
    encoder.copy_texture_to_buffer(
        wgpu::TexelCopyTextureInfo {
            texture: tex,
            mip_level: 0,
            origin: wgpu::Origin3d::ZERO,
            aspect: wgpu::TextureAspect::All,
        },
        wgpu::TexelCopyBufferInfo {
            buffer: staging,
            layout: wgpu::TexelCopyBufferLayout {
                offset: 0,
                bytes_per_row: Some(padded),
                rows_per_image: Some(h),
            },
        },
        wgpu::Extent3d {
            width: w,
            height: h,
            depth_or_array_layers: 1,
        },
    );
    queue.submit(std::iter::once(encoder.finish()));

    let slice = staging.slice(..);
    let (tx, rx) = std::sync::mpsc::channel();
    slice.map_async(wgpu::MapMode::Read, move |res| {
        let _ = tx.send(res);
    });
    let _ = device.poll(wgpu::PollType::Wait {
        submission_index: None,
        timeout: None,
    });
    rx.recv().unwrap().unwrap();
    let elapsed_ms = t0.elapsed().as_secs_f32() * 1000.0;

    let mapped = slice.get_mapped_range().unwrap();
    let unpadded = (w * 4) as usize;
    let mut rgba = vec![0u8; (w * h * 4) as usize];
    for row in 0..(h as usize) {
        let s = row * padded as usize;
        let d = row * unpadded;
        rgba[d..d + unpadded].copy_from_slice(&mapped[s..s + unpadded]);
    }
    drop(mapped);
    staging.unmap();

    let non_black = rgba.chunks_exact(4).filter(|p| p[0] > 15 || p[1] > 15 || p[2] > 15).count();
    let total = (w * h) as usize;
    eprintln!(
        "rendered {label:<18} ({}) in {elapsed_ms:6.2} ms | lit pixels: {:5.1}%",
        pipeline.name(),
        non_black as f32 * 100.0 / total as f32
    );
    save_ppm(&out_dir.join(format!("{label}.ppm")), w, h, &rgba);
}

fn main() {
    let w = 512u32;
    let h = 512u32;
    let out_dir = std::path::PathBuf::from("visualizer-core/target/qa");
    std::fs::create_dir_all(&out_dir).unwrap();

    let instance = wgpu::Instance::new(wgpu::InstanceDescriptor::new_without_display_handle());
    let adapter = pollster::block_on(instance.request_adapter(&wgpu::RequestAdapterOptions {
        power_preference: wgpu::PowerPreference::default(),
        compatible_surface: None,
        force_fallback_adapter: false,
        apply_limit_buckets: false,
    }))
    .expect("GPU adapter");
    eprintln!("Adapter: {:?} | full_atomic={}", adapter.get_info().name, adapter_supports_full_atomic(&adapter));

    let full_ok = adapter_supports_full_atomic(&adapter);
    let (device, queue) = pollster::block_on(adapter.request_device(&wgpu::DeviceDescriptor {
        label: Some("qa_device"),
        required_features: wgpu::Features::empty(),
        required_limits: recommended_limits(&adapter),
        default_queue: wgpu::QueueDescriptor::default(),
        experimental_features: wgpu::ExperimentalFeatures::disabled(),
        memory_hints: wgpu::MemoryHints::Performance,
        trace: wgpu::Trace::Off,
    }))
    .expect("device");

    let format = wgpu::TextureFormat::Rgba8UnormSrgb;
    let tex = device.create_texture(&wgpu::TextureDescriptor {
        label: Some("qa_tex"),
        size: wgpu::Extent3d { width: w, height: h, depth_or_array_layers: 1 },
        mip_level_count: 1,
        sample_count: 1,
        dimension: wgpu::TextureDimension::D2,
        format,
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::COPY_SRC,
        view_formats: &[],
        texture_binding_view_dimension: None,
    });
    let view = tex.create_view(&wgpu::TextureViewDescriptor::default());
    let align = wgpu::COPY_BYTES_PER_ROW_ALIGNMENT;
    let padded = ((w * 4 + align - 1) / align) * align;
    let staging = device.create_buffer(&wgpu::BufferDescriptor {
        label: Some("qa_staging"),
        size: (padded as u64) * (h as u64),
        usage: wgpu::BufferUsages::COPY_DST | wgpu::BufferUsages::MAP_READ,
        mapped_at_creation: false,
    });

    let mut pipeline = NcsPipeline::new_with_capability(&device, w, h, format, &NcsParams::fluid_edge(), full_ok);

    let cases: &[(&str, PresetId, f32)] = &[
        ("classic_blue", PresetId::ClassicBlue, 1.48),
        ("wayves_default", PresetId::WayvesDefault, 1.48),
        ("wayves_mic", PresetId::WayvesMic, 1.48),
        ("wayves_shell", PresetId::WayvesShell, 1.48),
        ("glava_purple", PresetId::GlavaPurple, 1.48),
        ("glava_crimson", PresetId::GlavaCrimson, 1.48),
        ("fluid_edge", PresetId::FluidEdge, 1.48),
        ("android_style", PresetId::AndroidStyle, 1.48),
        ("ultra_sphere", PresetId::UltraSphere, 1.48),
        ("low_end_ncs", PresetId::LowEndNcs, 1.48),
    ];

    for (name, preset, t) in cases {
        let p = preset.to_params();
        render_preset(&device, &queue, &mut pipeline, &tex, &view, &staging, padded, w, h, &p, *t, name, &out_dir);
    }
}
