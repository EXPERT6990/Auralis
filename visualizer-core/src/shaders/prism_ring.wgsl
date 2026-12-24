// Dedicated single-pass WGSL shader for the iridescent holographic orbital ring ("Prism Ring").
// Inspired by iridescent soap-film / avatar-halo orbital aesthetics (zero logo/avatar).
// Zero compute shaders, zero atomics, zero storage buffers — runs smoothly on Android and Desktop.

struct PrismUniforms {
    resolution: vec2<f32>,
    time: f32,
    bass: f32,
    audio_misc: vec4<f32>,      // x: mid, y: treble, z: energy, w: radius_audio_multiplier
    color: vec4<f32>,           // rgb: custom core tint (linear), w: opacity (arc strength)
    glow_color: vec4<f32>,      // rgb: custom glow tint (linear), w: glow_intensity
    particle_cfg: vec4<f32>,    // x: sparkle size, y: particle_density, z: glow_size_ratio, w: anti_alias
    sphere_cfg: vec4<f32>,      // x: radius_ratio, y: sphere_feather, z: rotation_speed, w: audio_wave_strength
    counts: vec4<u32>,          // x: visualizer_style (5=prism, 6=prism+edge), y: color_theme (0/1), z: custom_tint (0=hologram, 1=custom), w: flags (1=edge_dynamic)
    spectrum: array<vec4<f32>, 16>,
};

@group(0) @binding(0) var<uniform> u: PrismUniforms;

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

fn hash21(p: vec2<f32>) -> f32 {
    var q = fract(p * vec2<f32>(123.34, 456.21));
    q += dot(q, q + 45.32);
    return fract(q.x * q.y);
}

fn soft_highlight(c: vec3<f32>) -> vec3<f32> {
    let peak = max(c.r, max(c.g, c.b));
    if (peak <= 0.78) {
        return max(c, vec3<f32>(0.0));
    }
    let excess = peak - 0.78;
    let mapped = 0.78 + excess / (1.0 + excess * 0.75);
    return max(c, vec3<f32>(0.0)) * (mapped / peak);
}

// Thin-film iridescent palette (linear space): cyan -> cobalt -> violet/magenta -> aqua emerald.
fn prism_iridescent(phase: f32) -> vec3<f32> {
    let cyan = vec3<f32>(0.025, 0.76, 1.0);
    let royal = vec3<f32>(0.075, 0.22, 1.0);
    let magenta = vec3<f32>(0.78, 0.075, 0.96);
    let rose = vec3<f32>(0.98, 0.14, 0.56);
    let aqua = vec3<f32>(0.028, 0.84, 0.54);

    let p = fract(phase) * 5.0;
    let s = smoothstep(0.0, 1.0, fract(p));
    if (p < 1.0) {
        return mix(cyan, royal, s);
    } else if (p < 2.0) {
        return mix(royal, magenta, s);
    } else if (p < 3.0) {
        return mix(magenta, rose, s);
    } else if (p < 4.0) {
        return mix(rose, aqua, s);
    }
    return mix(aqua, cyan, s);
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

fn ring_color(phase: f32) -> vec3<f32> {
    if (u.counts.y == 1u) {
        return google_rainbow(phase);
    }
    if (u.counts.z == 1u) {
        let wave = 0.5 + 0.5 * sin(phase * TWO_PI);
        return mix(u.color.rgb, u.glow_color.rgb, wave);
    }
    return prism_iridescent(phase);
}

// Evaluates a crisp glowing sweeping great-circle plasma arc projected onto the sphere face.
fn orbital_arc(p: vec2<f32>, radius: f32, tilt: f32, roll: f32, squeeze: f32, thickness: f32) -> f32 {
    let ct = cos(tilt);
    let st = sin(tilt);
    let rp = vec2<f32>(p.x * ct - p.y * st, p.x * st + p.y * ct);
    // Project an inclined circle on the sphere front face.
    let e = vec2<f32>(rp.x, rp.y / max(squeeze, 0.08));
    let ell_d = abs(length(e) - radius) * max(squeeze, 0.25);
    // Only show the sweeping front half cleanly so arcs cross smoothly over the bubble.
    let front_mask = smoothstep(-0.22 * radius, 0.35 * radius, rp.y * cos(roll) + rp.x * sin(roll));
    let line = exp(-pow(ell_d / max(thickness, 0.002), 1.45));
    let inside = 1.0 - smoothstep(radius * 0.96, radius * 1.03, length(p));
    return line * front_mask * inside;
}

// 4-point diamond flare sparkle for delicate stardust motes.
fn diamond_flare(d_vec: vec2<f32>, size: f32) -> f32 {
    let dist = length(d_vec);
    let core = exp(-dist / max(size * 0.32, 0.001));
    let spike_x = exp(-abs(d_vec.y) / max(size * 0.09, 0.0005)) * exp(-abs(d_vec.x) / max(size * 1.25, 0.001));
    let spike_y = exp(-abs(d_vec.x) / max(size * 0.09, 0.0005)) * exp(-abs(d_vec.y) / max(size * 1.25, 0.001));
    return clamp(core + (spike_x + spike_y) * 0.65, 0.0, 1.5);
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

@fragment
fn fs_main(in: VsOut) -> @location(0) vec4<f32> {
    let res = u.resolution;
    let half_min = max(min(res.x, res.y) * 0.5, 1.0);
    let p = (in.pos.xy - res * 0.5) / half_min;
    let dist = length(p);
    let ang = atan2(p.y, p.x);
    let ang_norm = (ang / TWO_PI) + 0.5;

    let speed = 0.25 + abs(u.sphere_cfg.z) * 2.2;
    let t = u.time * speed;
    let bass = u.bass;
    let mid = u.audio_misc.x;
    let treble = u.audio_misc.y;
    let energy = u.audio_misc.z;
    let glow_int = max(0.15, u.glow_color.w);
    let glow_w = clamp(u.particle_cfg.z * 2.4, 0.025, 0.16);
    let arc_strength = clamp(0.45 + u.color.w * 2.2, 0.25, 1.45);
    let wave_amp = clamp(u.sphere_cfg.w * 0.014, 0.0, 0.11);

    // Base ring radius scales cleanly with min(viewport) and pulses softly on bass.
    let base_r = clamp(u.sphere_cfg.x + bass * u.audio_misc.w * 0.55, 0.28, 0.90);

    // Asymmetric rotating 8-band angular displacement around the rim (no rigid mirroring).
    let perim = fract(ang_norm + u.time * 0.045);
    var spec_sum = 0.0;
    var spec_w = 0.0;
    for (var bi = 0u; bi < 8u; bi = bi + 1u) {
        let cp = (f32(bi) + 0.5) / 8.0;
        var dd = abs(perim - cp);
        dd = min(dd, 1.0 - dd);
        let w = exp(-(dd * dd) * 28.0);
        let bin = (f32((bi * 3u + 1u) % 8u) + 0.5) / 8.0;
        spec_sum += sample_spec(bin) * w;
        spec_w += w;
    }
    let local_spec = spec_sum / max(spec_w, 0.001);

    // Three delicate swirling soap-film contour ribbons wrapping around the ring.
    let w1 = sin(ang * 2.0 + t * 1.15) * 0.45 + sin(ang * 3.0 - t * 0.85 + 1.2) * 0.35 + sin(ang * 5.0 + t * 1.4) * 0.20;
    let w2 = sin(ang * 3.0 - t * 1.05 + 2.4) * 0.50 + cos(ang * 2.0 + t * 0.78) * 0.32 + sin(ang * 4.0 + t * 1.3) * 0.18;
    let w3 = cos(ang * 2.0 - t * 0.92 + 0.7) * 0.48 + sin(ang * 5.0 - t * 1.25) * 0.30 + cos(ang * 3.0 + t * 1.1) * 0.22;

    let audio_flex = 0.28 + local_spec * 0.95 + bass * 0.42;
    let r1 = base_r + (w1 * 0.022 + local_spec * 0.028) * (0.45 + wave_amp * 14.0);
    let r2 = base_r + (w2 * 0.032 - 0.010) * (0.45 + audio_flex * 0.75);
    let r3 = base_r + (w3 * 0.024 + 0.014) * (0.40 + audio_flex * 0.55);

    let rim_sharp = 0.012 + (1.0 - clamp(u.sphere_cfg.y, 0.0, 1.0)) * 0.004;
    let d1 = abs(dist - r1);
    let d2 = abs(dist - r2);
    let d3 = abs(dist - r3);

    let ribbon1 = exp(-d1 / rim_sharp) + exp(-d1 / (glow_w * 0.85)) * 0.28;
    let ribbon2 = exp(-d2 / (rim_sharp * 1.25)) * 0.88 + exp(-d2 / glow_w) * 0.22;
    let ribbon3 = exp(-d3 / (rim_sharp * 1.45)) * 0.65;

    let c1 = ring_color(ang_norm + t * 0.11 + w1 * 0.06);
    let c2 = ring_color(ang_norm - t * 0.08 + 0.36 + w2 * 0.08);
    let c3 = ring_color(ang_norm + t * 0.06 + 0.68);

    var rgb = (c1 * ribbon1 + c2 * ribbon2 + c3 * ribbon3) * (0.58 + energy * 0.32) * glow_int * 0.85;

    // Hot white-cyan specular kiss right on the razor crests.
    let crest = pow(clamp(exp(-d1 / 0.0055) + exp(-d2 / 0.0075) * 0.55, 0.0, 1.2), 1.8);
    rgb += vec3<f32>(0.78, 0.90, 1.0) * crest * (0.38 + local_spec * 0.45) * glow_int;

    // Subtle glassy Fresnel inner-rim tint (center stays dark/clear for crisp lyrics!).
    let inside_norm = clamp(dist / max(base_r, 0.01), 0.0, 1.2);
    let fresnel = pow(inside_norm, 5.0) * smoothstep(base_r * 1.04, base_r * 0.96, dist);
    rgb += mix(c1, c2, 0.5) * fresnel * (0.18 + energy * 0.16) * glow_int;

    // Two sweeping tilted diagonal plasma arcs slicing smoothly across the glass bubble.
    let sq1 = 0.22 + 0.56 * abs(sin(t * 0.32 + 0.4));
    let arc1 = orbital_arc(p, base_r * 0.985, t * 0.28 + 0.62, t * 0.45, sq1, 0.013 + bass * 0.008);
    let sq2 = 0.18 + 0.52 * abs(cos(t * 0.26 - 0.5));
    let arc2 = orbital_arc(p, base_r * 0.975, -t * 0.22 + 2.15, -t * 0.38, sq2, 0.011 + mid * 0.007);

    let arc_col1 = ring_color(ang_norm + t * 0.16 + 0.22);
    let arc_col2 = ring_color(ang_norm - t * 0.12 + 0.58);
    rgb += (arc_col1 * arc1 + arc_col2 * arc2 * 0.80) * arc_strength * (0.48 + energy * 0.55) * glow_int;

    // Crisp hot core along sweeping arcs.
    let arc_hot = (pow(arc1, 2.6) + pow(arc2, 2.6) * 0.7) * arc_strength;
    rgb += vec3<f32>(0.85, 0.94, 1.0) * arc_hot * (0.45 + treble * 0.45);

    // Twinkling stardust motes & 4-point diamond flares orbiting the rim and interior.
    let density = clamp(u.particle_cfg.y, 0.15, 1.6);
    let star_count = u32(clamp(round(18.0 * density), 4.0, 28.0));
    let star_sz = clamp(u.particle_cfg.x * 0.0085, 0.009, 0.040);
    for (var si = 0u; si < star_count; si = si + 1u) {
        let fi = f32(si);
        let h1 = hash21(vec2<f32>(fi * 1.37, 7.13));
        let h2 = hash21(vec2<f32>(fi * 2.91, 3.71));
        let h3 = hash21(vec2<f32>(fi * 4.19, 9.41));

        let orbit_r = base_r * mix(0.55, 1.06, h1);
        let orbit_ang = h2 * TWO_PI + t * (0.14 + h3 * 0.38) * select(-1.0, 1.0, (si % 2u) == 0u);
        let sp = vec2<f32>(cos(orbit_ang), sin(orbit_ang)) * orbit_r;

        let twinkle = pow(0.5 + 0.5 * sin(u.time * (2.2 + h3 * 3.8) + fi * 1.9), 2.5);
        let boost = 0.25 + twinkle * (0.55 + treble * 0.85 + energy * 0.35);
        let local_sz = star_sz * mix(0.55, 1.35, h1) * (0.85 + treble * 0.35);
        let fl = diamond_flare(p - sp, local_sz);
        if (fl > 0.002) {
            let sc = mix(ring_color(h2 + t * 0.14), vec3<f32>(0.92, 0.96, 1.0), 0.55);
            rgb += sc * fl * boost * 0.62 * glow_int;
        }
    }

    // Soft outer halo hugging the bubble perimeter.
    let halo_d = max(0.0, dist - base_r);
    let halo = exp(-halo_d / max(glow_w * 1.65, 0.02)) * smoothstep(base_r * 0.82, base_r * 1.0, dist);
    rgb += mix(c1, c2, 0.5) * halo * (0.12 + bass * 0.18) * glow_int;

    // Optional aspect-uniform rounded Fluid Edge pairing (style == 6).
    if (u.counts.x == 6u) {
        let corner_r = half_min * 0.16;
        let edge_dist = rounded_edge_dist(in.pos.xy, res, half_min, corner_r);
        let edge_dynamic = (u.counts.w & 1u) != 0u;
        var wave = 0.45;
        var edge_spec = energy * 0.5;
        if (edge_dynamic) {
            let rot = u.time * 0.085;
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
            edge_spec = bs / max(bw, 0.0001);
            wave = 0.5 + 0.5 * (
                sin(ep * TWO_PI * 2.0 + u.time * 1.1) * 0.36 +
                sin(ep * TWO_PI * 3.0 - u.time * 0.8 + 1.3) * 0.34 +
                sin(ep * TWO_PI * 5.0 + u.time * 0.95 + 2.7) * 0.30
            );
        }
        let thickness = 0.048 + 0.095 * wave * (0.25 + energy * 0.85) + bass * 0.055 + edge_spec * 0.105;
        let falloff = pow(clamp(1.0 - edge_dist / max(thickness, 0.001), 0.0, 1.0), 3.1);
        let edge_col = ring_color(ang_norm + u.time * 0.14 + wave * 0.10);
        rgb += edge_col * falloff * (0.24 + energy * 0.72 + edge_spec * 0.42) * max(0.15, glow_int * 0.65);
    }

    let mapped_rgb = soft_highlight(rgb);
    let transparent_bg = (u.counts.w & 2u) != 0u;
    if (transparent_bg) {
        let out_a = clamp(max(mapped_rgb.r, max(mapped_rgb.g, mapped_rgb.b)) * 1.15, 0.0, 1.0);
        let premul = min(mapped_rgb, vec3<f32>(out_a));
        return vec4<f32>(premul, out_a);
    }

    var bg = vec3<f32>(0.0028, 0.0038, 0.0085);
    if (u.counts.y == 1u) {
        bg += google_rainbow(in.uv.x * 0.4 + in.uv.y * 0.25 + u.time * 0.06) * (0.005 + energy * 0.007);
    }
    return vec4<f32>(bg + mapped_rgb, 1.0);
}
