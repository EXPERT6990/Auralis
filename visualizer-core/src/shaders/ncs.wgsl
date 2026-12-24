// Auralis Full Atomic NCS Visualizer Shader (WGSL)
//
// Portions adapted from:
// - WayVes (GPL-3.0-only): shaders/ncs/fragment/{1,2}.frag, shaders/utils/post-processing/glow/fragment/1.frag
// - NCS_Spectrum_GLava (GPL-3.0): ncs/{1,2,3}.frag
// - Classic Perlin noise, periodic variant (pnoise), from https://github.com/stegu/webgl-noise
//   Copyright (C) 2011-2016 by Stefan Gustavson (MIT License)
// See LICENSE and THIRD_PARTY_NOTICES.md in the repository root.

struct Uniforms {
    resolution: vec2<f32>,
    time: f32,
    bass: f32,
    audio_misc: vec4<f32>,      // x: mid, y: treble, z: energy, w: radius_audio_multiplier
    color: vec4<f32>,           // rgb: particle color (linear), w: opacity
    glow_color: vec4<f32>,      // rgb: glow color (linear), w: glow_intensity
    particle_cfg: vec4<f32>,    // x: size, y: feather, z: add_strength, w: anti_alias
    sphere_cfg: vec4<f32>,      // x: radius_ratio, y: sphere_feather, z: rotation_speed, w: fractal_audio_mixing
    glow_cfg: vec4<f32>,        // x: size_x_ratio, y: directions, z: quality, w: light_strength
    glow_extra: vec4<f32>,      // x: brightness_offset, y: mix_alpha, z: fractal_audio_multiplier, w: noise_multiplier
    fractal_cfg: vec4<f32>,     // x: octave_multiplier, y: octave_scale, z: f_scale, w: gamma
    fractal_bounds: vec4<f32>,  // x: min_val, y: max_val, z: offset, w: radial_displacement
    displace: vec4<f32>,        // xyz: displacement ratios (screen half_min), w: sorted 8-band fractal audio
    flow: vec4<f32>,            // xyz: flow speed, w: evolution speed
    form_scale: vec4<f32>,      // xyz: baseForm.scale, w: grid_z_size
    rotation_angles: vec4<f32>, // xyz: Euler angles (deg), w: opacity_multiplier
    rotation_center: vec4<f32>, // xyz: rotation pivot offset (ratio), w: sphere_strength
    sphere_center: vec4<f32>,   // xyz: sphere center offset (ratio), w: constant_noise_multiplier
    sphere_scale: vec4<f32>,    // xyz: sphere push scale, w: affect_opacity
    fractal_dims: vec4<f32>,    // xyzw: fractal domain dimensions divisor
    fractal_fx: vec4<f32>,      // x: affect_size, y: noise_type (0=norm,1=abs), z: loop_frames, w: loop_enabled
    glow_adv: vec4<f32>,        // x: size_y_ratio, y: offset_angle_deg, z: max_angle_deg, w: color_influence
    counts: vec4<u32>,          // x: grid_side, y: grid_type (0=rect,1=sphere,2=polar), z: complexity, w: glow_blend_mode
    flags: vec4<u32>,           // x: color_tracking, y: visualizer_style, z: color_theme, w: packed_flags
    extra_u: vec4<u32>,         // x: grid_z_layers, y: glow_passes, z: glow_is_final_pass, w: reserved
};

@group(0) @binding(0) var<uniform> u: Uniforms;
@group(0) @binding(1) var<storage, read> spectrum: array<f32>;
@group(0) @binding(2) var<storage, read_write> depth_buf: array<atomic<u32>>;
@group(0) @binding(3) var<storage, read_write> color_buf: array<atomic<u32>>;
@group(1) @binding(0) var prev_tex: texture_2d<f32>;
@group(1) @binding(1) var prev_samp: sampler;

const TWO_PI: f32 = 6.28318530718;
const PI: f32 = 3.14159265359;
const DEG_TO_RAD: f32 = 0.0174532925199;
const DEPTH_SCALE: f32 = 256.0;
const COLOR_SCALE: f32 = 64.0;

// ---- Stefan Gustavson's 4D Periodic Perlin Noise (MIT, webgl-noise) ----
fn mod289(x: vec4<f32>) -> vec4<f32> {
    return x - floor(x * (1.0 / 289.0)) * 289.0;
}

fn permute(x: vec4<f32>) -> vec4<f32> {
    return mod289(((x * 34.0) + 1.0) * x);
}

fn taylor_inv_sqrt(r: vec4<f32>) -> vec4<f32> {
    return 1.79284291400159 - 0.85373472095314 * r;
}

fn fade4(t: vec4<f32>) -> vec4<f32> {
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

fn mod_rep(x: vec4<f32>, rep: vec4<f32>) -> vec4<f32> {
    let has_rep = rep > vec4<f32>(0.5);
    let safe_rep = max(rep, vec4<f32>(1.0));
    let wrapped = x - safe_rep * floor(x / safe_rep);
    return select(x, wrapped, has_rep);
}

fn pnoise(P: vec4<f32>, rep: vec4<f32>) -> f32 {
    var Pi0 = mod_rep(floor(P), rep);
    var Pi1 = mod_rep(Pi0 + 1.0, rep);
    Pi0 = mod289(Pi0);
    Pi1 = mod289(Pi1);
    let Pf0 = fract(P);
    let Pf1 = Pf0 - 1.0;

    let ix = vec4<f32>(Pi0.x, Pi1.x, Pi0.x, Pi1.x);
    let iy = vec4<f32>(Pi0.y, Pi0.y, Pi1.y, Pi1.y);
    let iz0 = vec4<f32>(Pi0.z);
    let iz1 = vec4<f32>(Pi1.z);
    let iw0 = vec4<f32>(Pi0.w);
    let iw1 = vec4<f32>(Pi1.w);

    let ixy = permute(permute(ix) + iy);
    let ixy0 = permute(ixy + iz0);
    let ixy1 = permute(ixy + iz1);
    let ixy00 = permute(ixy0 + iw0);
    let ixy01 = permute(ixy0 + iw1);
    let ixy10 = permute(ixy1 + iw0);
    let ixy11 = permute(ixy1 + iw1);

    var gx00 = ixy00 / 7.0;
    var gy00 = floor(gx00) / 7.0;
    var gz00 = floor(gy00) / 6.0;
    gx00 = fract(gx00) - 0.5;
    gy00 = fract(gy00) - 0.5;
    gz00 = fract(gz00) - 0.5;
    let gw00 = vec4<f32>(0.75) - abs(gx00) - abs(gy00) - abs(gz00);
    let sw00 = step(gw00, vec4<f32>(0.0));
    gx00 -= sw00 * (step(vec4<f32>(0.0), gx00) - 0.5);
    gy00 -= sw00 * (step(vec4<f32>(0.0), gy00) - 0.5);

    var gx01 = ixy01 / 7.0;
    var gy01 = floor(gx01) / 7.0;
    var gz01 = floor(gy01) / 6.0;
    gx01 = fract(gx01) - 0.5;
    gy01 = fract(gy01) - 0.5;
    gz01 = fract(gz01) - 0.5;
    let gw01 = vec4<f32>(0.75) - abs(gx01) - abs(gy01) - abs(gz01);
    let sw01 = step(gw01, vec4<f32>(0.0));
    gx01 -= sw01 * (step(vec4<f32>(0.0), gx01) - 0.5);
    gy01 -= sw01 * (step(vec4<f32>(0.0), gy01) - 0.5);

    var gx10 = ixy10 / 7.0;
    var gy10 = floor(gx10) / 7.0;
    var gz10 = floor(gy10) / 6.0;
    gx10 = fract(gx10) - 0.5;
    gy10 = fract(gy10) - 0.5;
    gz10 = fract(gz10) - 0.5;
    let gw10 = vec4<f32>(0.75) - abs(gx10) - abs(gy10) - abs(gz10);
    let sw10 = step(gw10, vec4<f32>(0.0));
    gx10 -= sw10 * (step(vec4<f32>(0.0), gx10) - 0.5);
    gy10 -= sw10 * (step(vec4<f32>(0.0), gy10) - 0.5);

    var gx11 = ixy11 / 7.0;
    var gy11 = floor(gx11) / 7.0;
    var gz11 = floor(gy11) / 6.0;
    gx11 = fract(gx11) - 0.5;
    gy11 = fract(gy11) - 0.5;
    gz11 = fract(gz11) - 0.5;
    let gw11 = vec4<f32>(0.75) - abs(gx11) - abs(gy11) - abs(gz11);
    let sw11 = step(gw11, vec4<f32>(0.0));
    gx11 -= sw11 * (step(vec4<f32>(0.0), gx11) - 0.5);
    gy11 -= sw11 * (step(vec4<f32>(0.0), gy11) - 0.5);

    var g0000 = vec4<f32>(gx00.x, gy00.x, gz00.x, gw00.x);
    var g1000 = vec4<f32>(gx00.y, gy00.y, gz00.y, gw00.y);
    var g0100 = vec4<f32>(gx00.z, gy00.z, gz00.z, gw00.z);
    var g1100 = vec4<f32>(gx00.w, gy00.w, gz00.w, gw00.w);
    var g0010 = vec4<f32>(gx10.x, gy10.x, gz10.x, gw10.x);
    var g1010 = vec4<f32>(gx10.y, gy10.y, gz10.y, gw10.y);
    var g0110 = vec4<f32>(gx10.z, gy10.z, gz10.z, gw10.z);
    var g1110 = vec4<f32>(gx10.w, gy10.w, gz10.w, gw10.w);
    var g0001 = vec4<f32>(gx01.x, gy01.x, gz01.x, gw01.x);
    var g1001 = vec4<f32>(gx01.y, gy01.y, gz01.y, gw01.y);
    var g0101 = vec4<f32>(gx01.z, gy01.z, gz01.z, gw01.z);
    var g1101 = vec4<f32>(gx01.w, gy01.w, gz01.w, gw01.w);
    var g0011 = vec4<f32>(gx11.x, gy11.x, gz11.x, gw11.x);
    var g1011 = vec4<f32>(gx11.y, gy11.y, gz11.y, gw11.y);
    var g0111 = vec4<f32>(gx11.z, gy11.z, gz11.z, gw11.z);
    var g1111 = vec4<f32>(gx11.w, gy11.w, gz11.w, gw11.w);

    let norm00 = taylor_inv_sqrt(vec4<f32>(dot(g0000, g0000), dot(g0100, g0100), dot(g1000, g1000), dot(g1100, g1100)));
    g0000 *= norm00.x; g0100 *= norm00.y; g1000 *= norm00.z; g1100 *= norm00.w;

    let norm01 = taylor_inv_sqrt(vec4<f32>(dot(g0001, g0001), dot(g0101, g0101), dot(g1001, g1001), dot(g1101, g1101)));
    g0001 *= norm01.x; g0101 *= norm01.y; g1001 *= norm01.z; g1101 *= norm01.w;

    let norm10 = taylor_inv_sqrt(vec4<f32>(dot(g0010, g0010), dot(g0110, g0110), dot(g1010, g1010), dot(g1110, g1110)));
    g0010 *= norm10.x; g0110 *= norm10.y; g1010 *= norm10.z; g1110 *= norm10.w;

    let norm11 = taylor_inv_sqrt(vec4<f32>(dot(g0011, g0011), dot(g0111, g0111), dot(g1011, g1011), dot(g1111, g1111)));
    g0011 *= norm11.x; g0111 *= norm11.y; g1011 *= norm11.z; g1111 *= norm11.w;

    let n0000 = dot(g0000, Pf0);
    let n1000 = dot(g1000, vec4<f32>(Pf1.x, Pf0.yzw));
    let n0100 = dot(g0100, vec4<f32>(Pf0.x, Pf1.y, Pf0.zw));
    let n1100 = dot(g1100, vec4<f32>(Pf1.xy, Pf0.zw));
    let n0010 = dot(g0010, vec4<f32>(Pf0.xy, Pf1.z, Pf0.w));
    let n1010 = dot(g1010, vec4<f32>(Pf1.x, Pf0.y, Pf1.z, Pf0.w));
    let n0110 = dot(g0110, vec4<f32>(Pf0.x, Pf1.yz, Pf0.w));
    let n1110 = dot(g1110, vec4<f32>(Pf1.xyz, Pf0.w));
    let n0001 = dot(g0001, vec4<f32>(Pf0.xyz, Pf1.w));
    let n1001 = dot(g1001, vec4<f32>(Pf1.x, Pf0.yz, Pf1.w));
    let n0101 = dot(g0101, vec4<f32>(Pf0.x, Pf1.y, Pf0.z, Pf1.w));
    let n1101 = dot(g1101, vec4<f32>(Pf1.xy, Pf0.z, Pf1.w));
    let n0011 = dot(g0011, vec4<f32>(Pf0.xy, Pf1.zw));
    let n1011 = dot(g1011, vec4<f32>(Pf1.x, Pf0.y, Pf1.zw));
    let n0111 = dot(g0111, vec4<f32>(Pf0.x, Pf1.yzw));
    let n1111 = dot(g1111, Pf1);

    let f_xyzw = fade4(Pf0);
    let n_0w = mix(vec4<f32>(n0000, n1000, n0100, n1100), vec4<f32>(n0001, n1001, n0101, n1101), f_xyzw.w);
    let n_1w = mix(vec4<f32>(n0010, n1010, n0110, n1110), vec4<f32>(n0011, n1011, n0111, n1111), f_xyzw.w);
    let n_zw = mix(n_0w, n_1w, f_xyzw.z);
    let n_yzw = mix(n_zw.xy, n_zw.zw, f_xyzw.y);
    return 2.2 * mix(n_yzw.x, n_yzw.y, f_xyzw.x);
}

fn rotate_xyz(p: vec3<f32>, angles_deg: vec3<f32>) -> vec3<f32> {
    let rx = angles_deg.x * DEG_TO_RAD;
    let ry = angles_deg.y * DEG_TO_RAD;
    let rz = angles_deg.z * DEG_TO_RAD;

    var v = p;
    // X rotation
    let cx = cos(rx); let sx = sin(rx);
    v = vec3<f32>(v.x, v.y * cx - v.z * sx, v.y * sx + v.z * cx);
    // Y rotation
    let cy = cos(ry); let sy = sin(ry);
    v = vec3<f32>(v.x * cy + v.z * sy, v.y, -v.x * sy + v.z * cy);
    // Z rotation
    let cz = cos(rz); let sz = sin(rz);
    v = vec3<f32>(v.x * cz - v.y * sz, v.x * sz + v.y * cz, v.z);
    return v;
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

// WayVes / GLava fbm3 with exact octave scaling and optional periodic looping.
fn fbm4(p_raw: vec4<f32>, flow_raw: vec4<f32>, audio_drive: f32) -> f32 {
    let dims = max(u.fractal_dims, vec4<f32>(0.05));
    let f_scale_base = max(0.05, u.fractal_cfg.z) * 0.5;
    let loop_on = u.fractal_fx.w > 0.5;
    let loop_frames = max(1.0, u.fractal_fx.z) / 60.0;

    var rep = vec4<f32>(0.0);
    var new_scale = vec4<f32>(f_scale_base);
    if (loop_on) {
        let f_loop = flow_raw * loop_frames;
        let nonzero = abs(f_loop) > vec4<f32>(1e-4);
        let safe_floop = select(vec4<f32>(1.0), abs(f_loop), nonzero);
        let rep_abs = max(round(vec4<f32>(f_scale_base) * safe_floop / dims), vec4<f32>(1.0));
        new_scale = select(vec4<f32>(f_scale_base), dims * rep_abs / safe_floop, nonzero);
        rep = select(vec4<f32>(0.0), rep_abs, nonzero);
    }

    let p = new_scale * p_raw / dims;
    let fl = flow_raw * new_scale / dims;

    var total = 0.0;
    var frequency = 1.0;
    var amplitude = 1.0;
    var value = 0.0;
    let octaves = max(1u, min(u.counts.z, 6u));
    let oct_mult = clamp(u.fractal_cfg.x, 0.01, 0.95);
    let oct_scale = clamp(u.fractal_cfg.y, 0.25, 3.0);

    for (var i = 0u; i < octaves; i = i + 1u) {
        let inp = (p + fl * u.time) * frequency;
        value += pnoise(inp, rep) * amplitude;
        total += amplitude;
        amplitude *= oct_mult;
        frequency *= oct_scale;
    }

    var o_n = audio_drive * (value / max(total, 1e-5));
    let gamma = clamp(u.fractal_cfg.w, 0.15, 4.0);
    let mag = pow(max(abs(o_n), 0.0), gamma);
    // noise_type: 0 = signed normal, 1 = abs ridged
    let sgn = select(select(-1.0, 1.0, o_n >= 0.0), 1.0, u.fractal_fx.y > 0.5);
    o_n = u.fractal_bounds.z + u.glow_extra.w * (sgn * mag);
    return clamp(o_n, u.fractal_bounds.x, u.fractal_bounds.y);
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

fn soft_highlight(c: vec3<f32>) -> vec3<f32> {
    let peak = max(c.r, max(c.g, c.b));
    if (peak <= 0.85) {
        return max(c, vec3<f32>(0.0));
    }
    let excess = peak - 0.85;
    let mapped = 0.85 + excess / (1.0 + excess * 0.72);
    return max(c, vec3<f32>(0.0)) * (mapped / peak);
}

// WayVes / GLava glowLightVal: dist + dist / pow(val, power), safely guarded against div-by-zero.
fn glow_light_val(val: f32, power: f32, dist: f32) -> f32 {
    if (val <= 0.0005) {
        return 0.0;
    }
    let p = clamp(power, 0.0, 2.0);
    if (p <= 0.001) {
        return dist * 2.0;
    }
    return dist + dist / pow(max(val, 0.004), p);
}

@compute @workgroup_size(256)
fn cs_clear(@builtin(global_invocation_id) gid: vec3<u32>) {
    let idx = gid.x;
    let d_len = arrayLength(&depth_buf);
    if (idx < d_len) {
        atomicStore(&depth_buf[idx], 0u);
    }
    if (u.flags.x != 0u) {
        let base = idx * 4u;
        let c_len = arrayLength(&color_buf);
        if (base + 3u < c_len) {
            atomicStore(&color_buf[base], 0u);
            atomicStore(&color_buf[base + 1u], 0u);
            atomicStore(&color_buf[base + 2u], 0u);
            atomicStore(&color_buf[base + 3u], 0u);
        }
    }
}

@compute @workgroup_size(16, 16)
fn cs_scatter(@builtin(global_invocation_id) gid: vec3<u32>) {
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
    let f_scale_xyz = max(u.form_scale.xyz, vec3<f32>(0.25));
    let z_layers = max(1u, min(u.extra_u.x, 8u));
    let z_size = max(0.01, u.form_scale.w);
    let audio_drive = u.sphere_center.w + u.displace.w * u.glow_extra.z;
    let base_radius = max(0.0, u.sphere_cfg.x + u.bass * u.audio_misc.w) * f_scale_xyz.x;
    let sphere_ctr = u.sphere_center.xyz * f_scale_xyz;
    let sphere_str = u.rotation_center.w;
    let sphere_scl = u.sphere_scale.xyz;
    let rot_pivot = u.rotation_center.xyz * f_scale_xyz;
    let static_rot = u.rotation_angles.xyz;
    let dyn_rot = vec3<f32>(0.0, u.time * u.sphere_cfg.z * 57.29578, 0.0);
    let total_rot = static_rot + dyn_rot;
    let disp_world = u.displace.xyz * f_scale_xyz;
    let outer_clamp = (u.flags.w & 1u) != 0u;
    let track_colors = u.flags.x != 0u;
    let is_google = u.flags.z == 1u;

    // Keep dot pinpoints crisp across desktop (1080p+) and mobile screens like GLava/WayVes.
    let res_scale = clamp(half_min / 380.0, 0.78, 1.38);
    let p_feather = max(0.0, u.particle_cfg.y);

    for (var zl = 0u; zl < z_layers; zl = zl + 1u) {
        let z_norm = select(
            (f32(zl) / f32(z_layers - 1u)) - 0.5,
            0.0,
            z_layers == 1u,
        );

        var p = vec3<f32>(0.0);
        if (u.counts.y == 0u) {
            // Exact GLava / WayVes flat rectangular sheet centered at (0,0,z).
            p = vec3<f32>((uv * 2.0 - 1.0), z_norm * z_size);
        } else if (u.counts.y == 1u) {
            // Exact WayVes sphereCoords parametric grid scaled to form_scale.
            let u_ang = TWO_PI * uv.x;
            let v_ang = PI * ((uv.y * f32(side) + 1.0) / (f32(side) + 2.0));
            let s_pos = vec3<f32>(
                -2.0 * sin(u_ang) * sin(v_ang),
                -2.0 * cos(v_ang),
                z_size * 2.0 * cos(u_ang) * sin(v_ang),
            );
            let s_dir = normalize(s_pos + vec3<f32>(0.0, 0.0, 1e-4));
            let layer_span = vec3<f32>(1.0, 1.0, z_size) / f32(z_layers);
            p = s_pos - f32(zl) * layer_span * s_dir;
        } else {
            // Bonus golden-ratio staggered polar rings.
            let r = sqrt(uv.y);
            let stagger = fract(f32(gid.y) * 0.618034) / max(f32(side), 1.0);
            let theta = (uv.x + stagger) * TWO_PI;
            p = vec3<f32>(cos(theta) * r, sin(theta) * r, z_norm * z_size);
        }

        // Exact 4D swizzled Perlin noise coordinates & flows (GLava & WayVes 1.frag).
        let old4 = vec4<f32>(p, 0.0);
        let nx = fbm4(old4.xyzw, u.flow.xyzw, audio_drive);
        let ny = fbm4(old4.yzxw, u.flow.yzxw, audio_drive);
        let nz = fbm4(old4.zxyw, u.flow.zxyw, audio_drive);

        if (u.fractal_bounds.w > 0.5) {
            let dir = normalize(p + vec3<f32>(1e-5, 0.0, 0.0));
            p += dir * (disp_world.x * nx);
        } else {
            p += vec3<f32>(disp_world.x * nx, disp_world.y * ny, disp_world.z * nz);
        }

        // Exact GLava / WayVes radial sphere push from inside onto sphere surface.
        if (base_radius > 0.001) {
            let vec_from_c = p - sphere_ctr;
            let dist = length(vec_from_c);
            if (dist > 0.0001 && dist <= base_radius) {
                let n_vec = vec_from_c / dist;
                let diff = base_radius - dist;
                let blur_size = max(0.0005, u.particle_cfg.w / max(u.resolution.y, 1.0));
                let feather_band = max(0.0001, u.sphere_cfg.y * base_radius);
                let factor = clamp(smoothstep(0.0, feather_band, diff) + blur_size, blur_size, 1.0 + blur_size);
                p += (diff * factor * sphere_str) * n_vec * sphere_scl;
            } else if (outer_clamp && dist > base_radius) {
                let n_vec = vec_from_c / dist;
                let overshoot = dist - base_radius;
                // Soft asymptotic cap keeps heavy bass waves hugging the sphere rim (~10% max)
                // with natural breathing instead of blasting across the viewport.
                let soft_over = (overshoot * 0.085) / (1.0 + overshoot * 0.85);
                p = sphere_ctr + n_vec * (base_radius + soft_over);
            }
        }

        // BaseForm 3D rotation around rotationCenter.
        if (any(abs(total_rot) > vec3<f32>(0.01))) {
            p = rotate_xyz(p - rot_pivot, total_rot) + rot_pivot;
        }

        // Divide by baseForm.scale (default [2,2,2] matching GLava / 2).
        let final_xy = p.xy / f_scale_xyz.xy;
        let projected = center + final_xy * half_min;

        let n_sum = nx + ny + nz;
        let raw_size = u.particle_cfg.x + u.fractal_fx.x * n_sum;
        if (raw_size <= 0.001) {
            continue;
        }
        let px_radius = max(0.5, raw_size * 0.50 * res_scale);
        let r_ceil = i32(ceil(px_radius));
        let base_x = i32(floor(projected.x));
        let base_y = i32(floor(projected.y));
        let op_mult = max(0.0, u.rotation_angles.w + u.sphere_scale.w * n_sum);

        if (op_mult <= 0.001) {
            continue;
        }

        var p_col = u.color.rgb;
        if (track_colors) {
            let phase = fract(atan2(final_xy.y, final_xy.x) / TWO_PI + 0.5 + n_sum * 0.12 + u.time * 0.08);
            if (is_google) {
                p_col = google_rainbow(phase);
            } else {
                let hue_shift = 0.5 + 0.5 * sin(phase * TWO_PI);
                p_col = mix(u.color.rgb, u.glow_color.rgb * 1.45 + u.color.rgb * 0.25, hue_shift * 0.68);
            }
        }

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
                    let norm_d = dist / px_radius;
                    let falloff = select(
                        1.0,
                        1.0 - smoothstep(max(0.0, 1.0 - p_feather), 1.0, norm_d),
                        p_feather > 0.001,
                    );
                    let weight = falloff * op_mult;
                    if (weight <= 0.001) {
                        continue;
                    }
                    let d_u = u32(max(1.0, weight * DEPTH_SCALE));
                    let p_idx = u32(py) * w + u32(px);
                    atomicAdd(&depth_buf[p_idx], d_u);
                    if (track_colors) {
                        let c_base = p_idx * 4u;
                        let c_w = weight * COLOR_SCALE;
                        atomicAdd(&color_buf[c_base], u32(clamp(p_col.r * c_w, 0.0, 65535.0)));
                        atomicAdd(&color_buf[c_base + 1u], u32(clamp(p_col.g * c_w, 0.0, 65535.0)));
                        atomicAdd(&color_buf[c_base + 2u], u32(clamp(p_col.b * c_w, 0.0, 65535.0)));
                        atomicAdd(&color_buf[c_base + 3u], u32(clamp(u.color.w * c_w, 0.0, 65535.0)));
                    }
                }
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

// Pass 2: Exact GLava / WayVes atomic depth resolve -> intermediate RGBA texture.
@fragment
fn fs_resolve(in: VsOut) -> @location(0) vec4<f32> {
    let w = i32(u.resolution.x);
    let h = i32(u.resolution.y);
    let px = clamp(i32(floor(in.pos.x)), 0, w - 1);
    let py = clamp(i32(floor(in.pos.y)), 0, h - 1);
    let p_idx = u32(py) * u32(w) + u32(px);

    let depth_u = atomicExchange(&depth_buf[p_idx], 0u);
    if (depth_u == 0u) {
        return vec4<f32>(0.0);
    }

    let p_size = max(1.0, u.particle_cfg.x);
    let actual_depth = (f32(depth_u) / DEPTH_SCALE) / max(1.0, p_size * 0.78);
    let is_google = u.flags.z == 1u;
    let track_colors = u.flags.x != 0u;

    var base_rgb = u.color.rgb;
    var base_alpha = clamp(u.color.w, 0.01, 0.99);

    if (track_colors) {
        let c_base = p_idx * 4u;
        let cr = f32(atomicExchange(&color_buf[c_base], 0u)) / COLOR_SCALE;
        let cg = f32(atomicExchange(&color_buf[c_base + 1u], 0u)) / COLOR_SCALE;
        let cb = f32(atomicExchange(&color_buf[c_base + 2u], 0u)) / COLOR_SCALE;
        let ca = f32(atomicExchange(&color_buf[c_base + 3u], 0u)) / COLOR_SCALE;
        let denom = max(f32(depth_u) / DEPTH_SCALE, 1e-4);
        base_rgb = vec3<f32>(cr, cg, cb) / denom;
        base_alpha = clamp(ca / denom, 0.01, 0.99);
    } else if (is_google) {
        let centered = in.uv - vec2<f32>(0.5, 0.5);
        let angle_norm = (atan2(centered.y, centered.x) / TWO_PI) + 0.5;
        base_rgb = google_rainbow(angle_norm + length(centered) * 0.35 + u.time * 0.14 + u.audio_misc.z * 0.08);
    }

    let add_s = clamp(u.particle_cfg.z, 0.0, 2.0);
    let subtract_mode = (u.flags.w & 2u) != 0u;
    let alpha_curve = 1.0 - pow(1.0 - base_alpha, actual_depth);
    let raw_pow = pow(max(actual_depth, 0.0001), add_s);
    // GLava subtracts add_s (allowing delicate single pinpoints to stay faint); WayVes uses raw pow.
    let overlap = select(raw_pow, max(0.006, raw_pow - add_s), subtract_mode);
    let energy = clamp(overlap * alpha_curve * 1.12, 0.0, 4.0);

    return vec4<f32>(base_rgb * energy, clamp(alpha_curve, 0.0, 1.0));
}

// Pass 3: Exact multi-pass GLava / WayVes radial glow (+ Fluid Edge on final pass).
@fragment
fn fs_glow(in: VsOut) -> @location(0) vec4<f32> {
    let min_dim = max(min(u.resolution.x, u.resolution.y), 1.0);
    let half_min = min_dim * 0.5;
    let is_final = u.extra_u.z != 0u;
    let is_google = u.flags.z == 1u;
    let style = u.flags.y;
    let wayves_glow_mode = (u.flags.w & 8u) != 0u;
    let glow_on_top = (u.flags.w & 4u) != 0u;

    let uv = in.uv;
    let prev_color = textureSampleLevel(prev_tex, prev_samp, uv, 0.0);

    let radius_uv = vec2<f32>(
        max(0.0, u.glow_cfg.x) * min_dim / max(u.resolution.x, 1.0),
        max(0.0, u.glow_adv.x) * min_dim / max(u.resolution.y, 1.0),
    );
    let dirs = max(4.0, min(u.glow_cfg.y, 32.0));
    let qual = max(1.0, min(u.glow_cfg.z, 10.0));
    let offset_rad = u.glow_adv.y * DEG_TO_RAD;
    let max_rad = clamp(u.glow_adv.z, 1.0, 360.0) * DEG_TO_RAD;
    let step_d = TWO_PI / dirs;
    let step_q = 1.0 / qual;

    var sum_col = vec4<f32>(0.0);
    var sample_count = 0.0;
    var d = offset_rad;
    let end_d = offset_rad + max_rad - 0.0001;
    for (var di = 0u; di < 32u; di = di + 1u) {
        if (d > end_d) {
            break;
        }
        let dir_v = vec2<f32>(cos(d), sin(d));
        for (var qi = 1u; qi <= 10u; qi = qi + 1u) {
            let t = f32(qi) * step_q;
            if (t > 1.001) {
                break;
            }
            let c_uv = uv + radius_uv * t * dir_v;
            if (c_uv.x > 0.0 && c_uv.x < 1.0 && c_uv.y > 0.0 && c_uv.y < 1.0) {
                sum_col += textureSampleLevel(prev_tex, prev_samp, c_uv, 0.0);
            }
            sample_count += 1.0;
        }
        d += step_d;
    }

    let avg = sum_col / max(sample_count, 1.0);
    let centered = uv - vec2<f32>(0.5, 0.5);
    let angle_norm = (atan2(centered.y, centered.x) / TWO_PI) + 0.5;
    let g_col_base = select(
        u.glow_color.rgb,
        google_rainbow(angle_norm + length(centered) * 0.35 + u.time * 0.14 + u.audio_misc.z * 0.08 + 0.16),
        is_google,
    );

    let mix_alpha = clamp(u.glow_extra.y, 0.0, 1.0);
    let color_inf = clamp(u.glow_adv.w, 0.0, 1.0);
    let glow_int = max(0.0, u.glow_color.w);
    let light_str = u.glow_cfg.w;
    let b_off = u.glow_extra.x;
    let blend_mode = f32(u.counts.w);

    var out_col = vec4<f32>(0.0);
    if (wayves_glow_mode) {
        // WayVes shaders/utils/post-processing/glow/fragment/1.frag
        // blend_mode: 0 = Additive (above + below), 1 = Overlay (above + (1 - above.a) * below)
        let final_g = mix(avg, vec4<f32>(g_col_base, 1.0), color_inf);
        let g_rgba = vec4<f32>(final_g.rgb * final_g.a, final_g.a) * glow_int * length(avg) * 1.25;
        let above = select(prev_color, g_rgba, glow_on_top);
        let below = select(g_rgba, prev_color, glow_on_top);
        out_col = above + (1.0 - blend_mode * clamp(above.a, 0.0, 1.0)) * below;
        let l = length(out_col.rgb);
        if (l > 0.0005 && (b_off > 0.001 || light_str > 0.001)) {
            out_col = vec4<f32>(out_col.rgb * glow_light_val(l, b_off, light_str), out_col.a);
        }
        out_col.a = mix(prev_color.a, clamp(out_col.a, 0.0, 1.0), mix_alpha * 0.5);
    } else {
        // GLava ncs/3.frag: glowColor * glowIntensity * avg.w, unified with WayVes blend_mode & glow_on_top.
        // blend_mode: 0 = Additive, 1 = Overlay (alpha-over).
        let tinted_g = mix(avg.rgb, g_col_base, color_inf);
        let g_rgb = tinted_g * glow_int * avg.a * 1.15;
        let g_a = clamp(avg.a * glow_int, 0.0, 1.0);
        let g_rgba = vec4<f32>(g_rgb, g_a);
        let above = select(prev_color, g_rgba, glow_on_top);
        let below = select(g_rgba, prev_color, glow_on_top);
        var rgb = (above + (1.0 - blend_mode * clamp(above.a, 0.0, 1.0)) * below).rgb;
        let l = length(rgb);
        if (l > 0.0005 && (b_off > 0.001 || light_str > 0.001)) {
            let power = clamp(b_off, 0.0, 1.5);
            let dist = clamp(light_str, 0.0, 2.0);
            rgb *= glow_light_val(l, power, dist) * 0.88;
        }
        let a = mix(avg.a, prev_color.a, 0.5);
        out_col = vec4<f32>(rgb, clamp(mix(prev_color.a, a, mix_alpha), 0.0, 1.0));
    }

    if (!is_final) {
        return vec4<f32>(soft_highlight(out_col.rgb), clamp(out_col.a, 0.0, 1.0));
    }

    var final_rgb = soft_highlight(out_col.rgb);

    // Sleek, aspect-uniform rounded Fluid Edge ambient border glow (styles 1, 2, 4).
    if (style == 1u || style == 2u || style == 4u) {
        let corner_r = half_min * 0.16;
        let edge_dist = rounded_edge_dist(in.pos.xy, u.resolution, half_min, corner_r);
        let p_norm = (in.pos.xy - u.resolution * 0.5) / half_min;
        let bass = u.bass;
        let energy = u.audio_misc.z;
        let edge_dynamic = (u.flags.w & 16u) != 0u;

        // Asymmetric rotating n-band perimeter wave (no abs() mirror symmetry).
        var wave = 0.45;
        var local_spec = energy * 0.5;
        if (edge_dynamic) {
            let rot = u.time * (0.055 + u.flow.w * 0.18);
            let perim = fract((atan2(p_norm.y, p_norm.x) / TWO_PI) + 0.5 + rot);
            // Circularly-wrapped 12-band FFT sampling across distinct regions of the perimeter.
            var band_sum = 0.0;
            var band_w = 0.0;
            for (var bi = 0u; bi < 12u; bi = bi + 1u) {
                let center_p = (f32(bi) + 0.5) / 12.0;
                var d = abs(perim - center_p);
                d = min(d, 1.0 - d);
                let w = exp(-(d * d) * 46.0);
                // Non-monotonic band mapping keeps opposite sides asymmetric.
                let bin_idx = (f32((bi * 5u + 2u) % 12u) + 0.5) / 12.0;
                band_sum += sample_spectrum(bin_idx) * w;
                band_w += w;
            }
            local_spec = band_sum / max(band_w, 0.0001);
            wave = 0.5 + 0.5 * (
                sin(perim * TWO_PI * 2.0 + u.time * (0.85 + u.flow.w * 1.9)) * 0.36 +
                sin(perim * TWO_PI * 3.0 - u.time * (0.62 + u.flow.w * 1.4) + 1.3) * 0.34 +
                sin(perim * TWO_PI * 5.0 + u.time * 0.95 + 2.7) * 0.30
            );
        }

        let thickness = 0.052 + 0.105 * wave * (0.25 + energy * 0.85) + bass * 0.060 + local_spec * 0.115;
        let falloff = pow(clamp(1.0 - edge_dist / max(thickness, 0.001), 0.0, 1.0), 3.05);
        let rim_core = pow(clamp(1.0 - edge_dist / 0.016, 0.0, 1.0), 2.5) * (0.14 + bass * 0.38 + local_spec * 0.25);
        let edge_strength = (falloff * (0.28 + energy * 0.80 + local_spec * 0.45) + rim_core) * max(0.08, glow_int * 0.72) * max(0.25, mix_alpha);
        let edge_col = select(
            mix(g_col_base, u.color.rgb, clamp(wave * 0.55 + local_spec * 0.35, 0.0, 1.0)),
            google_rainbow(angle_norm + u.time * 0.16 + wave * 0.12),
            is_google,
        );
        final_rgb += edge_col * edge_strength;
    }

    let mapped_rgb = soft_highlight(final_rgb);
    let transparent_bg = (u.flags.w & 32u) != 0u;
    if (transparent_bg) {
        let out_a = clamp(max(mapped_rgb.r, max(mapped_rgb.g, mapped_rgb.b)) * 1.15, 0.0, 1.0);
        let premul = min(mapped_rgb, vec3<f32>(out_a));
        return vec4<f32>(premul, out_a);
    }

    var bg = vec3<f32>(0.0028, 0.0042, 0.010);
    if (is_google) {
        let wash = google_rainbow(uv.x * 0.45 + uv.y * 0.25 + u.time * 0.06);
        bg += wash * (0.006 + u.audio_misc.z * 0.008);
    }
    return vec4<f32>(bg + mapped_rgb, 1.0);
}
