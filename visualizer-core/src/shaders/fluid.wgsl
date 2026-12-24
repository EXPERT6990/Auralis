// Music-reactive Eulerian Navier-Stokes Fluid Simulation (WGSL)
// Pure ping-pong fragment passes — zero compute shaders, zero atomics, zero storage buffers.
// Runs smoothly on Android (Vulkan & GLES) and Desktop, with zero touch required.

struct FluidUniforms {
    resolution: vec2<f32>,
    time: f32,
    dt: f32,
    audio_main: vec4<f32>,      // x: bass, y: mid, z: treble, w: energy
    color: vec4<f32>,           // rgb: primary dye (linear), w: opacity / dye intensity
    glow_color: vec4<f32>,      // rgb: secondary dye / glow (linear), w: glow_intensity
    sim_cfg: vec4<f32>,         // x: vel_dissipation, y: dye_dissipation, z: curl_strength, w: splat_radius
    params_cfg: vec4<f32>,      // x: swirl_speed, y: force_scale, z: glow_size_ratio, w: mix_alpha
    tex_inv: vec4<f32>,         // xy: 1/sim_size, zw: 1/dye_size
    flags: vec4<u32>,           // x: visualizer_style (7=fluid, 8=fluid+edge), y: color_theme (0/1), z: color_tracking (0/1), w: packed_flags (1=edge_dynamic, 2=transparent_bg)
    spectrum: array<vec4<f32>, 16>,
};

@group(0) @binding(0) var<uniform> u: FluidUniforms;
@group(1) @binding(0) var tex_a: texture_2d<f32>;
@group(1) @binding(1) var tex_b: texture_2d<f32>;
@group(1) @binding(2) var samp: sampler;

const PI: f32 = 3.14159265359;
const TWO_PI: f32 = 6.28318530718;

fn sample_spec(norm_pos: f32) -> f32 {
    let idx_f = clamp(norm_pos, 0.0, 1.0) * 63.0;
    let i0 = u32(floor(idx_f));
    let i1 = min(i0 + 1u, 63u);
    let v0 = u.spectrum[i0 / 4u][i0 % 4u];
    let v1 = u.spectrum[i1 / 4u][i1 % 4u];
    return mix(v0, v1, fract(idx_f));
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

fn fluid_palette(phase: f32) -> vec3<f32> {
    if (u.flags.y == 1u) {
        return google_rainbow(phase);
    }
    if (u.flags.z == 1u) {
        // Iridescent harmonic cycling between primary, secondary, and cyan/violet accents.
        let cyan = vec3<f32>(0.025, 0.72, 1.0);
        let p = fract(phase) * 3.0;
        let s = smoothstep(0.0, 1.0, fract(p));
        if (p < 1.0) {
            return mix(u.color.rgb, u.glow_color.rgb, s);
        } else if (p < 2.0) {
            return mix(u.glow_color.rgb, cyan, s);
        }
        return mix(cyan, u.color.rgb, s);
    }
    let w = 0.5 + 0.5 * sin(phase * TWO_PI);
    return mix(u.color.rgb, u.glow_color.rgb, w);
}

fn soft_highlight(c: vec3<f32>) -> vec3<f32> {
    let peak = max(c.r, max(c.g, c.b));
    if (peak <= 0.85) {
        return max(c, vec3<f32>(0.0));
    }
    let excess = peak - 0.85;
    let mapped = 0.85 + excess / (1.0 + excess * 0.78);
    return max(c, vec3<f32>(0.0)) * (mapped / peak);
}

fn aspect_vec() -> vec2<f32> {
    let res = max(u.resolution, vec2<f32>(1.0));
    return select(vec2<f32>(res.x / res.y, 1.0), vec2<f32>(1.0, res.y / res.x), res.x < res.y);
}

fn rounded_edge_dist(pos: vec2<f32>, res: vec2<f32>, half_min: f32, corner_r: f32) -> f32 {
    let centered_px = abs(pos - res * 0.5);
    let cr = clamp(corner_r, 0.0, half_min * 0.95);
    let inner_half = max(vec2<f32>(0.0), res * 0.5 - vec2<f32>(cr));
    let q = centered_px - inner_half;
    let sdf = length(max(q, vec2<f32>(0.0))) + min(max(q.x, q.y), 0.0) - cr;
    return max(0.0, -sdf / half_min);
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

// Injects velocity jets from 4 orbiting FFT-driven emitters + ambient swirl so fluid breathes even calmly.
@fragment
fn fs_splat_vel(in: VsOut) -> @location(0) vec4<f32> {
    var vel = textureSampleLevel(tex_a, samp, in.uv, 0.0).xy;
    let asp = aspect_vec();
    let t = u.time * (0.45 + u.params_cfg.x);
    let bass = u.audio_main.x;
    let mid = u.audio_main.y;
    let treble = u.audio_main.z;
    let energy = u.audio_main.w;
    let force_k = u.params_cfg.y;
    let radius = max(0.0025, u.sim_cfg.w);

    for (var i = 0u; i < 4u; i = i + 1u) {
        let fi = f32(i);
        let dir_sign = select(-1.0, 1.0, (i % 2u) == 0u);
        let ang = t * (0.72 + fi * 0.19) * dir_sign + fi * (TWO_PI * 0.25);
        let orbit_r = 0.22 + 0.11 * sin(t * 0.55 + fi * 1.7) + bass * 0.09;
        let emitter = vec2<f32>(0.5 + cos(ang) * orbit_r / asp.x, 0.5 + sin(ang) * orbit_r / asp.y);

        let d = (in.uv - emitter) * asp;
        let splat = exp(-dot(d, d) / radius);
        let spec_band = sample_spec(fi * 0.22 + 0.06);
        let drive = 0.35 + energy * 1.15 + spec_band * 1.65 + bass * 0.90;

        // Tangential swirl jet blended with radial burst on strong beats.
        let tangent = vec2<f32>(-sin(ang) * dir_sign, cos(ang) * dir_sign);
        let radial = normalize(vec2<f32>(cos(ang), sin(ang)));
        let jet = normalize(tangent + radial * (0.35 + bass * 0.95));
        vel += jet * splat * drive * force_k * u.dt * 2.2;
    }

    // Center breathing vortex driven by mid/treble so silk ribbons wrap gracefully.
    let c = (in.uv - vec2<f32>(0.5)) * asp;
    let cr2 = dot(c, c);
    let center_splat = exp(-cr2 / (radius * 7.5));
    let swirl_dir = vec2<f32>(-c.y, c.x);
    let push = (mid * 0.65 + treble * 0.45 + 0.12) * force_k;
    vel += swirl_dir * center_splat * push * u.dt * 1.8;

    // Clamp peak velocity to keep semi-Lagrangian advection silky and NaN-free.
    let max_v = 3.2;
    let v_len = length(vel);
    if (v_len > max_v) {
        vel *= max_v / v_len;
    }
    return vec4<f32>(vel, 0.0, 1.0);
}

// Injects luminous HDR ink plumes synchronized to the same 4 FFT emitters.
@fragment
fn fs_splat_dye(in: VsOut) -> @location(0) vec4<f32> {
    var dye = textureSampleLevel(tex_a, samp, in.uv, 0.0).rgb;
    let asp = aspect_vec();
    let t = u.time * (0.45 + u.params_cfg.x);
    let bass = u.audio_main.x;
    let energy = u.audio_main.w;
    let radius = max(0.0022, u.sim_cfg.w * 0.85);
    let intensity = max(0.18, u.color.w * 2.6 + 0.25);

    for (var i = 0u; i < 4u; i = i + 1u) {
        let fi = f32(i);
        let dir_sign = select(-1.0, 1.0, (i % 2u) == 0u);
        let ang = t * (0.72 + fi * 0.19) * dir_sign + fi * (TWO_PI * 0.25);
        let orbit_r = 0.22 + 0.11 * sin(t * 0.55 + fi * 1.7) + bass * 0.09;
        let emitter = vec2<f32>(0.5 + cos(ang) * orbit_r / asp.x, 0.5 + sin(ang) * orbit_r / asp.y);

        let d = (in.uv - emitter) * asp;
        let splat = exp(-dot(d, d) / radius);
        let spec_band = sample_spec(fi * 0.22 + 0.06);
        let drive = 0.16 + energy * 0.72 + spec_band * 1.10 + bass * 0.45;
        let col = fluid_palette(fi * 0.25 + u.time * 0.09 + spec_band * 0.18);
        dye += col * splat * drive * intensity * u.dt * 2.4;
    }

    return vec4<f32>(min(dye, vec3<f32>(4.5)), 1.0);
}

// Scalar vorticity curl = dv_y/dx - dv_x/dy.
@fragment
fn fs_curl(in: VsOut) -> @location(0) vec4<f32> {
    let tx = u.tex_inv.xy;
    let v_l = textureSampleLevel(tex_a, samp, in.uv - vec2<f32>(tx.x, 0.0), 0.0).y;
    let v_r = textureSampleLevel(tex_a, samp, in.uv + vec2<f32>(tx.x, 0.0), 0.0).y;
    let v_t = textureSampleLevel(tex_a, samp, in.uv + vec2<f32>(0.0, tx.y), 0.0).x;
    let v_b = textureSampleLevel(tex_a, samp, in.uv - vec2<f32>(0.0, tx.y), 0.0).x;
    let curl = 0.5 * (v_r - v_l - v_t + v_b);
    return vec4<f32>(curl, 0.0, 0.0, 1.0);
}

// Vorticity confinement restores crisp swirling filaments lost to numerical diffusion.
@fragment
fn fs_vorticity(in: VsOut) -> @location(0) vec4<f32> {
    let tx = u.tex_inv.xy;
    let c_l = abs(textureSampleLevel(tex_b, samp, in.uv - vec2<f32>(tx.x, 0.0), 0.0).x);
    let c_r = abs(textureSampleLevel(tex_b, samp, in.uv + vec2<f32>(tx.x, 0.0), 0.0).x);
    let c_t = abs(textureSampleLevel(tex_b, samp, in.uv + vec2<f32>(0.0, tx.y), 0.0).x);
    let c_b = abs(textureSampleLevel(tex_b, samp, in.uv - vec2<f32>(0.0, tx.y), 0.0).x);
    let c_c = textureSampleLevel(tex_b, samp, in.uv, 0.0).x;

    var force = vec2<f32>(c_t - c_b, c_l - c_r);
    let len = length(force) + 1e-4;
    force = (force / len) * (u.sim_cfg.z * c_c);
    var vel = textureSampleLevel(tex_a, samp, in.uv, 0.0).xy;
    vel += force * u.dt;
    let v_len = length(vel);
    if (v_len > 3.2) {
        vel *= 3.2 / v_len;
    }
    return vec4<f32>(vel, 0.0, 1.0);
}

// Velocity divergence field for incompressible projection.
@fragment
fn fs_divergence(in: VsOut) -> @location(0) vec4<f32> {
    let tx = u.tex_inv.xy;
    let v_c = textureSampleLevel(tex_a, samp, in.uv, 0.0).xy;
    let l_uv = in.uv - vec2<f32>(tx.x, 0.0);
    let r_uv = in.uv + vec2<f32>(tx.x, 0.0);
    let t_uv = in.uv + vec2<f32>(0.0, tx.y);
    let b_uv = in.uv - vec2<f32>(0.0, tx.y);

    var vl = textureSampleLevel(tex_a, samp, l_uv, 0.0).x;
    var vr = textureSampleLevel(tex_a, samp, r_uv, 0.0).x;
    var vt = textureSampleLevel(tex_a, samp, t_uv, 0.0).y;
    var vb = textureSampleLevel(tex_a, samp, b_uv, 0.0).y;
    if (l_uv.x < 0.0) { vl = -v_c.x; }
    if (r_uv.x > 1.0) { vr = -v_c.x; }
    if (b_uv.y < 0.0) { vb = -v_c.y; }
    if (t_uv.y > 1.0) { vt = -v_c.y; }

    let div = 0.5 * (vr - vl + vt - vb);
    return vec4<f32>(div, 0.0, 0.0, 1.0);
}

// Single Jacobi pressure relaxation pass (tex_a = pressure, tex_b = divergence).
@fragment
fn fs_pressure(in: VsOut) -> @location(0) vec4<f32> {
    let tx = u.tex_inv.xy;
    let p_l = textureSampleLevel(tex_a, samp, in.uv - vec2<f32>(tx.x, 0.0), 0.0).x;
    let p_r = textureSampleLevel(tex_a, samp, in.uv + vec2<f32>(tx.x, 0.0), 0.0).x;
    let p_t = textureSampleLevel(tex_a, samp, in.uv + vec2<f32>(0.0, tx.y), 0.0).x;
    let p_b = textureSampleLevel(tex_a, samp, in.uv - vec2<f32>(0.0, tx.y), 0.0).x;
    let div = textureSampleLevel(tex_b, samp, in.uv, 0.0).x;
    let pressure = (p_l + p_r + p_t + p_b - div) * 0.25;
    return vec4<f32>(pressure, 0.0, 0.0, 1.0);
}

// Subtract pressure gradient to yield divergence-free velocity (tex_a = vel, tex_b = pressure).
@fragment
fn fs_grad_sub(in: VsOut) -> @location(0) vec4<f32> {
    let tx = u.tex_inv.xy;
    let p_l = textureSampleLevel(tex_b, samp, in.uv - vec2<f32>(tx.x, 0.0), 0.0).x;
    let p_r = textureSampleLevel(tex_b, samp, in.uv + vec2<f32>(tx.x, 0.0), 0.0).x;
    let p_t = textureSampleLevel(tex_b, samp, in.uv + vec2<f32>(0.0, tx.y), 0.0).x;
    let p_b = textureSampleLevel(tex_b, samp, in.uv - vec2<f32>(0.0, tx.y), 0.0).x;
    var vel = textureSampleLevel(tex_a, samp, in.uv, 0.0).xy;
    vel -= 0.5 * vec2<f32>(p_r - p_l, p_t - p_b);
    return vec4<f32>(vel, 0.0, 1.0);
}

// Semi-Lagrangian velocity self-advection (tex_a = vel).
@fragment
fn fs_advect_vel(in: VsOut) -> @location(0) vec4<f32> {
    let vel = textureSampleLevel(tex_a, samp, in.uv, 0.0).xy;
    let back_uv = clamp(in.uv - vel * u.dt * 0.16, vec2<f32>(0.002), vec2<f32>(0.998));
    let next_v = textureSampleLevel(tex_a, samp, back_uv, 0.0).xy * u.sim_cfg.x;
    // Softly damp edges so ink curls back smoothly inside the viewport.
    let edge_d = min(min(in.uv.x, 1.0 - in.uv.x), min(in.uv.y, 1.0 - in.uv.y));
    let wall = smoothstep(0.0, 0.04, edge_d);
    return vec4<f32>(next_v * (0.25 + 0.75 * wall), 0.0, 1.0);
}

// Semi-Lagrangian dye advection (tex_a = dye, tex_b = vel).
@fragment
fn fs_advect_dye(in: VsOut) -> @location(0) vec4<f32> {
    let vel = textureSampleLevel(tex_b, samp, in.uv, 0.0).xy;
    let back_uv = clamp(in.uv - vel * u.dt * 0.16, vec2<f32>(0.001), vec2<f32>(0.999));
    let next_d = textureSampleLevel(tex_a, samp, back_uv, 0.0).rgb * u.sim_cfg.y;
    return vec4<f32>(max(next_d, vec3<f32>(0.0)), 1.0);
}

// Final luminous composite with soft 5-tap bloom, optional Fluid Edge (style == 8), & transparent alpha.
@fragment
fn fs_composite(in: VsOut) -> @location(0) vec4<f32> {
    let res = max(u.resolution, vec2<f32>(1.0));
    let half_min = max(min(res.x, res.y) * 0.5, 1.0);
    let dye = textureSampleLevel(tex_a, samp, in.uv, 0.0).rgb;
    let vel = textureSampleLevel(tex_b, samp, in.uv, 0.0).xy;

    // Cheap wide cross-tap bloom gives silk filaments a glowing neon aura on both desktop and mobile.
    let b_rad = clamp(u.params_cfg.z * 0.45, 0.005, 0.032);
    let bx = vec2<f32>(b_rad * res.y / res.x, 0.0);
    let by = vec2<f32>(0.0, b_rad);
    let bloom = (
        textureSampleLevel(tex_a, samp, in.uv + bx, 0.0).rgb +
        textureSampleLevel(tex_a, samp, in.uv - bx, 0.0).rgb +
        textureSampleLevel(tex_a, samp, in.uv + by, 0.0).rgb +
        textureSampleLevel(tex_a, samp, in.uv - by, 0.0).rgb
    ) * 0.25;

    let glow_int = max(0.05, u.glow_color.w);
    let speed = length(vel);
    let sheen = vec3<f32>(0.90, 0.96, 1.0) * smoothstep(0.45, 2.2, speed) * length(dye) * 0.18;
    var rgb = dye * 0.92 + bloom * (0.48 * glow_int) + sheen;

    // Optional rounded rotating 12-band Fluid Edge pairing (style == 8).
    if (u.flags.x == 8u) {
        let corner_r = half_min * 0.16;
        let edge_dist = rounded_edge_dist(in.pos.xy, res, half_min, corner_r);
        let p_norm = (in.pos.xy - res * 0.5) / half_min;
        let ang_norm = (atan2(p_norm.y, p_norm.x) / TWO_PI) + 0.5;
        let bass = u.audio_main.x;
        let energy = u.audio_main.w;
        let edge_dynamic = (u.flags.w & 1u) != 0u;

        var wave = 0.45;
        var local_spec = energy * 0.5;
        if (edge_dynamic) {
            let rot = u.time * 0.075;
            let ep = fract(ang_norm + rot);
            var bs = 0.0;
            var bw = 0.0;
            for (var bi = 0u; bi < 12u; bi = bi + 1u) {
                let cp = (f32(bi) + 0.5) / 12.0;
                var d = abs(ep - cp);
                d = min(d, 1.0 - d);
                let w = exp(-(d * d) * 46.0);
                let bin = (f32((bi * 5u + 2u) % 12u) + 0.5) / 12.0;
                bs += sample_spec(bin) * w;
                bw += w;
            }
            local_spec = bs / max(bw, 0.0001);
            wave = 0.5 + 0.5 * (
                sin(ep * TWO_PI * 2.0 + u.time * 1.1) * 0.36 +
                sin(ep * TWO_PI * 3.0 - u.time * 0.8 + 1.3) * 0.34 +
                sin(ep * TWO_PI * 5.0 + u.time * 0.95 + 2.7) * 0.30
            );
        }
        let thickness = 0.048 + 0.095 * wave * (0.25 + energy * 0.85) + bass * 0.055 + local_spec * 0.105;
        let falloff = pow(clamp(1.0 - edge_dist / max(thickness, 0.001), 0.0, 1.0), 3.1);
        let edge_col = fluid_palette(ang_norm + u.time * 0.14 + wave * 0.10);
        rgb += edge_col * falloff * (0.24 + energy * 0.72 + edge_spec_fallback(local_spec)) * max(0.15, glow_int * 0.65) * max(0.25, u.params_cfg.w);
    }

    let mapped = soft_highlight(rgb);
    let transparent_bg = (u.flags.w & 2u) != 0u;
    if (transparent_bg) {
        let out_a = clamp(max(mapped.r, max(mapped.g, mapped.b)) * 1.15, 0.0, 1.0);
        let premul = min(mapped, vec3<f32>(out_a));
        return vec4<f32>(premul, out_a);
    }

    var bg = vec3<f32>(0.0025, 0.0036, 0.0085);
    if (u.flags.y == 1u) {
        bg += google_rainbow(in.uv.x * 0.4 + in.uv.y * 0.25 + u.time * 0.06) * (0.005 + u.audio_main.w * 0.007);
    }
    return vec4<f32>(bg + mapped, 1.0);
}

fn edge_spec_fallback(s: f32) -> f32 {
    return s * 0.42;
}
