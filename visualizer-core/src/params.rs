use bytemuck::{Pod, Zeroable};
use serde::{Deserialize, Serialize};

/// Preset identifiers shared between Rust and Kotlin.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PresetId {
    /// Default balanced preset designed to run smoothly on Android and desktop.
    FluidEdge,
    /// Denser blue sphere inspired by NCS_Spectrum_GLava.
    ClassicBlue,
    /// High-density desktop showcase preset with wide glow.
    UltraSphere,
    /// Ultra-low-cost single-pass NCS-style sphere for low-end/mobile devices.
    LowEndNcs,
}

impl PresetId {
    pub fn display_name(self) -> &'static str {
        match self {
            Self::FluidEdge => "Fluid Edge",
            Self::ClassicBlue => "Classic Blue",
            Self::UltraSphere => "Ultra Sphere",
            Self::LowEndNcs => "NCS Lite",
        }
    }

    pub fn to_params(self) -> NcsParams {
        match self {
            Self::FluidEdge => NcsParams::fluid_edge(),
            Self::ClassicBlue => NcsParams::classic_blue(),
            Self::UltraSphere => NcsParams::ultra_sphere(),
            Self::LowEndNcs => NcsParams::low_end_ncs(),
        }
    }
}

/// Complete live-tunable parameter set unifying NCS_Spectrum_GLava and WayVes options.
///
/// Spatial parameters (radius, displacements, glow size) are expressed as ratios of
/// `min(viewport.x, viewport.y)` so resizing the window preserves a centered sphere
/// at any aspect ratio.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NcsParams {
    // 1. Base form & particle density
    /// 0 = concentric spherical grid, 1 = rectangular grid.
    pub grid_type: u32,
    /// Multiplier for particle grid dimensions (e.g. 0.35 mobile, 1.0 desktop).
    pub particle_density: f32,
    /// Particle disk radius in logical pixels (scaled gently with resolution).
    pub particle_size: f32,
    /// Base sphere radius relative to min(width, height) * 0.5.
    pub sphere_radius_ratio: f32,
    /// Width of the soft spherical shell band (0..1).
    pub sphere_feather: f32,
    /// Continuous Y/X rotation speed in radians/sec.
    pub rotation_speed: f32,

    // 2. Particle color & blending
    pub color: [f32; 3],
    pub opacity: f32,
    pub color_intensity_add_strength: f32,
    pub anti_alias: f32,
    pub particle_feather: f32,
    pub color_tracking: bool,

    // 3. Glow post-process
    /// Glow blur radius relative to min(width, height).
    pub glow_size_ratio: f32,
    pub glow_intensity: f32,
    pub glow_directions: f32,
    pub glow_quality: f32,
    pub glow_color: [f32; 3],
    /// 0 = alpha mix, 1 = additive (WayVes default).
    pub glow_blend_mode: u32,
    pub glow_brightness_offset: f32,
    pub glow_light_strength: f32,
    pub glow_mix_alpha: f32,

    // 4. Audio reactivity
    pub radius_audio_multiplier: f32,
    pub fractal_audio_mixing: f32,
    pub fractal_audio_multiplier: f32,

    // 5. Fractal field & flow
    pub octave_multiplier: f32,
    pub octave_scale: f32,
    pub complexity: u32,
    pub f_scale: f32,
    pub gamma: f32,
    pub min_val: f32,
    pub max_val: f32,
    pub offset: f32,
    pub noise_multiplier: f32,
    pub radial_displacement: bool,
    /// Displacements relative to min(width, height) * 0.5.
    pub displace: [f32; 3],
    /// Flow speed in X, Y, Z, and evolution (W).
    pub flow: [f32; 4],

    // 6. Runtime performance & visualizer style
    /// Target frame rate cap for preview/overlay (0 = uncapped, default 60).
    #[serde(default = "default_max_fps")]
    pub max_fps: u32,
    /// 0 = NCS Sphere, 1 = Fluid Edge, 2 = Sphere + Fluid Edge,
    /// 3 = NCS Lite (low-end single-pass), 4 = NCS Lite + Fluid Edge.
    #[serde(default = "default_visualizer_style")]
    pub visualizer_style: u32,
    /// 0 = Custom / Default, 1 = Google Theme (dynamic rainbow palette).
    #[serde(default)]
    pub color_theme: u32,
}

fn default_max_fps() -> u32 {
    60
}

fn default_visualizer_style() -> u32 {
    2
}

impl Default for NcsParams {
    fn default() -> Self {
        Self::fluid_edge()
    }
}

impl NcsParams {
    /// Default preset: crisp silk-folded sphere balanced for Android and desktop GPUs.
    pub fn fluid_edge() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.78,
            particle_size: 2.5,
            sphere_radius_ratio: 0.74,
            sphere_feather: 0.44,
            rotation_speed: 0.12,

            // Linear-space vivid electric blue (swapchain is sRGB).
            color: [0.012, 0.36, 1.0],
            opacity: 0.22,
            color_intensity_add_strength: 0.42,
            anti_alias: 5.5,
            particle_feather: 0.90,
            color_tracking: false,

            glow_size_ratio: 0.028,
            glow_intensity: 1.25,
            glow_directions: 12.0,
            glow_quality: 4.0,
            glow_color: [0.008, 0.26, 1.0],
            glow_blend_mode: 1,
            glow_brightness_offset: 0.0,
            glow_light_strength: 0.56,
            glow_mix_alpha: 1.0,

            radius_audio_multiplier: 0.16,
            fractal_audio_mixing: 0.52,
            fractal_audio_multiplier: 1.85,

            octave_multiplier: 0.26,
            octave_scale: 1.0,
            complexity: 2,
            f_scale: 1.35,
            gamma: 1.0,
            min_val: -1.8,
            max_val: 1.8,
            offset: 0.0,
            noise_multiplier: 1.0,
            radial_displacement: false,
            displace: [0.36, 0.32, 0.44],
            flow: [0.0, 0.18, 0.0, 0.16],
            max_fps: 60,
            visualizer_style: 2,
            color_theme: 0,
        }
    }

    /// Deep cobalt sphere closely matching NCS_Spectrum_GLava's folded caustic style.
    pub fn classic_blue() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.98,
            particle_size: 2.4,
            sphere_radius_ratio: 0.78,
            sphere_feather: 0.45,
            rotation_speed: 0.08,

            color: [0.010, 0.34, 1.0],
            opacity: 0.20,
            color_intensity_add_strength: 0.38,
            anti_alias: 5.0,
            particle_feather: 0.85,
            color_tracking: false,

            glow_size_ratio: 0.026,
            glow_intensity: 1.20,
            glow_directions: 16.0,
            glow_quality: 5.0,
            glow_color: [0.008, 0.24, 1.0],
            glow_blend_mode: 1,
            glow_brightness_offset: 0.0,
            glow_light_strength: 0.55,
            glow_mix_alpha: 1.0,

            radius_audio_multiplier: 0.14,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 2.1,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 3,
            f_scale: 1.25,
            gamma: 1.0,
            min_val: -2.0,
            max_val: 2.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            radial_displacement: false,
            displace: [0.40, 0.35, 0.48],
            flow: [0.0, 0.16, 0.0, 0.14],
            max_fps: 60,
            visualizer_style: 0,
            color_theme: 0,
        }
    }

    /// High-density desktop preset with concentric polar ribbons and wide glow.
    pub fn ultra_sphere() -> Self {
        Self {
            grid_type: 1,
            particle_density: 1.15,
            particle_size: 2.5,
            sphere_radius_ratio: 0.76,
            sphere_feather: 0.48,
            rotation_speed: 0.14,

            color: [0.02, 0.40, 1.0],
            opacity: 0.19,
            color_intensity_add_strength: 0.46,
            anti_alias: 6.0,
            particle_feather: 0.95,
            color_tracking: true,

            glow_size_ratio: 0.032,
            glow_intensity: 1.35,
            glow_directions: 16.0,
            glow_quality: 6.0,
            glow_color: [0.06, 0.18, 1.0],
            glow_blend_mode: 1,
            glow_brightness_offset: 0.03,
            glow_light_strength: 0.58,
            glow_mix_alpha: 1.0,

            radius_audio_multiplier: 0.18,
            fractal_audio_mixing: 0.60,
            fractal_audio_multiplier: 2.2,

            octave_multiplier: 0.28,
            octave_scale: 1.08,
            complexity: 3,
            f_scale: 1.40,
            gamma: 1.0,
            min_val: -2.0,
            max_val: 2.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            radial_displacement: false,
            displace: [0.38, 0.34, 0.46],
            flow: [0.04, 0.20, 0.02, 0.18],
            max_fps: 60,
            visualizer_style: 2,
            color_theme: 0,
        }
    }

    /// Ultra-low-cost single-pass NCS-style visualizer preset for budget phones and laptops.
    /// Skips compute passes and atomic storage buffers completely.
    pub fn low_end_ncs() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.50,
            particle_size: 2.2,
            sphere_radius_ratio: 0.78,
            sphere_feather: 0.44,
            rotation_speed: 0.08,

            color: [0.014, 0.40, 1.0],
            opacity: 0.28,
            color_intensity_add_strength: 0.42,
            anti_alias: 5.0,
            particle_feather: 0.85,
            color_tracking: false,

            glow_size_ratio: 0.024,
            glow_intensity: 1.15,
            glow_directions: 8.0,
            glow_quality: 2.0,
            glow_color: [0.008, 0.26, 1.0],
            glow_blend_mode: 1,
            glow_brightness_offset: 0.0,
            glow_light_strength: 0.55,
            glow_mix_alpha: 1.0,

            radius_audio_multiplier: 0.14,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 1.85,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 2,
            f_scale: 1.35,
            gamma: 1.0,
            min_val: -1.8,
            max_val: 1.8,
            offset: 0.0,
            noise_multiplier: 1.0,
            radial_displacement: false,
            displace: [0.34, 0.30, 0.36],
            flow: [0.0, 0.18, 0.0, 0.20],
            max_fps: 60,
            visualizer_style: 3,
            color_theme: 0,
        }
    }

    /// Returns clamped particle grid side length (e.g. N x N particles).
    /// Keeps total compute cost predictable across mobile and desktop.
    pub fn grid_side(&self, width: u32, height: u32) -> u32 {
        let min_dim = width.min(height).max(96) as f32;
        let scaled = (min_dim * 0.50 * self.particle_density).round() as u32;
        scaled.clamp(96, 512)
    }

    pub fn save_json(&self, path: &std::path::Path) -> Result<(), String> {
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent)
                .map_err(|e| format!("Failed to create preset dir {}: {e}", parent.display()))?;
        }
        let json = serde_json::to_string_pretty(self)
            .map_err(|e| format!("Failed to serialize preset: {e}"))?;
        std::fs::write(path, json)
            .map_err(|e| format!("Failed to write preset {}: {e}", path.display()))
    }

    pub fn load_json(path: &std::path::Path) -> Result<Self, String> {
        let content = std::fs::read_to_string(path)
            .map_err(|e| format!("Failed to read preset {}: {e}", path.display()))?;
        serde_json::from_str(&content)
            .map_err(|e| format!("Failed to parse preset {}: {e}", path.display()))
    }

    pub fn default_preset_path() -> std::path::PathBuf {
        if let Some(xdg) = std::env::var_os("XDG_CONFIG_HOME") {
            return std::path::PathBuf::from(xdg).join("auralis/preset.json");
        }
        if let Some(home) = std::env::var_os("HOME") {
            return std::path::PathBuf::from(home).join(".config/auralis/preset.json");
        }
        std::path::PathBuf::from("auralis-preset.json")
    }

    pub fn to_uniforms(
        &self,
        width: u32,
        height: u32,
        time: f32,
        bass: f32,
        mid: f32,
        treble: f32,
        energy: f32,
    ) -> NcsUniforms {
        self.to_uniforms_with_fractal(width, height, time, bass, mid, treble, energy, energy)
    }

    pub fn to_uniforms_with_fractal(
        &self,
        width: u32,
        height: u32,
        time: f32,
        bass: f32,
        mid: f32,
        treble: f32,
        energy: f32,
        fractal_audio: f32,
    ) -> NcsUniforms {
        let grid_side = self.grid_side(width, height);
        NcsUniforms {
            resolution: [width as f32, height as f32],
            time,
            bass,
            audio_misc: [mid, treble, energy, self.radius_audio_multiplier],
            color: [self.color[0], self.color[1], self.color[2], self.opacity],
            glow_color: [
                self.glow_color[0],
                self.glow_color[1],
                self.glow_color[2],
                self.glow_intensity,
            ],
            particle_cfg: [
                self.particle_size,
                self.particle_feather,
                self.color_intensity_add_strength,
                self.anti_alias,
            ],
            sphere_cfg: [
                self.sphere_radius_ratio,
                self.sphere_feather,
                self.rotation_speed,
                self.fractal_audio_mixing,
            ],
            glow_cfg: [
                self.glow_size_ratio,
                self.glow_directions,
                self.glow_quality,
                self.glow_light_strength,
            ],
            glow_extra: [
                self.glow_brightness_offset,
                self.glow_mix_alpha,
                self.fractal_audio_multiplier,
                self.noise_multiplier,
            ],
            fractal_cfg: [
                self.octave_multiplier,
                self.octave_scale,
                self.f_scale,
                self.gamma,
            ],
            fractal_bounds: [
                self.min_val,
                self.max_val,
                self.offset,
                if self.radial_displacement { 1.0 } else { 0.0 },
            ],
            displace: [
                self.displace[0],
                self.displace[1],
                self.displace[2],
                fractal_audio.clamp(0.0, 2.5),
            ],
            flow: self.flow,
            counts: [
                grid_side,
                self.grid_type,
                self.complexity.clamp(1, 6),
                self.glow_blend_mode,
            ],
            flags: [
                if self.color_tracking { 1 } else { 0 },
                self.visualizer_style.min(4),
                self.color_theme.min(1),
                0,
            ],
        }
    }
}

/// Computes the 8-band sorted fractal audio response matching `NCS_Spectrum_GLava`'s
/// band-reordering step once per frame on CPU instead of repeating it on every GPU particle.
pub fn compute_glava_fractal_audio(spectrum: &[f32], mixing: f32) -> f32 {
    if spectrum.is_empty() {
        return 0.0;
    }
    let last = spectrum.len() - 1;
    let sample = |norm: f32| -> f32 {
        let idx = ((norm.clamp(0.0, 1.0)) * last as f32).round() as usize;
        spectrum[idx.min(last)].clamp(0.0, 1.0)
    };

    let mut bands = [0.0f32; 8];
    for (i, slot) in bands.iter_mut().enumerate() {
        let p = 0.2 + i as f32 * 0.1;
        *slot = sample(p).max(sample(p + 0.05));
    }
    bands.sort_by(|a, b| a.total_cmp(b));

    let low_pair = bands[0] * bands[1];
    let high_pair = bands[6] * bands[7];
    let term_a = {
        let base = high_pair - low_pair;
        base + (high_pair - base) * bands[5]
    };
    let term_b = {
        let delta = (bands[7] - bands[0]) + ((bands[6] - bands[3]) - (bands[7] - bands[0])) * high_pair;
        let base = bands[6] * delta - low_pair.max(0.0).powf(1.05);
        base + (high_pair - base) * (bands[5] * bands[4])
    };
    let m = mixing.clamp(0.0, 1.0);
    // Add gentle root floor so mid-volume music still moves silky waves cleanly.
    let sorted_mix = term_a + (term_b - term_a) * m;
    let mean = bands.iter().sum::<f32>() / 8.0;
    (sorted_mix * 0.72 + mean * 0.42).clamp(0.0, 1.8)
}

/// GPU-ready, 16-byte-aligned uniform buffer mirroring `Uniforms` in `shaders/ncs.wgsl`.
#[repr(C)]
#[derive(Debug, Clone, Copy, Pod, Zeroable)]
pub struct NcsUniforms {
    pub resolution: [f32; 2],
    pub time: f32,
    pub bass: f32,
    pub audio_misc: [f32; 4],
    pub color: [f32; 4],
    pub glow_color: [f32; 4],
    pub particle_cfg: [f32; 4],
    pub sphere_cfg: [f32; 4],
    pub glow_cfg: [f32; 4],
    pub glow_extra: [f32; 4],
    pub fractal_cfg: [f32; 4],
    pub fractal_bounds: [f32; 4],
    pub displace: [f32; 4],
    pub flow: [f32; 4],
    pub counts: [u32; 4],
    pub flags: [u32; 4],
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_preset_is_fluid_edge_and_scales_cleanly() {
        let params = NcsParams::default();
        assert_eq!(PresetId::FluidEdge.to_params().particle_density, params.particle_density);
        let small = params.grid_side(380, 380);
        let wide = params.grid_side(1920, 380);
        assert_eq!(small, wide, "grid_side must stay bounded by min(width, height)");
    }

    #[test]
    fn presets_round_trip_json() {
        for preset in [
            PresetId::FluidEdge,
            PresetId::ClassicBlue,
            PresetId::UltraSphere,
            PresetId::LowEndNcs,
        ] {
            let params = preset.to_params();
            let json = serde_json::to_string(&params).expect("serialize preset");
            let decoded: NcsParams = serde_json::from_str(&json).expect("deserialize preset");
            assert_eq!(params.grid_type, decoded.grid_type);
            assert_eq!(params.complexity, decoded.complexity);
            assert_eq!(params.color_theme, decoded.color_theme);
            assert_eq!(params.visualizer_style, decoded.visualizer_style);
        }
        assert_eq!(PresetId::LowEndNcs.to_params().visualizer_style, 3);
    }

    #[test]
    fn glava_fractal_audio_handles_silence_and_peaks() {
        let silent = [0.0f32; 64];
        assert_eq!(compute_glava_fractal_audio(&silent, 0.5), 0.0);
        let quiet = [0.15f32; 64];
        let quiet_val = compute_glava_fractal_audio(&quiet, 0.5);
        let mut loud = [0.35f32; 64];
        loud[50] = 0.95;
        loud[56] = 0.90;
        let val = compute_glava_fractal_audio(&loud, 0.5);
        assert!(quiet_val > 0.0 && val > quiet_val && val <= 1.8, "unexpected fractal audio: quiet={quiet_val}, loud={val}");
        assert_eq!(compute_glava_fractal_audio(&[], 0.5), 0.0);
    }

    #[test]
    fn visualizer_style_accepts_lite_modes_and_clamps_above_four() {
        let mut p = NcsParams::low_end_ncs();
        p.visualizer_style = 4;
        assert_eq!(p.to_uniforms(640, 360, 0.0, 0.0, 0.0, 0.0, 0.0).flags[1], 4);
        p.visualizer_style = 99;
        assert_eq!(p.to_uniforms(640, 360, 0.0, 0.0, 0.0, 0.0, 0.0).flags[1], 4);
    }

    #[test]
    fn color_theme_defaults_to_zero_and_maps_to_uniform_flag() {
        let mut params = NcsParams::fluid_edge();
        assert_eq!(params.color_theme, 0);
        params.color_theme = 1;
        let json = serde_json::to_string(&params).expect("serialize google theme");
        assert!(json.contains("\"color_theme\":1"));
        let decoded: NcsParams = serde_json::from_str(&json).expect("deserialize google theme");
        assert_eq!(decoded.color_theme, 1);
        let uniforms = decoded.to_uniforms(640, 360, 0.0, 0.0, 0.0, 0.0, 0.0);
        assert_eq!(uniforms.flags[2], 1);

        let mut value: serde_json::Value = serde_json::from_str(&json).expect("parse json value");
        value.as_object_mut().expect("object").remove("color_theme");
        let legacy: NcsParams = serde_json::from_value(value).expect("deserialize legacy");
        assert_eq!(legacy.color_theme, 0);
    }
}
