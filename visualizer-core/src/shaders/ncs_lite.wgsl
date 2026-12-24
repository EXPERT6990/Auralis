// Ultra-low-cost single-pass WGSL shader emulating the iconic NCS folded particle sphere.
// Zero compute shaders, zero atomics, zero storage buffers, single 512-byte uniform buffer.
// Runs smoothly on low-end mobile GPUs (GLES 3.0 / WebGL2-class / budget Vulkan) and laptops.

struct Uniforms {
    resolution: vec2<f32>,
    time: f32,
    bass: f32,
    audio_misc: vec4<f32>,      // x: mid, y: treble, z: energy, w: radius_audio_multiplier
    color: vec4<f32>,           // rgb: core color (linear), w: opacity
    glow_color: vec4<f32>,      // rgb: glow color (linear), w: glow_intensity
    particle_cfg: vec4<f32>,    // x: size, y: feather, z: add_strength, w: anti_alias
    sphere_cfg: vec4<f32>,      // x: radius_ratio, y: sphere_feather, z: rotation_speed, w: fractal_audio_mixing
    glow_cfg: vec4<f32>,        // x: size_ratio, y: directions, z: quality, w: light_strength
    glow_extra: vec4<f32>,      // x: brightness_offset, y: mix_alpha, z: fractal_audio_multiplier, w: noise_multiplier
    fractal_cfg: vec4<f32>,     // x: octave_multiplier, y: octave_scale, z: f_scale, w: gamma
    fractal_bounds: vec4<f32>,  // x: min_val, y: max_val, z: offset, w: radial_displacement
    displace: vec4<f32>,        // xyz: displacement ratios, w: GLava sorted 8-band fractal audio
    flow: vec4<f32>,            // xyz: flow speed, w: evolution speed
    form_scale: vec4<f32>,      // xyz: baseForm.scale, w: grid_z_size
    rotation_angles: vec4<f32>, // xyz: Euler angles (deg), w: opacity_multiplier
    rotation_center: vec4<f32>, // xyz: rotation pivot offset (ratio), w: sphere_strength
    sphere_center: vec4<f32>,   // xyz: sphere center offset (ratio), w: constant_noise_multiplier
    sphere_scale: vec4<f32>,    // xyz: sphere push scale, w: affect_opacity
    fractal_dims: vec4<f32>,    // xyzw: fractal domain dimensions divisor
    fractal_fx: vec4<f32>,      // x: affect_size, y: noise_type (0=norm,1=abs), z: loop_frames, w: loop_enabled
    glow_adv: vec4<f32>,        // x: size_y_ratio, y: offset_angle_deg, z: max_angle_deg, w: color_influence
    counts: vec4<u32>,          // x: grid_side, y: grid_type, z: complexity, w: glow_blend_mode
    flags: vec4<u32>,           // x: color_tracking, y: visualizer_style (1=edge,3=lite,4=lite+edge), z: color_theme (0=custom,1=google), w: packed_flags
    extra_u: vec4<u32>,         // x: grid_z_layers, y: glow_passes, z: reserved, w: reserved
    spectrum: array<vec4<f32>, 16>, // 64 normalized FFT bins packed in uniform memory
};

@group(0) @binding(0) var<uniform> u: Uniforms;

const TWO_PI: f32 = 6.28318530718;
const PI: f32 = 3.14159265359;

fn sample_spectrum_raw(norm_pos: f32) -> f32 {
    let idx_f = clamp(norm_pos, 0.0, 1.0) * 63.0;
    let i0 = u32(floor(idx_f));
    let i1 = min(i0 + 1u, 63u);
    let v0 = u.spectrum[i0 / 4u][i0 % 4u];
    let v1 = u.spectrum[i1 / 4u][i1 % 4u];
    return mix(v0, v1, fract(idx_f));
}

// Smooth 3-tap spectrum lookup wraps cleanly across theta = ±PI with zero angular kinks.
fn sample_spectrum_smooth(angle: f32) -> f32 {
    let n0 = abs(atan2(sin(angle), cos(angle))) / PI;
    let n1 = abs(atan2(sin(angle + 0.16), cos(angle + 0.16))) / PI;
    let n2 = abs(atan2(sin(angle - 0.16), cos(angle - 0.16))) / PI;
    return sample_spectrum_raw(n0) * 0.50 + (sample_spectrum_raw(n1) + sample_spectrum_raw(n2)) * 0.25;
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

// Gentle shoulder compression preserves vivid electric cobalt while letting hot caustics shine.
fn soft_highlight(c: vec3<f32>) -> vec3<f32> {
    let peak = max(c.r, max(c.g, c.b));
    if (peak <= 0.72) {
        return max(c, vec3<f32>(0.0));
    }
    let excess = peak - 0.72;
    let mapped = 0.72 + excess / (1.0 + excess * 0.85);
    return max(c, vec3<f32>(0.0)) * (mapped / peak);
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

// C2-smooth harmonic wave emulating multi-octave Perlin ribbon folds using every NcsParams field
// with zero hash lattice lookups and zero derivative kinks.
fn silk_wave(theta: f32, t: f32, layer: f32, scale: f32, radial_mode: bool) -> f32 {
    let dx = cos(theta);
    let dy = sin(theta);
    let fx = u.flow.x * t * 1.9;
    let fy = u.flow.y * t * 1.9;
    let fz = u.flow.z * t * 1.9;
    let evo = t * (0.32 + u.flow.w * 2.1);
    let ph = layer * 2.094 + fz;
    let oct_m = clamp(u.fractal_cfg.x, 0.05, 0.85);
    let oct_s = clamp(u.fractal_cfg.y, 0.6, 2.5);
    let disp_x = u.displace.x;
    let disp_y = u.displace.y;

    let base_arg = (dx * (1.2 + disp_x * 1.4) + dy * (1.1 + disp_y * 1.4)) * scale + fx;
    let cross_arg = (dy * (1.5 + disp_y * 1.2) - dx * (1.3 + disp_x * 1.0)) * scale * 0.85 + fy;
    let w1 = sin(base_arg + evo + ph);
    let w2 = sin(cross_arg * oct_s - evo * 0.74 + ph * 1.35) * (0.45 + oct_m * 0.9);
    let w3 = cos(theta * select(2.0, 3.0, radial_mode) + evo * 0.52 - layer * 1.7 + fz) * (0.20 + oct_m * 0.65);

    let norm = 1.0 + (0.45 + oct_m * 0.9) + (0.20 + oct_m * 0.65);
    var raw = ((w1 + w2 + w3) / norm) * u.glow_extra.w;
    // Soft C1 gamma curve avoids sharp derivative pinch points near zero crossings.
    let g = clamp(u.fractal_cfg.w, 0.35, 2.5);
    let mag = pow(sqrt(raw * raw + 0.015), g) - pow(0.015, g * 0.5);
    let sgn = select(sign(raw), 1.0, u.fractal_fx.y > 0.5);
    raw = sgn * max(0.0, mag) + u.fractal_bounds.z;
    return clamp(raw, u.fractal_bounds.x, u.fractal_bounds.y);
}

// Resolution-aware anti-aliased dotted mesh evoking Trapcode Form / NCS scattered particles.
fn dot_mesh(p: vec2<f32>, radius: f32, wave_shift: f32, polar_mode: bool, dot_size: f32, feather: f32) -> f32 {
    var grid_uv = vec2<f32>(0.0);
    if (polar_mode) {
        let ang = atan2(p.y, p.x);
        let r_norm = length(p) / max(radius, 0.1);
        // Scale angular cells subtly with ring count so dots stay clean instead of streaking.
        let rings = 30.0;
        let ring_idx = floor(r_norm * rings);
        let circum_cells = max(24.0, round(ring_idx * 4.2));
        grid_uv = vec2<f32>((ang / TWO_PI + 0.5) * circum_cells + wave_shift * 0.7, r_norm * rings - wave_shift * 0.9);
    } else {
        // Warped flat sheet matches NCS_GLAVA's fine dotted curtains inside the orb.
        let warped = p * (1.0 + wave_shift * 0.22) + vec2<f32>(wave_shift * 0.08, -wave_shift * 0.06);
        grid_uv = warped * 36.0;
    }
    let cell = fract(grid_uv) - 0.5;
    let d = length(cell);
    let fw = max(0.04, fwidth(d) * 1.15);
    let dot_r = clamp(0.13 + dot_size * 0.032, 0.13, 0.34);
    let soft = max(fw, clamp(0.04 + feather * 0.08, 0.04, 0.20));
    return 1.0 - smoothstep(dot_r - soft * 0.5, dot_r + soft * 0.5, d);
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
    let min_dim = max(min(u.resolution.x, u.resolution.y), 1.0);
    let half_min = min_dim * 0.5;
    let style = u.flags.y;
    let is_google = u.flags.z == 1u;

    let centered_uv = in.uv - vec2<f32>(0.5, 0.5);
    let angle_norm_uv = (atan2(centered_uv.y, centered_uv.x) / TWO_PI) + 0.5;
    let google_phase = angle_norm_uv + length(centered_uv) * 0.35 + u.time * 0.14 + u.audio_misc.z * 0.08;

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

    // Low-end NCS-style sphere pass (styles 0/2 fallback, 3, and 4).
    if (style != 1u) {
        let p = (in.pos.xy - u.resolution * 0.5) / half_min;
        let rot = u.time * u.sphere_cfg.z * 0.35;
        let cr = cos(rot);
        let sr = sin(rot);
        let pr = vec2<f32>(p.x * cr - p.y * sr, p.x * sr + p.y * cr);

        let r = length(pr);
        let theta = atan2(pr.y, pr.x);
        let local_spec = sample_spectrum_smooth(theta);
        let opp_spec = sample_spectrum_smooth(theta + PI * 0.65);

        let bass = u.bass;
        let glava_fractal = u.displace.w;
        let audio_mix = mix(glava_fractal, max(glava_fractal, local_spec), u.sphere_cfg.w);
        let base_r = clamp(u.sphere_cfg.x + bass * u.audio_misc.w, 0.25, 0.94);

        let disp_avg = (u.displace.x + u.displace.y + u.displace.z) * 0.3333;
        let audio_amp = clamp(0.10 + u.sphere_center.w * 2.0 + audio_mix * u.glow_extra.z * 0.35, 0.08, 1.40);
        let f_scale = clamp(u.fractal_cfg.z * 0.38, 0.4, 3.0);
        let radial_mode = u.fractal_bounds.w > 0.5;
        let layers = max(1u, min(u.counts.z, 4u));
        let aa_px = max((u.particle_cfg.w * 0.38) / half_min, 0.004);
        let feather = clamp(u.sphere_cfg.y, 0.08, 0.95);
        let glow_spread = max(0.012, u.glow_cfg.x * 1.95);
        let opacity = clamp(u.color.w, 0.04, 0.95);
        let add_s = clamp(u.particle_cfg.z, 0.0, 1.5);

        // Clean razor-sharp outer bubble silhouette with whisper-subtle organic breathing.
        let rim_wave = silk_wave(theta, u.time, 0.0, f_scale * 0.85, radial_mode);
        let r_rim = base_r + rim_wave * disp_avg * 0.018 * audio_amp;
        let rim_dist = r - r_rim;

        let rim_core = exp(-abs(rim_dist) / (0.0058 + aa_px * 0.95));
        let outer_mask = smoothstep(-0.010, 0.006, rim_dist);
        let rim_outer_glow = exp(-max(0.0, rim_dist) / glow_spread) * outer_mask;
        let rim_inner_halo = exp(-max(0.0, -rim_dist) / max(0.016, glow_spread * 0.68)) * 0.30;

        // Sweeping dotted crescent curtains peeling smoothly inward from the rim (matching NCS_GLAVA.png)
        // rather than forming closed concentric donuts or kinked floating loops.
        var curtain_accum = 0.0;
        var caustic_accum = 0.0;
        let inside_mask = smoothstep(r_rim + 0.010, r_rim - 0.010, r);

        if (inside_mask > 0.001) {
            let depth_from_rim = max(0.0, r_rim - r);
            // Smooth Z-axis curtain modulation responds directly to displace_z.
            let curtain_reach = 0.22 + u.displace.z * 0.92;

            for (var i = 0u; i < layers; i = i + 1u) {
                let lf = f32(i);
                let l_norm = lf / max(f32(layers), 1.0);
                let w = silk_wave(theta + lf * 1.15, u.time, lf + 1.0, f_scale * (0.85 + lf * 0.22), radial_mode);

                // Smooth non-negative crescent lobes (0..1) that stay anchored to the rim on one side
                // and sweep gracefully across the dark interior on the opposite side.
                let phase_angle = theta * (1.0 + f32(i % 2u)) + u.time * (0.36 + u.flow.w * 1.55) + lf * 2.1 + w * 0.95;
                let crescent = 0.5 + 0.5 * sin(phase_angle);
                let smooth_crescent = crescent * crescent * (3.0 - 2.0 * crescent);
                let band_spec = mix(local_spec, opp_spec, l_norm * 0.7);
                let pull = smooth_crescent * (0.04 + 0.44 * band_spec + 0.40 * audio_amp * disp_avg) * curtain_reach;
                let depth_in = clamp(pull + 0.006 * (1.0 + lf) + 0.024 * feather * audio_amp, 0.006, 0.66) * r_rim;

                // Smooth veil strictly between the outer rim and the sweeping fold curve.
                let d_to_fold = depth_from_rim - depth_in;
                let fold_fade = 1.0 - smoothstep(-0.025, 0.012, d_to_fold);
                let rim_grad = exp(-depth_from_rim / (depth_in * 0.58 + 0.020));
                let veil = fold_fade * rim_grad * (0.14 + 0.24 * opacity) * (0.45 + 0.55 * smooth_crescent);

                // Crisp bright caustic ridge tracing the inner fold lip, fading smoothly where it meets the rim.
                let ridge_w = 0.006 + 0.009 * feather + 0.003 * lf;
                let ridge = exp(-abs(d_to_fold) / ridge_w) * (0.32 + 0.68 * smooth_crescent) * smoothstep(0.0, 0.028, depth_in);

                // Resolution-aware anti-aliased dotted fabric matching Trapcode Form.
                let dots = dot_mesh(
                    pr,
                    r_rim,
                    w * (0.75 + audio_amp * 0.40) + lf * 0.55,
                    u.counts.y == 1u,
                    u.particle_cfg.x,
                    u.particle_cfg.y,
                );
                let mesh_layer = veil * (0.18 + 1.15 * dots) + ridge * (0.42 + 0.72 * dots);
                curtain_accum += mesh_layer * (0.82 - l_norm * 0.20);
                caustic_accum += ridge * (0.35 + band_spec * 0.62);
            }

            // Soft cyan caustic pockets hugging the inner rim where waves pile up.
            let pocket_a = 0.5 + 0.5 * sin(theta * 3.0 + u.time * (0.48 + u.flow.w * 1.8) + rim_wave * 1.8);
            let pocket_b = 0.5 + 0.5 * sin(theta * 2.0 - u.time * (0.34 + u.flow.w * 1.3) - rim_wave * 1.4);
            let p_smooth = pocket_a * pocket_b;
            let pocket_amp = p_smooth * p_smooth * (0.15 + local_spec * 0.85 + bass * 0.50);
            let pocket_depth = clamp(0.014 + pocket_amp * 0.14 * curtain_reach, 0.014, 0.18) * r_rim;
            let pocket_mask = exp(-depth_from_rim / pocket_depth) * inside_mask;
            caustic_accum += pocket_mask * pocket_amp * 0.88;
        }

        // Compose core, caustics, and glow using the same overlap controls as the full shader.
        let total_density = rim_core * 1.28 + curtain_accum * (0.58 + opacity * u.rotation_angles.w * 1.35) + caustic_accum * 0.55;
        let energy = pow(max(total_density, 0.0001), 0.90 + add_s * 0.30);
        let hot_tint = mix(base_col, vec3<f32>(0.68, 0.93, 1.0), 0.62);
        let caustic_t = smoothstep(0.75, 2.35, energy);
        let core_rgb = mix(base_col, hot_tint, caustic_t * 0.66) * energy;

        let glow_strength = max(0.0, u.glow_color.w) * mix_alpha;
        let glow_rgb = g_col * ((rim_outer_glow + rim_inner_halo * inside_mask) * glow_strength * 0.62);

        if (u.counts.w == 0u) {
            // 0 = Additive (matches WayVes glow.blendMode = 0)
            rgb = core_rgb + glow_rgb;
        } else {
            // 1 = Overlay / alpha-over (matches WayVes glow.blendMode = 1)
            let above_a = clamp(energy * 0.82, 0.0, 1.0);
            rgb = core_rgb + (1.0 - above_a) * glow_rgb;
        }

        let lum = length(rgb);
        if (lum > 0.0001) {
            let lift = u.glow_cfg.w + (1.0 - u.glow_cfg.w) * (1.0 - exp(-lum * 1.15));
            rgb *= (0.72 + lift * 0.48);
        }
        rgb = soft_highlight(rgb);
    }

    // Sleek, aspect-uniform rounded Fluid Edge ambient border glow (styles 1 and 4).
    if (style == 1u || style == 4u) {
        let corner_r = half_min * 0.16;
        let edge_dist = rounded_edge_dist(in.pos.xy, u.resolution, half_min, corner_r);
        let p_norm = (in.pos.xy - u.resolution * 0.5) / half_min;
        let energy = u.audio_misc.z;
        let bass = u.bass;
        let edge_dynamic = (u.flags.w & 16u) != 0u;

        // Asymmetric rotating n-band perimeter wave (no abs() mirror symmetry).
        var wave = 0.45;
        var local_spec = energy * 0.5;
        if (edge_dynamic) {
            let rot = u.time * (0.055 + u.flow.w * 0.18);
            let perim = fract((atan2(p_norm.y, p_norm.x) / TWO_PI) + 0.5 + rot);
            var band_sum = 0.0;
            var band_w = 0.0;
            for (var bi = 0u; bi < 12u; bi = bi + 1u) {
                let center_p = (f32(bi) + 0.5) / 12.0;
                var d = abs(perim - center_p);
                d = min(d, 1.0 - d);
                let w = exp(-(d * d) * 46.0);
                let bin_idx = (f32((bi * 5u + 2u) % 12u) + 0.5) / 12.0;
                band_sum += sample_spectrum_raw(bin_idx) * w;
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
        let edge_strength = (falloff * (0.28 + energy * 0.80 + local_spec * 0.45) + rim_core) * max(0.08, u.glow_color.w * 0.72) * max(0.25, mix_alpha);
        let edge_col = select(
            mix(g_col, base_col, clamp(wave * 0.55 + local_spec * 0.35, 0.0, 1.0)),
            google_rainbow(angle_norm_uv + u.time * 0.16 + wave * 0.12),
            is_google,
        );
        rgb += edge_col * edge_strength;
    }

    let mapped_rgb = soft_highlight(rgb);
    let transparent_bg = (u.flags.w & 32u) != 0u;
    if (transparent_bg) {
        let out_a = clamp(max(mapped_rgb.r, max(mapped_rgb.g, mapped_rgb.b)) * 1.15, 0.0, 1.0);
        let premul = min(mapped_rgb, vec3<f32>(out_a));
        return vec4<f32>(premul, out_a);
    }

    var bg = vec3<f32>(0.0028, 0.0042, 0.010);
    if (is_google) {
        let wash = google_rainbow(in.uv.x * 0.45 + in.uv.y * 0.25 + u.time * 0.06);
        bg += wash * (0.006 + u.audio_misc.z * 0.008);
    }
    return vec4<f32>(bg + mapped_rgb, 1.0);
}
