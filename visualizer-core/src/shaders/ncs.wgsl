struct Uniforms {
    resolution: vec2<f32>,
    time: f32,
    bass: f32,
    audio_misc: vec4<f32>,      // x: mid, y: treble, z: energy, w: radius_audio_multiplier
    color: vec4<f32>,           // rgb: particle color (linear), w: opacity
    glow_color: vec4<f32>,      // rgb: glow color (linear), w: glow_intensity
    particle_cfg: vec4<f32>,    // x: size, y: feather, z: add_strength, w: anti_alias
    sphere_cfg: vec4<f32>,      // x: radius_ratio, y: sphere_feather, z: rotation_speed, w: fractal_audio_mixing
    glow_cfg: vec4<f32>,        // x: size_ratio, y: directions, z: quality, w: light_strength
    glow_extra: vec4<f32>,      // x: brightness_offset, y: mix_alpha, z: fractal_audio_multiplier, w: noise_multiplier
    fractal_cfg: vec4<f32>,     // x: octave_multiplier, y: octave_scale, z: f_scale, w: gamma
    fractal_bounds: vec4<f32>,  // x: min_val, y: max_val, z: offset, w: radial_displacement
    displace: vec4<f32>,        // xyz: displacement ratios, w: GLava sorted 8-band fractal audio
    flow: vec4<f32>,            // xyz: flow speed, w: evolution speed
    counts: vec4<u32>,          // x: grid_side, y: grid_type, z: complexity, w: glow_blend_mode
    flags: vec4<u32>,           // x: color_tracking, y: visualizer_style (0=sphere,1=edge,2=both,3=lite,4=lite+edge), z: color_theme (0=custom,1=google)
};

@group(0) @binding(0) var<uniform> u: Uniforms;
@group(0) @binding(1) var<storage, read> spectrum: array<f32>;
@group(0) @binding(2) var<storage, read_write> depth_buf: array<atomic<u32>>;

const TWO_PI: f32 = 6.28318530718;
const PI: f32 = 3.14159265359;
const DEPTH_SCALE: f32 = 48.0;

// C2-smooth quintic gradient noise (Perlin-style) for silky Trapcode-Form-like folds.
fn hash33(p3: vec3<f32>) -> vec3<f32> {
    var p = fract(p3 * vec3<f32>(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx) * 2.0 - 1.0;
}

fn fade(t: vec3<f32>) -> vec3<f32> {
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

fn grad_dot(cell: vec3<f32>, f: vec3<f32>) -> f32 {
    let g = normalize(hash33(cell) + vec3<f32>(0.0001, -0.0002, 0.00015));
    return dot(g, f);
}

fn perlin3(p: vec3<f32>) -> f32 {
    let i = floor(p);
    let f = fract(p);
    let w = fade(f);

    let n000 = grad_dot(i + vec3<f32>(0.0, 0.0, 0.0), f - vec3<f32>(0.0, 0.0, 0.0));
    let n100 = grad_dot(i + vec3<f32>(1.0, 0.0, 0.0), f - vec3<f32>(1.0, 0.0, 0.0));
    let n010 = grad_dot(i + vec3<f32>(0.0, 1.0, 0.0), f - vec3<f32>(0.0, 1.0, 0.0));
    let n110 = grad_dot(i + vec3<f32>(1.0, 1.0, 0.0), f - vec3<f32>(1.0, 1.0, 0.0));
    let n001 = grad_dot(i + vec3<f32>(0.0, 0.0, 1.0), f - vec3<f32>(0.0, 0.0, 1.0));
    let n101 = grad_dot(i + vec3<f32>(1.0, 0.0, 1.0), f - vec3<f32>(1.0, 0.0, 1.0));
    let n011 = grad_dot(i + vec3<f32>(0.0, 1.0, 1.0), f - vec3<f32>(0.0, 1.0, 1.0));
    let n111 = grad_dot(i + vec3<f32>(1.0, 1.0, 1.0), f - vec3<f32>(1.0, 1.0, 1.0));

    let nx00 = mix(n000, n100, w.x);
    let nx10 = mix(n010, n110, w.x);
    let nx01 = mix(n001, n101, w.x);
    let nx11 = mix(n011, n111, w.x);

    let nxy0 = mix(nx00, nx10, w.y);
    let nxy1 = mix(nx01, nx11, w.y);

    return mix(nxy0, nxy1, w.z);
}

fn fractal_noise(p: vec3<f32>) -> f32 {
    var sum = 0.0;
    var amp = 1.0;
    var freq = max(0.2, u.fractal_cfg.z);
    var norm = 0.0;
    let octaves = max(1u, min(u.counts.z, 5u));
    let oct_mult = clamp(u.fractal_cfg.x, 0.05, 0.85);
    let oct_scale = clamp(u.fractal_cfg.y, 0.6, 2.5);

    for (var i = 0u; i < octaves; i = i + 1u) {
        sum += amp * perlin3(p * freq);
        norm += amp;
        amp *= oct_mult;
        freq *= oct_scale * 1.85;
    }

    var n = (sum / max(norm, 0.0001)) * 1.85 * u.glow_extra.w;
    let sign_n = select(-1.0, 1.0, n >= 0.0);
    n = sign_n * pow(abs(n), max(0.25, u.fractal_cfg.w)) + u.fractal_bounds.z;
    return clamp(n, u.fractal_bounds.x, u.fractal_bounds.y);
}

fn sample_spectrum(norm_pos: f32) -> f32 {
    let count = arrayLength(&spectrum);
    if (count == 0u) {
        return 0.0;
    }
    let idx = clamp(norm_pos, 0.0, 1.0) * f32(count - 1u);
    let i0 = u32(floor(idx));
    let i1 = min(i0 + 1u, count - 1u);
    return mix(spectrum[i0], spectrum[i1], fract(idx));
}

// Aspect-uniform distance inward from a rounded viewport perimeter, scaled by half_min.
fn rounded_edge_dist(pos: vec2<f32>, res: vec2<f32>, half_min: f32, corner_r: f32) -> f32 {
    let centered_px = abs(pos - res * 0.5);
    let cr = clamp(corner_r, 0.0, half_min * 0.95);
    let inner_half = max(vec2<f32>(0.0), res * 0.5 - vec2<f32>(cr));
    let q = centered_px - inner_half;
    let sdf = length(max(q, vec2<f32>(0.0))) + min(max(q.x, q.y), 0.0) - cr;
    return max(0.0, -sdf / half_min);
}

// Gentle shoulder compression keeps electric blue saturated while letting hot caustics glow cleanly.
fn soft_highlight(c: vec3<f32>) -> vec3<f32> {
    let peak = max(c.r, max(c.g, c.b));
    if (peak <= 0.72) {
        return max(c, vec3<f32>(0.0));
    }
    let excess = peak - 0.72;
    let mapped = 0.72 + excess / (1.0 + excess * 0.85);
    return max(c, vec3<f32>(0.0)) * (mapped / peak);
}

@compute @workgroup_size(256)
fn cs_clear(@builtin(global_invocation_id) gid: vec3<u32>) {
    let idx = gid.x;
    if (idx < arrayLength(&depth_buf)) {
        atomicStore(&depth_buf[idx], 0u);
    }
}

@compute @workgroup_size(16, 16)
fn cs_scatter(@builtin(global_invocation_id) gid: vec3<u32>) {
    // Only styles 0 (NCS Sphere) and 2 (Sphere + Edge) use atomic scatter.
    if (u.flags.y != 0u && u.flags.y != 2u) {
        return;
    }
    let side = u.counts.x;
    if (gid.x >= side || gid.y >= side) {
        return;
    }

    let w = u32(u.resolution.x);
    let h = u32(u.resolution.y);
    let half_min = min(u.resolution.x, u.resolution.y) * 0.5;
    let center = u.resolution * 0.5;
    let uv = (vec2<f32>(gid.xy) + 0.5) / f32(side);

    var p = vec3<f32>(0.0);
    if (u.counts.y == 0u) {
        let xy = (uv * 2.0 - 1.0) * 1.08;
        let rot = u.time * u.sphere_cfg.z * 0.25;
        let cr = cos(rot);
        let sr = sin(rot);
        let rxy = vec2<f32>(xy.x * cr - xy.y * sr, xy.x * sr + xy.y * cr);
        p = vec3<f32>(rxy, 0.0);
    } else {
        // Golden-ratio angular stagger per ring eliminates radial comb-tooth moiré on the rim.
        let r = sqrt(uv.y) * 1.06;
        let stagger = fract(f32(gid.y) * 0.618034) / max(f32(side), 1.0);
        let theta = (uv.x + stagger) * TWO_PI + u.time * u.sphere_cfg.z;
        p = vec3<f32>(cos(theta) * r, sin(theta) * r, 0.0);
    }

    let base_radius = clamp(u.sphere_cfg.x + u.bass * u.audio_misc.w, 0.25, 0.94);

    // Blend GLava's CPU-sorted 8-band fractal audio (displace.w) with local mirrored spectrum.
    let polar = atan2(p.y, p.x);
    let spec_val = sample_spectrum(abs(polar) / PI);
    let glava_fractal = u.displace.w;
    let audio_mix = mix(glava_fractal, max(glava_fractal, spec_val), u.sphere_cfg.w);

    // Subtle spherical Z curvature stays minimal when silent (no double-ring eyeball!) and
    // billows into sweeping 3D curtains as Z noise displacement activates with audio.
    let xy_r2 = dot(p.xy, p.xy);
    let dome_z = (0.04 + min(audio_mix, 1.0) * 0.14) * sqrt(max(0.0, 1.0 - xy_r2 * 0.68));
    let raw_p = vec3<f32>(p.xy, dome_z);

    // Per-axis rotated flow & swizzled coords mirror NCS_GLava/ncs/1.frag for tumbling silk folds.
    let flow_xyz = u.flow.xyz * u.time;
    let evo = u.time * u.flow.w;
    let p_x = raw_p + vec3<f32>(flow_xyz.x, flow_xyz.y, flow_xyz.z + evo);
    let p_y = vec3<f32>(raw_p.y, raw_p.z, raw_p.x) + vec3<f32>(flow_xyz.y, flow_xyz.z, flow_xyz.x + evo) + vec3<f32>(3.7, 1.9, 2.3);
    let p_z = vec3<f32>(raw_p.z, raw_p.x, raw_p.y) + vec3<f32>(flow_xyz.z, flow_xyz.x, flow_xyz.y + evo) + vec3<f32>(1.3, 4.9, 3.1);

    let nx = fractal_noise(p_x);
    let ny = fractal_noise(p_y);
    let nz = fractal_noise(p_z);

    // Whisper-soft breathing when silent; sweeping dotted curtains on music.
    let audio_amp = 0.14 + audio_mix * u.glow_extra.z;
    if (u.fractal_bounds.w > 0.5) {
        let len_p = max(length(raw_p), 0.0001);
        let dir = raw_p / len_p;
        p = raw_p + dir * (nx * u.displace.x * audio_amp);
    } else {
        p = raw_p + vec3<f32>(
            nx * u.displace.x,
            ny * u.displace.y,
            nz * u.displace.z,
        ) * audio_amp;
    }

    // Project inner particles smoothly onto the 3D sphere shell (creating crisp sweeping
    // interior curtains in 2D projection via Z depth) while clamping overshoot tight to the rim.
    let dist_from_center = length(p);
    let feather = max(0.06, u.sphere_cfg.y * 0.90);
    let aa_eps = max(0.001, u.particle_cfg.w / max(half_min * 2.0, 1.0));

    if (dist_from_center > 0.0001 && dist_from_center <= base_radius) {
        let dir = p / dist_from_center;
        var diff = base_radius - dist_from_center;
        let band = smoothstep(0.0, feather * base_radius, diff);
        diff *= clamp(band + aa_eps, aa_eps, 1.0 + aa_eps);
        p += dir * diff;
    } else if (dist_from_center > base_radius) {
        let dir = p / dist_from_center;
        let overshoot = dist_from_center - base_radius;
        let clamped_r = base_radius + overshoot * 0.045;
        p = dir * clamped_r;
    }

    // Razor-sharp outer bubble silhouette matching NCS_GLAVA.png.
    let proj_dist = length(p.xy);
    if (proj_dist > base_radius * 1.022) {
        return;
    }
    let rim_fade = select(
        1.0,
        smoothstep(base_radius * 1.022, base_radius * 0.990, proj_dist),
        proj_dist > base_radius * 0.990,
    );
    if (rim_fade <= 0.01) {
        return;
    }

    // Subtle front/back depth weighting gives 3D parallax sheen to overlapping curtains.
    let depth_sheen = mix(0.76, 1.15, clamp(p.z / max(base_radius, 0.1) * 0.5 + 0.5, 0.0, 1.0));

    // Aspect-independent projection into viewport pixels.
    let projected = center + p.xy * half_min;
    let px_radius = max(0.88, u.particle_cfg.x * 0.58 * (half_min / 300.0));
    let r_ceil = i32(ceil(px_radius));
    let base_x = i32(floor(projected.x));
    let base_y = i32(floor(projected.y));
    let p_feather = max(0.2, u.particle_cfg.y);

    for (var dy = -r_ceil; dy <= r_ceil; dy = dy + 1) {
        let py = base_y + dy;
        if (py < 0 || u32(py) >= h) {
            continue;
        }
        for (var dx = -r_ceil; dx <= r_ceil; dx = dx + 1) {
            let px = base_x + dx;
            if (px < 0 || u32(px) >= w) {
                continue;
            }
            let sample_pos = vec2<f32>(f32(px) + 0.5, f32(py) + 0.5);
            let dist = length(sample_pos - projected);
            if (dist <= px_radius) {
                let falloff = pow(max(0.0, 1.0 - dist / px_radius), 1.0 / p_feather);
                let contrib = u32(max(1.0, falloff * rim_fade * depth_sheen * DEPTH_SCALE));
                atomicAdd(&depth_buf[u32(py) * w + u32(px)], contrib);
            }
        }
    }
}

struct VsOut {
    @builtin(position) pos: vec4<f32>,
    @location(0) uv: vec2<f32>,
};

@vertex
fn vs_main(@builtin(vertex_index) vid: u32) -> VsOut {
    var positions = array<vec2<f32>, 3>(
        vec2<f32>(-1.0, -1.0),
        vec2<f32>(3.0, -1.0),
        vec2<f32>(-1.0, 3.0),
    );
    var out: VsOut;
    let p = positions[vid];
    out.pos = vec4<f32>(p, 0.0, 1.0);
    out.uv = vec2<f32>(p.x * 0.5 + 0.5, 0.5 - p.y * 0.5);
    return out;
}

fn read_depth_norm(px: i32, py: i32) -> f32 {
    let w = i32(u.resolution.x);
    let h = i32(u.resolution.y);
    if (px < 0 || py < 0 || px >= w || py >= h) {
        return 0.0;
    }
    return f32(atomicLoad(&depth_buf[u32(py) * u32(w) + u32(px)])) / DEPTH_SCALE;
}

// Calibrated from NCS_GLava/ncs/2.frag so single-layer dots shine deep cobalt blue
// while piled-up caustics blaze crisp electric cyan-white.
fn resolve_depth(depth: f32) -> f32 {
    if (depth <= 0.0005) {
        return 0.0;
    }
    let p_size = max(1.0, u.particle_cfg.x * 0.58);
    let opacity = clamp(u.color.w, 0.01, 0.99);
    let add_s = clamp(u.particle_cfg.z, 0.0, 1.5);
    let scaled = depth / p_size;
    let alpha = 1.0 - pow(1.0 - opacity, scaled * 1.35);
    let overlap_boost = max(0.08, pow(max(scaled, 0.001), 0.24 + add_s * 0.62) - add_s * 0.14);
    return clamp(alpha * overlap_boost * 1.48, 0.0, 3.8);
}

fn google_rainbow(t: f32) -> vec3<f32> {
    let g_blue = vec3<f32>(0.054, 0.235, 0.905);
    let g_red = vec3<f32>(0.823, 0.056, 0.036);
    let g_yellow = vec3<f32>(0.965, 0.503, 0.002);
    let g_green = vec3<f32>(0.034, 0.392, 0.086);

    let phase = fract(t) * 4.0;
    let s = smoothstep(0.0, 1.0, fract(phase));
    if (phase < 1.0) {
        return mix(g_blue, g_red, s);
    } else if (phase < 2.0) {
        return mix(g_red, g_yellow, s);
    } else if (phase < 3.0) {
        return mix(g_yellow, g_green, s);
    }
    return mix(g_green, g_blue, s);
}

fn track_color(base: vec3<f32>, energy: f32, uv: vec2<f32>) -> vec3<f32> {
    if (u.flags.x == 0u) {
        return base;
    }
    let shift = 0.5 + 0.5 * sin(u.time * 0.65 + uv.x * 2.8 + energy * 2.2);
    let accent = vec3<f32>(0.25, 0.08, 0.95);
    return mix(base, accent, shift * (0.25 + 0.30 * energy));
}

@fragment
fn fs_main(in: VsOut) -> @location(0) vec4<f32> {
    let px = i32(floor(in.pos.x));
    let py = i32(floor(in.pos.y));
    let min_dim = max(min(u.resolution.x, u.resolution.y), 1.0);
    let half_min = min_dim * 0.5;
    let style = u.flags.y;
    let is_google = u.flags.z == 1u;
    let centered = in.uv - vec2<f32>(0.5, 0.5);
    let angle_norm = (atan2(centered.y, centered.x) / TWO_PI) + 0.5;
    let google_phase = angle_norm + length(centered) * 0.35 + u.time * 0.14 + u.audio_misc.z * 0.08;
    let base_col = select(
        track_color(u.color.rgb, u.audio_misc.z, in.uv),
        google_rainbow(google_phase),
        is_google,
    );
    let g_col = select(
        track_color(u.glow_color.rgb, u.audio_misc.z, in.uv),
        google_rainbow(google_phase + 0.16) * 0.90,
        is_google,
    );
    let mix_alpha = clamp(u.glow_extra.y, 0.0, 1.0);

    var rgb = vec3<f32>(0.0);

    // NCS Particle Sphere resolve + tight multi-direction radial glow (styles 0 & 2).
    if (style == 0u || style == 2u) {
        let center_d = read_depth_norm(px, py);
        let core_i = resolve_depth(center_d);
        let hot_tint = mix(base_col, vec3<f32>(0.68, 0.94, 1.0), 0.62);
        let caustic_t = smoothstep(0.65, 2.6, core_i);
        let core_rgb = mix(base_col, hot_tint, caustic_t * 0.68) * core_i;
        let core_alpha = clamp(core_i, 0.0, 1.0);

        let glow_radius = max(1.0, u.glow_cfg.x * min_dim);
        let dirs = max(6u, min(u32(u.glow_cfg.y), 24u));
        let qual = max(1u, min(u32(u.glow_cfg.z), 8u));
        var glow_acc = 0.0;
        var weight_sum = 0.0;

        for (var d = 0u; d < dirs; d = d + 1u) {
            let ang = (f32(d) / f32(dirs)) * TWO_PI;
            let dir_v = vec2<f32>(cos(ang), sin(ang));
            for (var q = 1u; q <= qual; q = q + 1u) {
                let step_t = f32(q) / f32(qual);
                let off = dir_v * (glow_radius * step_t);
                let sd = read_depth_norm(px + i32(round(off.x)), py + i32(round(off.y)));
                let si = clamp(resolve_depth(sd), 0.0, 2.2);
                let w_dist = exp(-step_t * 2.15);
                glow_acc += si * w_dist;
                weight_sum += w_dist;
            }
        }

        let glow_norm = glow_acc / max(weight_sum, 0.001);
        let glow_rgb = g_col * (glow_norm * max(0.0, u.glow_color.w + u.glow_extra.x) * 1.45 * mix_alpha);

        if (u.counts.w == 1u) {
            rgb = core_rgb + glow_rgb;
        } else {
            rgb = mix(glow_rgb, core_rgb, core_alpha);
        }

        let lum = length(rgb);
        if (lum > 0.0001) {
            let lift = u.glow_cfg.w + (1.0 - u.glow_cfg.w) * (1.0 - exp(-lum * 1.15));
            rgb *= (0.74 + lift * 0.50);
        }
        rgb = soft_highlight(rgb);
    }

    // Sleek, aspect-uniform rounded Fluid Edge ambient border glow (styles 1, 2, and 4).
    if (style == 1u || style == 2u || style == 4u) {
        let corner_r = half_min * 0.16;
        let edge_dist = rounded_edge_dist(in.pos.xy, u.resolution, half_min, corner_r);
        let p_norm = (in.pos.xy - u.resolution * 0.5) / half_min;
        let border_coord = vec3<f32>(p_norm.x * 1.15, p_norm.y * 1.15, u.time * (0.24 + u.flow.w * 0.85));
        let wave = 0.5 + 0.5 * (
            sin(p_norm.x * 2.6 + u.time * (0.7 + u.flow.w * 1.8)) * 0.30 +
            sin(p_norm.y * 2.4 - u.time * (0.6 + u.flow.w * 1.4)) * 0.25 +
            perlin3(border_coord) * 0.45
        );
        let bass = u.bass;
        let energy = u.audio_misc.z;
        let spec_angle = abs(atan2(p_norm.y, p_norm.x)) / PI;
        let local_spec = sample_spectrum(spec_angle);

        let thickness = 0.065 + 0.095 * wave * (0.30 + energy * 0.90) + bass * 0.080 + local_spec * 0.040;
        let falloff = pow(clamp(1.0 - edge_dist / max(thickness, 0.001), 0.0, 1.0), 3.15);
        let rim_core = pow(clamp(1.0 - edge_dist / 0.016, 0.0, 1.0), 2.5) * (0.14 + bass * 0.42);
        let edge_strength = (falloff * (0.30 + energy * 0.85) + rim_core) * max(0.08, u.glow_color.w * 0.72) * mix_alpha;
        let edge_col = select(
            mix(g_col, base_col, wave * 0.55),
            google_rainbow(angle_norm + u.time * 0.16 + wave * 0.10),
            is_google,
        );
        rgb += edge_col * edge_strength;
    }

    var bg = vec3<f32>(0.0028, 0.0042, 0.010);
    if (is_google) {
        let wash = google_rainbow(in.uv.x * 0.45 + in.uv.y * 0.25 + u.time * 0.06);
        bg += wash * (0.006 + u.audio_misc.z * 0.008);
    }
    return vec4<f32>(bg + soft_highlight(rgb), 1.0);
}
