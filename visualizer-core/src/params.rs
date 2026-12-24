use bytemuck::{Pod, Zeroable};
use serde::{Deserialize, Serialize};

use crate::audio::AudioDspConfig;

/// Preset identifiers shared between Rust and Kotlin.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum PresetId {
    /// Default balanced preset designed to run smoothly on Android and desktop.
    FluidEdge,
    /// Exact NCS_Spectrum_GLava classic cobalt sphere.
    ClassicBlue,
    /// WayVes starter-configs/ncs.glsl (and batmobile-wallpaper-extreme/ncs.glsl).
    WayvesDefault,
    /// WayVes advanced-configs/batmobile-wallpaper-extreme/ncs_mic.glsl (spherical grid, pink).
    WayvesMic,
    /// WayVes advanced-configs/WayVes Shell/wayves-shell/center-bar/ncs.glsl (30 deg Y tilt).
    WayvesShell,
    /// Purple variant inspired by NCS_Spectrum_GLava screenshots.
    GlavaPurple,
    /// Crimson neon variant inspired by NCS_Spectrum_GLava config comments.
    GlavaCrimson,
    /// Mobile-tuned Android Neon showcase style (NCS Sphere + sleek edge).
    AndroidStyle,
    /// High-density desktop showcase preset with color tracking and wide glow.
    UltraSphere,
    /// Ultra-low-cost single-pass NCS-style sphere for low-end/mobile devices.
    LowEndNcs,
    /// Iridescent holographic orbital ring with sweeping plasma arcs & sparkles (`prism_ring.wgsl`).
    PrismRing,
    /// Music-reactive Eulerian Navier-Stokes fluid simulation (`fluid.wgsl`).
    FluidSim,
}

impl PresetId {
    pub fn display_name(self) -> &'static str {
        match self {
            Self::FluidEdge => "Fluid Edge",
            Self::ClassicBlue => "Classic Blue (GLava)",
            Self::WayvesDefault => "WayVes Default",
            Self::WayvesMic => "WayVes Pink Mic",
            Self::WayvesShell => "WayVes Shell",
            Self::GlavaPurple => "GLava Purple",
            Self::GlavaCrimson => "GLava Crimson",
            Self::AndroidStyle => "Android Neon",
            Self::UltraSphere => "Ultra Sphere",
            Self::LowEndNcs => "NCS Lite",
            Self::PrismRing => "Prism Ring",
            Self::FluidSim => "Fluid Sim",
        }
    }

    pub fn to_params(self) -> NcsParams {
        match self {
            Self::FluidEdge => NcsParams::fluid_edge(),
            Self::ClassicBlue => NcsParams::classic_blue(),
            Self::WayvesDefault => NcsParams::wayves_default(),
            Self::WayvesMic => NcsParams::wayves_mic(),
            Self::WayvesShell => NcsParams::wayves_shell(),
            Self::GlavaPurple => NcsParams::glava_purple(),
            Self::GlavaCrimson => NcsParams::glava_crimson(),
            Self::AndroidStyle => NcsParams::android_style(),
            Self::UltraSphere => NcsParams::ultra_sphere(),
            Self::LowEndNcs => NcsParams::low_end_ncs(),
            Self::PrismRing => NcsParams::prism_ring(),
            Self::FluidSim => NcsParams::fluid_sim(),
        }
    }
}

fn default_one() -> f32 {
    1.0
}
fn default_true() -> bool {
    true
}
fn default_max_fps() -> u32 {
    60
}
fn default_visualizer_style() -> u32 {
    2
}
fn default_grid_z_layers() -> u32 {
    1
}
fn default_grid_z_size() -> f32 {
    0.5
}
fn default_form_scale() -> [f32; 3] {
    [2.0, 2.0, 2.0]
}
fn default_zero3() -> [f32; 3] {
    [0.0, 0.0, 0.0]
}
fn default_one3() -> [f32; 3] {
    [1.0, 1.0, 1.0]
}
fn default_one4() -> [f32; 4] {
    [1.0, 1.0, 1.0, 1.0]
}
fn default_glow_max_angle() -> f32 {
    360.0
}
fn default_glow_passes() -> u32 {
    1
}
fn default_audio_exponent() -> f32 {
    1.02
}
fn default_sample_points() -> [f32; 9] {
    [0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9]
}
fn default_sample_diffs() -> [f32; 9] {
    [0.05; 9]
}
fn default_loop_frames() -> u32 {
    200
}
fn default_gravity_step() -> f32 {
    4.2
}
fn default_average_frames() -> u32 {
    5
}
fn default_smooth_factor() -> f32 {
    0.025
}
fn default_adjacent_samples() -> u32 {
    1
}
fn default_hybrid_weight() -> f32 {
    0.65
}

/// Complete live-tunable parameter set unifying (and exceeding) both
/// `NCS_Spectrum_GLava` and `WayVes` NCS + Glow + Audio DSP options.
///
/// Spatial parameters (radius, displacements, glow size) are expressed as ratios of
/// `min(viewport.x, viewport.y) * 0.5` so resizing preserves a centered sphere at any
/// aspect ratio. Colors are **linear space** RGB (swapchain is sRGB).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NcsParams {
    // 1. Base form & particle density
    /// 0 = rectangular sheet (GLava/WayVes default), 1 = spherical grid (WayVes), 2 = polar rings.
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
    /// Number of Z grid layers (WayVes `baseForm.numParticles.z`, 1..8).
    #[serde(default = "default_grid_z_layers")]
    pub grid_z_layers: u32,
    /// Depth span of Z grid layers relative to half_min (WayVes `baseForm.zSize`).
    #[serde(default = "default_grid_z_size")]
    pub grid_z_size: f32,
    /// BaseForm scale divisor (WayVes `baseForm.scale`, default `[2, 2, 2]` matching GLava `/ 2`).
    #[serde(default = "default_form_scale")]
    pub form_scale: [f32; 3],
    /// Static 3D Euler rotation angles in degrees `[X, Y, Z]` (WayVes `baseForm.rotations`).
    #[serde(default = "default_zero3")]
    pub rotation_angles: [f32; 3],
    /// Rotation pivot offset relative to viewport center `[X, Y, Z]` (WayVes `baseForm.rotationCenter`).
    #[serde(default = "default_zero3")]
    pub rotation_center: [f32; 3],

    // 2. Sphere controls (WayVes + GLava)
    /// Push strength when particles are inside the sphere (WayVes `sphere.strength`).
    #[serde(default = "default_one")]
    pub sphere_strength: f32,
    /// Sphere center offset relative to viewport center `[X, Y, Z]` (WayVes `sphere.center`).
    #[serde(default = "default_zero3")]
    pub sphere_center: [f32; 3],
    /// Non-uniform sphere push scale `[X, Y, Z]` (WayVes `sphere.scale`).
    #[serde(default = "default_one3")]
    pub sphere_scale: [f32; 3],
    /// Optional soft outer bubble clamp (false = exact GLava/WayVes behavior).
    #[serde(default)]
    pub outer_clamp_enabled: bool,

    // 3. Particle color & blending
    pub color: [f32; 3],
    pub opacity: f32,
    /// Multiplier applied to particle opacity (WayVes `particle.opacityMultiplier`).
    #[serde(default = "default_one")]
    pub opacity_multiplier: f32,
    pub color_intensity_add_strength: f32,
    /// True = GLava `pow(d, cAS) - cAS`, false = WayVes `pow(d, cAS)`.
    #[serde(default = "default_true")]
    pub color_blend_subtract: bool,
    pub anti_alias: f32,
    pub particle_feather: f32,
    /// Real WayVes per-particle RGBA atomic color tracking buffer.
    pub color_tracking: bool,

    // 4. Glow post-process (WayVes + GLava)
    /// Glow blur X radius relative to min(width, height).
    pub glow_size_ratio: f32,
    /// Glow blur Y radius relative to min(width, height) (`0` = match X).
    #[serde(default)]
    pub glow_size_y_ratio: f32,
    pub glow_intensity: f32,
    pub glow_directions: f32,
    pub glow_quality: f32,
    pub glow_color: [f32; 3],
    /// 0 = additive (`above + below`, WayVes default 0), 1 = alpha overlay (`above + (1 - above.w) * below`).
    pub glow_blend_mode: u32,
    /// Exponent/power in WayVes `glowLightVal` (or `0.5` in GLava mode).
    pub glow_brightness_offset: f32,
    /// Distance/scale in `glowLightVal` (or `0.92` in GLava mode).
    pub glow_light_strength: f32,
    pub glow_mix_alpha: f32,
    /// Start angle offset in degrees (WayVes `glow.offsetAngle`).
    #[serde(default)]
    pub glow_offset_angle: f32,
    /// Sweep angle in degrees (WayVes `glow.maxAngle`, default `360`).
    #[serde(default = "default_glow_max_angle")]
    pub glow_max_angle: f32,
    /// 0 = use sampled color, 1 = use `glow_color` (WayVes `glow.colorInfluence`).
    #[serde(default = "default_one")]
    pub glow_color_influence: f32,
    /// Stack glow on top of resolved sphere (WayVes `glow.onTop`).
    #[serde(default)]
    pub glow_on_top: bool,
    /// Number of sequential glow post-processing passes (1..3).
    #[serde(default = "default_glow_passes")]
    pub glow_passes: u32,
    /// 0 = GLava tone curve (`dist + dist / pow(len, 0.5)`), 1 = WayVes `glowLightVal(len, offset, strength)`.
    #[serde(default)]
    pub glow_mode: u32,

    // 5. Audio reactivity (shader)
    pub radius_audio_multiplier: f32,
    pub fractal_audio_mixing: f32,
    pub fractal_audio_multiplier: f32,
    /// Exponentiation factor in WayVes `setAudio()` (default `1.02`).
    #[serde(default = "default_audio_exponent")]
    pub audio_exponent: f32,
    /// 9 normalized spectrum sample positions (WayVes `audio.samplePoints[9]`).
    #[serde(default = "default_sample_points")]
    pub audio_sample_points: [f32; 9],
    /// 9 sample step offsets (WayVes `audio.samplePointsDifferences[9]`).
    #[serde(default = "default_sample_diffs")]
    pub audio_sample_diffs: [f32; 9],

    // 6. Audio DSP (WayVes host pipeline)
    /// Peak gravity falloff rate (WayVes `gravity-step`, default `4.2`).
    #[serde(default = "default_gravity_step")]
    pub audio_gravity: f32,
    /// Number of recent frames averaged (WayVes `average-frames`, 1..16).
    #[serde(default = "default_average_frames")]
    pub audio_average_frames: u32,
    /// Spatial bin smoothing blend (WayVes `smooth-factor`, 0..1).
    #[serde(default = "default_smooth_factor")]
    pub audio_smooth_factor: f32,
    /// Neighbor bin count for spatial smoothing (WayVes `adjacent-sample-nums`, 0..8).
    #[serde(default = "default_adjacent_samples")]
    pub audio_adjacent_samples: u32,
    /// 0 = average, 1 = peak, 2 = hybrid (WayVes `sample-mode`).
    #[serde(default)]
    pub audio_sample_mode: u32,
    /// 0 = circular, 1 = sinusoidal, 2 = linear (WayVes `round-formula`).
    #[serde(default)]
    pub audio_round_formula: u32,
    /// Hybrid mode balance favoring average (WayVes `sample-hybrid-weight`).
    #[serde(default = "default_hybrid_weight")]
    pub audio_hybrid_weight: f32,
    /// Post-FFT gain multiplier (WayVes `fft-scale` normalized around `1.0`).
    #[serde(default = "default_one")]
    pub audio_fft_scale: f32,
    /// Normalized bass cutoff ratio (`0.0` = off, up to `0.45`).
    #[serde(default)]
    pub audio_fft_cutoff: f32,

    // 7. Fractal field & flow (WayVes + GLava)
    pub octave_multiplier: f32,
    pub octave_scale: f32,
    pub complexity: u32,
    pub f_scale: f32,
    pub gamma: f32,
    pub min_val: f32,
    pub max_val: f32,
    pub offset: f32,
    pub noise_multiplier: f32,
    /// 0 = signed normal noise, 1 = abs ridged noise (WayVes `fractalField.noiseType`).
    #[serde(default)]
    pub noise_type: u32,
    /// Constant noise baseline added alongside audio value (WayVes `constantNoiseMultiplier`).
    #[serde(default)]
    pub constant_noise_multiplier: f32,
    /// Amount fractal noise modulates particle opacity (WayVes `affectOpacity`).
    #[serde(default)]
    pub affect_opacity: f32,
    /// Amount fractal noise modulates particle size (WayVes `affectSize`).
    #[serde(default)]
    pub affect_size: f32,
    /// Enable periodic noise looping (WayVes `fractalField.loop`).
    #[serde(default)]
    pub noise_loop: bool,
    /// Loop frame period (WayVes `fractalField.loopFrames`).
    #[serde(default = "default_loop_frames")]
    pub noise_loop_frames: u32,
    /// Fractal domain dimensions divisor `[X, Y, Z, W]` (WayVes `fractalField.dimensions`).
    #[serde(default = "default_one4")]
    pub fractal_dimensions: [f32; 4],
    pub radial_displacement: bool,
    /// Displacements relative to min(width, height) * 0.5.
    pub displace: [f32; 3],
    /// Flow speed in X, Y, Z, and evolution (W).
    pub flow: [f32; 4],

    // 8. Runtime performance & visualizer style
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
    /// When true, Fluid Edge smoothly rotates an asymmetric n-band FFT wave around the perimeter.
    #[serde(default = "default_edge_dynamic")]
    pub edge_dynamic: bool,
    /// When true, shaders skip the opaque background fill and emit premultiplied alpha for compositing
    /// directly over custom Image / GIF, Dynamic Shader, or Solid Color backgrounds.
    #[serde(default)]
    pub transparent_background: bool,
}

fn default_edge_dynamic() -> bool {
    true
}

impl Default for NcsParams {
    fn default() -> Self {
        Self::fluid_edge()
    }
}

impl NcsParams {
    /// Extracts live WayVes-style audio DSP parameters for `AudioProcessor`.
    pub fn audio_dsp_config(&self) -> AudioDspConfig {
        AudioDspConfig {
            gravity_step: self.audio_gravity,
            average_frames: self.audio_average_frames,
            smooth_factor: self.audio_smooth_factor,
            adjacent_sample_nums: self.audio_adjacent_samples,
            sample_mode: self.audio_sample_mode,
            round_formula: self.audio_round_formula,
            sample_hybrid_weight: self.audio_hybrid_weight,
            fft_scale: self.audio_fft_scale,
            fft_cutoff: self.audio_fft_cutoff,
        }
    }

    /// Default mobile-safe preset: exact NCS 4D Perlin sphere + sleek Fluid Edge.
    pub fn fluid_edge() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.72,
            particle_size: 3.0,
            sphere_radius_ratio: 0.7236,
            sphere_feather: 0.48,
            rotation_speed: 0.0,
            grid_z_layers: 1,
            grid_z_size: 0.5,
            form_scale: [2.0, 2.0, 2.0],
            rotation_angles: [0.0, 0.0, 0.0],
            rotation_center: [0.0, 0.0, 0.0],

            sphere_strength: 1.0,
            sphere_center: [0.0, 0.0, 0.0],
            sphere_scale: [1.0, 1.0, 1.0],
            outer_clamp_enabled: true,

            // Vivid electric blue (linear-space).
            color: [0.0027, 0.2345, 0.9387],
            opacity: 0.20,
            opacity_multiplier: 1.0,
            color_intensity_add_strength: 0.32,
            color_blend_subtract: true,
            anti_alias: 6.5,
            particle_feather: 1.0,
            color_tracking: false,

            glow_size_ratio: 0.036,
            glow_size_y_ratio: 0.0,
            glow_intensity: 0.95,
            glow_directions: 12.0,
            glow_quality: 4.0,
            glow_color: [0.0021, 0.045, 0.72],
            glow_blend_mode: 0,
            glow_brightness_offset: 0.5,
            glow_light_strength: 0.92,
            glow_mix_alpha: 1.0,
            glow_offset_angle: 0.0,
            glow_max_angle: 360.0,
            glow_color_influence: 1.0,
            glow_on_top: false,
            glow_passes: 1,
            glow_mode: 0,

            radius_audio_multiplier: 0.14,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 6.0,
            audio_exponent: 1.02,
            audio_sample_points: default_sample_points(),
            audio_sample_diffs: default_sample_diffs(),

            audio_gravity: 4.2,
            audio_average_frames: 5,
            audio_smooth_factor: 0.025,
            audio_adjacent_samples: 1,
            audio_sample_mode: 0,
            audio_round_formula: 0,
            audio_hybrid_weight: 0.65,
            audio_fft_scale: 1.0,
            audio_fft_cutoff: 0.0,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 3,
            f_scale: 4.2,
            gamma: 1.0,
            min_val: -5.0,
            max_val: 5.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            noise_type: 0,
            constant_noise_multiplier: 0.03,
            affect_opacity: 0.0,
            affect_size: 0.0,
            noise_loop: false,
            noise_loop_frames: 200,
            fractal_dimensions: [1.0, 1.0, 1.0, 1.0],
            radial_displacement: false,
            displace: [0.32, 0.28, 0.34],
            flow: [0.0, 0.18, 0.0, 0.12],
            max_fps: 60,
            visualizer_style: 2,
            color_theme: 0,
            edge_dynamic: true,
            transparent_background: false,
        }
    }

    /// Exact NCS_Spectrum_GLava classic cobalt sphere (`ncs.glsl` + `ncs/{1,2,3}.frag`).
    pub fn classic_blue() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.95,
            particle_size: 3.0,
            sphere_radius_ratio: 0.7237,
            sphere_feather: 0.45,
            rotation_speed: 0.0,
            grid_z_layers: 1,
            grid_z_size: 0.5,
            form_scale: [2.0, 2.0, 2.0],
            rotation_angles: [0.0, 0.0, 0.0],
            rotation_center: [0.0, 0.0, 0.0],

            sphere_strength: 1.0,
            sphere_center: [0.0, 0.0, 0.0],
            sphere_scale: [1.0, 1.0, 1.0],
            outer_clamp_enabled: true,

            // GLava sRGB (0.0118, 0.1412, 0.3412) lifted for crisp linear cobalt/cyan match to NCS_GLAVA.png.
            color: [0.0020, 0.22, 0.96],
            opacity: 0.065,
            opacity_multiplier: 1.0,
            color_intensity_add_strength: 0.22,
            color_blend_subtract: true,
            anti_alias: 5.0,
            particle_feather: 1.0,
            color_tracking: false,

            glow_size_ratio: 0.028,
            glow_size_y_ratio: 0.0,
            glow_intensity: 0.68,
            glow_directions: 16.0,
            glow_quality: 6.0,
            glow_color: [0.0015, 0.14, 0.88],
            glow_blend_mode: 0,
            glow_brightness_offset: 0.5,
            glow_light_strength: 0.92,
            glow_mix_alpha: 1.0,
            glow_offset_angle: 0.0,
            glow_max_angle: 360.0,
            glow_color_influence: 1.0,
            glow_on_top: false,
            glow_passes: 1,
            glow_mode: 0,

            radius_audio_multiplier: 0.20,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 8.5,
            audio_exponent: 1.05,
            audio_sample_points: default_sample_points(),
            audio_sample_diffs: default_sample_diffs(),

            audio_gravity: 4.2,
            audio_average_frames: 5,
            audio_smooth_factor: 0.025,
            audio_adjacent_samples: 1,
            audio_sample_mode: 0,
            audio_round_formula: 0,
            audio_hybrid_weight: 0.65,
            audio_fft_scale: 1.0,
            audio_fft_cutoff: 0.0,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 3,
            f_scale: 4.6,
            gamma: 1.0,
            min_val: -5.0,
            max_val: 5.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            noise_type: 0,
            constant_noise_multiplier: 0.02,
            affect_opacity: 0.0,
            affect_size: 0.0,
            noise_loop: false,
            noise_loop_frames: 200,
            fractal_dimensions: [1.0, 1.0, 1.0, 1.0],
            radial_displacement: false,
            displace: [0.2895, 0.2500, 0.3026],
            flow: [0.0, 0.22, 0.0, 0.12],
            max_fps: 60,
            visualizer_style: 0,
            color_theme: 0,
            edge_dynamic: true,
            transparent_background: false,
        }
    }

    /// WayVes `starter-configs/ncs.glsl` (and `advanced-configs/batmobile-wallpaper-extreme/ncs.glsl`).
    pub fn wayves_default() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.90,
            particle_size: 3.0,
            sphere_radius_ratio: 0.7236,
            sphere_feather: 0.50,
            rotation_speed: 0.0,
            grid_z_layers: 1,
            grid_z_size: 0.5,
            form_scale: [2.0, 2.0, 2.0],
            rotation_angles: [0.0, 0.0, 0.0],
            rotation_center: [0.0, 0.0, 0.0],

            sphere_strength: 1.0,
            sphere_center: [0.0, 0.0, 0.0],
            sphere_scale: [1.0, 1.0, 1.0],
            outer_clamp_enabled: true,

            // WayVes sRGB (0.0353, 0.5216, 0.9725) -> linear (0.0027, 0.2345, 0.9387).
            color: [0.0027, 0.2345, 0.9387],
            opacity: 0.30,
            opacity_multiplier: 1.0,
            color_intensity_add_strength: 0.38,
            color_blend_subtract: false,
            anti_alias: 8.5,
            particle_feather: 1.0,
            color_tracking: false,

            glow_size_ratio: 0.0474, // 18 / 380
            glow_size_y_ratio: 0.0,
            glow_intensity: 1.0,
            glow_directions: 16.0,
            glow_quality: 6.0,
            // WayVes glow sRGB (0.0275, 0.0392, 0.6471) -> linear (0.0021, 0.0030, 0.3763).
            glow_color: [0.0021, 0.0030, 0.3763],
            glow_blend_mode: 1,
            glow_brightness_offset: 0.0,
            glow_light_strength: 0.50,
            glow_mix_alpha: 1.0,
            glow_offset_angle: 0.0,
            glow_max_angle: 360.0,
            glow_color_influence: 1.0,
            glow_on_top: false,
            glow_passes: 1,
            glow_mode: 1,

            radius_audio_multiplier: 0.26,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 6.4,
            audio_exponent: 1.02,
            audio_sample_points: default_sample_points(),
            audio_sample_diffs: default_sample_diffs(),

            audio_gravity: 4.2,
            audio_average_frames: 5,
            audio_smooth_factor: 0.025,
            audio_adjacent_samples: 1,
            audio_sample_mode: 0,
            audio_round_formula: 0,
            audio_hybrid_weight: 0.65,
            audio_fft_scale: 1.0,
            audio_fft_cutoff: 0.0,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 3,
            f_scale: 3.8, // 10 * 380 / 1000
            gamma: 1.0,
            min_val: -5.0,
            max_val: 5.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            noise_type: 0,
            constant_noise_multiplier: 0.02,
            affect_opacity: 0.0,
            affect_size: 0.0,
            noise_loop: false,
            noise_loop_frames: 200,
            fractal_dimensions: [1.0, 1.0, 1.0, 1.0],
            radial_displacement: false,
            displace: [0.3884, 0.3358, 0.3753],
            flow: [0.0, 0.38, 0.0, 0.13],
            max_fps: 60,
            visualizer_style: 0,
            color_theme: 0,
            edge_dynamic: true,
            transparent_background: false,
        }
    }

    /// WayVes `advanced-configs/batmobile-wallpaper-extreme/ncs_mic.glsl`
    /// (3D spherical particle cloud with Z-layers, pink neon, and 4 octaves).
    pub fn wayves_mic() -> Self {
        Self {
            grid_type: 1, // Spherical Grid
            particle_density: 0.42,
            particle_size: 1.5,
            sphere_radius_ratio: 0.0,
            sphere_feather: 0.0,
            rotation_speed: 0.06,
            grid_z_layers: 3,
            grid_z_size: 0.45,
            form_scale: [3.0, 3.0, 3.0],
            rotation_angles: [0.0, 0.0, 0.0],
            rotation_center: [0.0, 0.0, 0.0],

            sphere_strength: 1.0,
            sphere_center: [0.0, 0.0, 0.0],
            sphere_scale: [1.0, 1.0, 1.0],
            outer_clamp_enabled: false,

            // sRGB (1.0, 0.302, 0.6275) -> linear (1.0, 0.0742, 0.3515)
            color: [1.0, 0.0742, 0.3515],
            opacity: 0.139,
            opacity_multiplier: 1.0,
            color_intensity_add_strength: 0.90,
            color_blend_subtract: false,
            anti_alias: 6.0,
            particle_feather: 0.60,
            color_tracking: false,

            glow_size_ratio: 0.0184, // 7 / 380
            glow_size_y_ratio: 0.0,
            glow_intensity: 0.90,
            glow_directions: 16.0,
            glow_quality: 6.0,
            // sRGB (0.5412, 0.0, 0.4235) -> linear (0.2542, 0.0, 0.1500)
            glow_color: [0.2542, 0.0, 0.1500],
            glow_blend_mode: 0,
            glow_brightness_offset: 0.50,
            glow_light_strength: 0.92,
            glow_mix_alpha: 0.0,
            glow_offset_angle: 0.0,
            glow_max_angle: 360.0,
            glow_color_influence: 1.0,
            glow_on_top: false,
            glow_passes: 1,
            glow_mode: 1,

            radius_audio_multiplier: 0.0,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 3.0,
            audio_exponent: 1.02,
            audio_sample_points: default_sample_points(),
            audio_sample_diffs: default_sample_diffs(),

            audio_gravity: 4.2,
            audio_average_frames: 5,
            audio_smooth_factor: 0.025,
            audio_adjacent_samples: 1,
            audio_sample_mode: 0,
            audio_round_formula: 0,
            audio_hybrid_weight: 0.65,
            audio_fft_scale: 1.0,
            audio_fft_cutoff: 0.0,

            octave_multiplier: 0.20,
            octave_scale: 2.0,
            complexity: 4,
            f_scale: 6.4,
            gamma: 1.0,
            min_val: -5.0,
            max_val: 5.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            noise_type: 0,
            constant_noise_multiplier: 0.05,
            affect_opacity: 0.0,
            affect_size: 0.0,
            noise_loop: false,
            noise_loop_frames: 200,
            fractal_dimensions: [1.0, 1.0, 1.0, 1.0],
            radial_displacement: false,
            displace: [-0.62, 0.36, -0.62],
            flow: [-0.19, 0.13, 0.19, 0.094],
            max_fps: 60,
            visualizer_style: 0,
            color_theme: 0,
            edge_dynamic: true,
            transparent_background: false,
        }
    }

    /// WayVes `advanced-configs/WayVes Shell/wayves-shell/center-bar/ncs.glsl`
    /// (180-grid center-bar sphere rotated 30 deg on Y axis).
    pub fn wayves_shell() -> Self {
        Self {
            grid_type: 0,
            particle_density: 0.62,
            particle_size: 3.0,
            sphere_radius_ratio: 0.73,
            sphere_feather: 0.50,
            rotation_speed: 0.0,
            grid_z_layers: 1,
            grid_z_size: 0.5,
            form_scale: [2.0, 2.0, 2.0],
            rotation_angles: [0.0, 30.0, 0.0], // rotateY(30)
            rotation_center: [0.0, 0.0, 0.0],

            sphere_strength: 1.0,
            sphere_center: [0.0, 0.0, 0.0],
            sphere_scale: [1.0, 1.0, 1.0],
            outer_clamp_enabled: true,

            color: [0.08, 0.45, 1.0],
            opacity: 0.15,
            opacity_multiplier: 1.0,
            color_intensity_add_strength: 0.40,
            color_blend_subtract: false,
            anti_alias: 4.5,
            particle_feather: 1.0,
            color_tracking: false,

            glow_size_ratio: 0.0474,
            glow_size_y_ratio: 0.0,
            glow_intensity: 0.50,
            glow_directions: 16.0,
            glow_quality: 6.0,
            glow_color: [0.02, 0.1125, 0.25], // core / 4
            glow_blend_mode: 1,
            glow_brightness_offset: 0.0,
            glow_light_strength: 0.50,
            glow_mix_alpha: 1.0,
            glow_offset_angle: 0.0,
            glow_max_angle: 360.0,
            glow_color_influence: 1.0,
            glow_on_top: false,
            glow_passes: 1,
            glow_mode: 1,

            radius_audio_multiplier: 0.15,
            fractal_audio_mixing: 0.50,
            fractal_audio_multiplier: 6.4,
            audio_exponent: 1.02,
            audio_sample_points: default_sample_points(),
            audio_sample_diffs: default_sample_diffs(),

            audio_gravity: 4.2,
            audio_average_frames: 5,
            audio_smooth_factor: 0.025,
            audio_adjacent_samples: 1,
            audio_sample_mode: 0,
            audio_round_formula: 0,
            audio_hybrid_weight: 0.65,
            audio_fft_scale: 1.0,
            audio_fft_cutoff: 0.0,

            octave_multiplier: 0.25,
            octave_scale: 1.0,
            complexity: 3,
            f_scale: 3.8,
            gamma: 1.0,
            min_val: -5.0,
            max_val: 5.0,
            offset: 0.0,
            noise_multiplier: 1.0,
            noise_type: 0,
            constant_noise_multiplier: 0.02,
            affect_opacity: 0.0,
            affect_size: 0.0,
            noise_loop: false,
            noise_loop_frames: 200,
            fractal_dimensions: [1.0, 1.0, 1.0, 1.0],
            radial_displacement: false,
            displace: [0.3884, 0.3358, 0.3753],
            flow: [0.0, 0.38, 0.0, 0.18],
            max_fps: 60,
            visualizer_style: 0,
            color_theme: 0,
            edge_dynamic: true,
            transparent_background: false,
        }
    }

    /// Purple sphere inspired by `NCS_Spectrum_GLava/screenshots/380x380_Purple.png`.
    pub fn glava_purple() -> Self {
        let mut p = Self::classic_blue();
        // sRGB (0.2039, 0.051, 0.4941) lifted cleanly for linear space + crisp violet glow.
        p.color = [0.14, 0.022, 0.65];
        p.glow_color = [0.10, 0.014, 0.48];
        p.opacity = 0.09;
        p.color_intensity_add_strength = 0.22;
        p.glow_intensity = 0.72;
        p.visualizer_style = 0;
        p
    }

    /// Crimson sphere inspired by `NCS_Spectrum_GLava/ncs.glsl` (`vec3(1.0, 0.0, 0.298)`).
    pub fn glava_crimson() -> Self {
        let mut p = Self::classic_blue();
        p.color = [1.0, 0.012, 0.095];
        p.glow_color = [0.68, 0.008, 0.065];
        p.opacity = 0.18;
        p.color_intensity_add_strength = 0.24;
        p.glow_intensity = 0.68;
        p.visualizer_style = 0;
        p
    }

    /// Mobile-tuned Android Neon showcase style: crisp electric cyan/blue sphere + Fluid Edge.
    pub fn android_style() -> Self {
        let mut p = Self::fluid_edge();
        p.particle_density = 0.64;
        p.particle_size = 2.8;
        p.sphere_radius_ratio = 0.78;
        p.color = [0.008, 0.42, 1.0];
        p.glow_color = [0.004, 0.16, 0.90];
        p.opacity = 0.22;
        p.color_intensity_add_strength = 0.34;
        p.glow_size_ratio = 0.032;
        p.glow_intensity = 0.95;
        p.glow_directions = 10.0;
        p.glow_quality = 3.0;
        p.complexity = 2;
        p.f_scale = 4.0;
        p.displace = [0.34, 0.30, 0.36];
        p.flow = [0.0, 0.20, 0.0, 0.14];
        p.radius_audio_multiplier = 0.16;
        p.outer_clamp_enabled = true;
        p.max_fps = 60;
        p.visualizer_style = 2;
        p
    }

    /// High-density desktop showcase preset with real color tracking and wide glow.
    pub fn ultra_sphere() -> Self {
        let mut p = Self::wayves_default();
        p.particle_density = 1.05;
        p.particle_size = 3.0;
        p.sphere_radius_ratio = 0.76;
        p.color = [0.012, 0.36, 1.0];
        p.glow_color = [0.04, 0.14, 1.0];
        p.opacity = 0.20;
        p.color_intensity_add_strength = 0.36;
        p.color_tracking = true;
        p.glow_size_ratio = 0.042;
        p.glow_intensity = 1.15;
        p.glow_directions = 16.0;
        p.glow_quality = 6.0;
        p.glow_mode = 0;
        p.glow_light_strength = 0.92;
        p.glow_brightness_offset = 0.5;
        p.outer_clamp_enabled = true;
        p.f_scale = 4.6;
        p.complexity = 3;
        p.rotation_speed = 0.08;
        p.displace = [0.36, 0.32, 0.40];
        p.flow = [0.04, 0.24, 0.02, 0.16];
        p.visualizer_style = 2;
        p
    }

    /// Ultra-low-cost single-pass NCS-style visualizer preset for budget phones and laptops.
    pub fn low_end_ncs() -> Self {
        let mut p = Self::fluid_edge();
        p.particle_density = 0.50;
        p.particle_size = 2.2;
        p.sphere_radius_ratio = 0.78;
        p.sphere_feather = 0.44;
        p.rotation_speed = 0.08;
        p.color = [0.014, 0.40, 1.0];
        p.opacity = 0.28;
        p.color_intensity_add_strength = 0.42;
        p.anti_alias = 5.0;
        p.particle_feather = 0.85;
        p.glow_size_ratio = 0.024;
        p.glow_intensity = 1.15;
        p.glow_directions = 8.0;
        p.glow_quality = 2.0;
        p.glow_color = [0.008, 0.26, 1.0];
        p.glow_light_strength = 0.55;
        p.glow_brightness_offset = 0.0;
        p.radius_audio_multiplier = 0.14;
        p.fractal_audio_mixing = 0.50;
        p.fractal_audio_multiplier = 1.85;
        p.complexity = 2;
        p.f_scale = 1.35;
        p.min_val = -1.8;
        p.max_val = 1.8;
        p.constant_noise_multiplier = 0.0;
        p.displace = [0.34, 0.30, 0.36];
        p.flow = [0.0, 0.18, 0.0, 0.20];
        p.max_fps = 60;
        p.visualizer_style = 3;
        p
    }

    /// Dedicated iridescent holographic orbital ring preset (`shaders/prism_ring.wgsl`).
    pub fn prism_ring() -> Self {
        let mut p = Self::fluid_edge();
        p.particle_density = 1.0;
        p.particle_size = 2.6;
        p.sphere_radius_ratio = 0.72;
        p.sphere_feather = 0.65;
        p.rotation_speed = 0.34;
        p.color = [0.025, 0.76, 1.0];
        p.glow_color = [0.78, 0.075, 0.96];
        p.opacity = 0.28;
        p.glow_size_ratio = 0.032;
        p.glow_intensity = 1.08;
        p.color_tracking = false; // false = iridescent hologram, true = custom duo-tone tint
        p.radius_audio_multiplier = 0.14;
        p.fractal_audio_multiplier = 2.2;
        p.outer_clamp_enabled = true;
        p.edge_dynamic = true;
        p.max_fps = 60;
        p.visualizer_style = 5;
        p
    }

    /// Music-reactive Eulerian Navier-Stokes fluid simulation preset (`shaders/fluid.wgsl`).
    pub fn fluid_sim() -> Self {
        let mut p = Self::fluid_edge();
        p.color = [0.025, 0.64, 1.0];
        p.glow_color = [0.78, 0.065, 0.94];
        p.opacity = 0.42;
        p.glow_intensity = 1.05;
        p.glow_size_ratio = 0.030;
        p.glow_mix_alpha = 1.0;
        p.sphere_feather = 0.55;
        p.noise_multiplier = 1.25;
        p.fractal_audio_multiplier = 3.2;
        p.flow = [0.0, 0.18, 0.0, 0.24];
        p.color_tracking = true; // true = iridescent harmonic cycling across emitters
        p.edge_dynamic = true;
        p.transparent_background = false;
        p.max_fps = 60;
        p.visualizer_style = 7;
        p
    }

    /// Returns clamped particle grid side length (e.g. N x N particles).
    pub fn grid_side(&self, width: u32, height: u32) -> u32 {
        let min_dim = width.min(height).max(96) as f32;
        let scaled = (min_dim * 0.52 * self.particle_density).round() as u32;
        scaled.clamp(64, 512)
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
        let packed_flags = (if self.outer_clamp_enabled { 1u32 } else { 0u32 })
            | (if self.color_blend_subtract { 2u32 } else { 0u32 })
            | (if self.glow_on_top { 4u32 } else { 0u32 })
            | (if self.glow_mode != 0 { 8u32 } else { 0u32 })
            | (if self.edge_dynamic { 16u32 } else { 0u32 })
            | (if self.transparent_background { 32u32 } else { 0u32 });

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
            form_scale: [
                self.form_scale[0].max(0.25),
                self.form_scale[1].max(0.25),
                self.form_scale[2].max(0.25),
                self.grid_z_size.max(0.01),
            ],
            rotation_angles: [
                self.rotation_angles[0],
                self.rotation_angles[1],
                self.rotation_angles[2],
                self.opacity_multiplier.max(0.0),
            ],
            rotation_center: [
                self.rotation_center[0],
                self.rotation_center[1],
                self.rotation_center[2],
                self.sphere_strength,
            ],
            sphere_center: [
                self.sphere_center[0],
                self.sphere_center[1],
                self.sphere_center[2],
                self.constant_noise_multiplier,
            ],
            sphere_scale: [
                self.sphere_scale[0],
                self.sphere_scale[1],
                self.sphere_scale[2],
                self.affect_opacity,
            ],
            fractal_dims: [
                self.fractal_dimensions[0].max(0.05),
                self.fractal_dimensions[1].max(0.05),
                self.fractal_dimensions[2].max(0.05),
                self.fractal_dimensions[3].max(0.05),
            ],
            fractal_fx: [
                self.affect_size,
                if self.noise_type != 0 { 1.0 } else { 0.0 },
                self.noise_loop_frames.max(1) as f32,
                if self.noise_loop { 1.0 } else { 0.0 },
            ],
            glow_adv: [
                if self.glow_size_y_ratio > 0.0 {
                    self.glow_size_y_ratio
                } else {
                    self.glow_size_ratio
                },
                self.glow_offset_angle,
                self.glow_max_angle.clamp(1.0, 360.0),
                self.glow_color_influence.clamp(0.0, 1.0),
            ],
            counts: [
                grid_side,
                self.grid_type.min(2),
                self.complexity.clamp(1, 6),
                self.glow_blend_mode.min(1),
            ],
            flags: [
                if self.color_tracking { 1 } else { 0 },
                self.visualizer_style.min(8),
                self.color_theme.min(1),
                packed_flags,
            ],
            extra_u: [
                self.grid_z_layers.clamp(1, 8),
                self.glow_passes.clamp(1, 3),
                0,
                0,
            ],
        }
    }
}

/// Computes both WayVes `audio.bass` (from `sample_points[0]` / `sample_diffs[0]`)
/// and the 8-band sorted fractal audio response (`sample_points[1..9]` / `sample_diffs[1..9]`)
/// matching `NCS_Spectrum_GLava` and `WayVes`'s `setAudio()` sorting network.
pub fn compute_wayves_audio_ex(
    spectrum: &[f32],
    fallback_bass: f32,
    mixing: f32,
    exponent: f32,
    sample_points: &[f32; 9],
    sample_diffs: &[f32; 9],
) -> (f32, f32) {
    if spectrum.is_empty() {
        return (fallback_bass, 0.0);
    }
    let last = spectrum.len() - 1;
    let sample = |norm: f32| -> f32 {
        let idx = ((norm.clamp(0.0, 1.0)) * last as f32).round() as usize;
        spectrum[idx.min(last)].clamp(0.0, 1.0)
    };
    let audio_radius = sample(sample_points[0]).max(sample(sample_points[0] + sample_diffs[0]));
    let fractal = compute_glava_fractal_audio_ex(spectrum, mixing, exponent, sample_points, sample_diffs);
    (audio_radius, fractal)
}

/// Computes the 8-band sorted fractal audio response matching `NCS_Spectrum_GLava` and
/// `WayVes`'s `setAudio()` sorting network once per frame on CPU.
pub fn compute_glava_fractal_audio_ex(
    spectrum: &[f32],
    mixing: f32,
    exponent: f32,
    sample_points: &[f32; 9],
    sample_diffs: &[f32; 9],
) -> f32 {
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
        let p = sample_points[i + 1];
        let d = sample_diffs[i + 1];
        *slot = sample(p).max(sample(p + d));
    }
    bands.sort_by(|a, b| a.total_cmp(b));

    let low_pair = bands[0] * bands[1];
    let high_pair = bands[6] * bands[7];
    let exp_f = exponent.clamp(0.25, 4.0);
    let term_a = {
        let base = high_pair - low_pair;
        base + (high_pair - base) * bands[5]
    };
    let term_b = {
        let delta =
            (bands[7] - bands[0]) + ((bands[6] - bands[3]) - (bands[7] - bands[0])) * high_pair;
        let base = bands[6] * delta - low_pair.max(0.0).powf(exp_f);
        base + (high_pair - base) * (bands[5] * bands[4])
    };
    let m = mixing.clamp(0.0, 1.0);
    let sorted_mix = term_a + (term_b - term_a) * m;
    // Match exact GLava / WayVes setAudio() dynamic contrast without flattening via mean offset.
    sorted_mix.clamp(0.0, 1.8)
}

/// Backward-compatible wrapper using default GLava/WayVes 9-point sampling.
pub fn compute_glava_fractal_audio(spectrum: &[f32], mixing: f32) -> f32 {
    compute_glava_fractal_audio_ex(
        spectrum,
        mixing,
        1.02,
        &default_sample_points(),
        &default_sample_diffs(),
    )
}

/// GPU-ready, 16-byte-aligned uniform buffer mirroring `Uniforms` in `shaders/ncs.wgsl`
/// and `shaders/ncs_lite.wgsl` (368 bytes total).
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
    pub form_scale: [f32; 4],
    pub rotation_angles: [f32; 4],
    pub rotation_center: [f32; 4],
    pub sphere_center: [f32; 4],
    pub sphere_scale: [f32; 4],
    pub fractal_dims: [f32; 4],
    pub fractal_fx: [f32; 4],
    pub glow_adv: [f32; 4],
    pub counts: [u32; 4],
    pub flags: [u32; 4],
    pub extra_u: [u32; 4],
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn uniform_buffer_size_is_16_byte_aligned() {
        assert_eq!(std::mem::size_of::<NcsUniforms>(), 368);
        assert_eq!(std::mem::size_of::<NcsUniforms>() % 16, 0);
    }

    #[test]
    fn default_preset_is_fluid_edge_and_scales_cleanly() {
        let params = NcsParams::default();
        assert_eq!(
            PresetId::FluidEdge.to_params().particle_density,
            params.particle_density
        );
        let small = params.grid_side(380, 380);
        let wide = params.grid_side(1920, 380);
        assert_eq!(
            small, wide,
            "grid_side must stay bounded by min(width, height)"
        );
    }

    #[test]
    fn all_presets_round_trip_json() {
        for preset in [
            PresetId::FluidEdge,
            PresetId::ClassicBlue,
            PresetId::WayvesDefault,
            PresetId::WayvesMic,
            PresetId::WayvesShell,
            PresetId::GlavaPurple,
            PresetId::GlavaCrimson,
            PresetId::AndroidStyle,
            PresetId::UltraSphere,
            PresetId::LowEndNcs,
            PresetId::PrismRing,
            PresetId::FluidSim,
        ] {
            let params = preset.to_params();
            let json = serde_json::to_string(&params).expect("serialize preset");
            let decoded: NcsParams = serde_json::from_str(&json).expect("deserialize preset");
            assert_eq!(params.grid_type, decoded.grid_type);
            assert_eq!(params.complexity, decoded.complexity);
            assert_eq!(params.color_theme, decoded.color_theme);
            assert_eq!(params.visualizer_style, decoded.visualizer_style);
            assert_eq!(params.glow_passes, decoded.glow_passes);
            assert_eq!(params.grid_z_layers, decoded.grid_z_layers);
            assert_eq!(params.audio_sample_points, decoded.audio_sample_points);
        }
        assert_eq!(PresetId::LowEndNcs.to_params().visualizer_style, 3);
        assert_eq!(PresetId::FluidSim.to_params().visualizer_style, 7);
        assert_eq!(PresetId::WayvesMic.to_params().grid_type, 1);
        assert_eq!(PresetId::WayvesMic.to_params().grid_z_layers, 3);
        assert_eq!(PresetId::WayvesShell.to_params().rotation_angles[1], 30.0);
    }

    #[test]
    fn legacy_json_without_new_fields_deserializes_with_defaults() {
        let legacy_json = r#"{
            "grid_type": 0,
            "particle_density": 0.78,
            "particle_size": 2.5,
            "sphere_radius_ratio": 0.74,
            "sphere_feather": 0.44,
            "rotation_speed": 0.12,
            "color": [0.012, 0.36, 1.0],
            "opacity": 0.22,
            "color_intensity_add_strength": 0.42,
            "anti_alias": 5.5,
            "particle_feather": 0.90,
            "color_tracking": false,
            "glow_size_ratio": 0.028,
            "glow_intensity": 1.25,
            "glow_directions": 12.0,
            "glow_quality": 4.0,
            "glow_color": [0.008, 0.26, 1.0],
            "glow_blend_mode": 1,
            "glow_brightness_offset": 0.0,
            "glow_light_strength": 0.56,
            "glow_mix_alpha": 1.0,
            "radius_audio_multiplier": 0.16,
            "fractal_audio_mixing": 0.52,
            "fractal_audio_multiplier": 1.85,
            "octave_multiplier": 0.26,
            "octave_scale": 1.0,
            "complexity": 2,
            "f_scale": 1.35,
            "gamma": 1.0,
            "min_val": -1.8,
            "max_val": 1.8,
            "offset": 0.0,
            "noise_multiplier": 1.0,
            "radial_displacement": false,
            "displace": [0.36, 0.32, 0.44],
            "flow": [0.0, 0.18, 0.0, 0.16]
        }"#;
        let p: NcsParams = serde_json::from_str(legacy_json).expect("legacy deserialize");
        assert_eq!(p.form_scale, [2.0, 2.0, 2.0]);
        assert_eq!(p.glow_max_angle, 360.0);
        assert_eq!(p.glow_passes, 1);
        assert_eq!(p.grid_z_layers, 1);
        assert_eq!(p.audio_average_frames, 5);
        assert_eq!(p.max_fps, 60);
        assert_eq!(p.color_theme, 0);
        assert!(!p.transparent_background);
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
        // Flat uniform spectrum cancels out cleanly in GLava/WayVes sorting network.
        assert!(
            quiet_val <= 0.01 && val > 0.10 && val <= 1.8,
            "unexpected fractal audio: quiet={quiet_val}, loud={val}"
        );
        assert_eq!(compute_glava_fractal_audio(&[], 0.5), 0.0);
    }

    #[test]
    fn packed_flags_and_color_theme_map_correctly() {
        let mut p = NcsParams::fluid_edge();
        p.color_theme = 1;
        p.outer_clamp_enabled = true;
        p.color_blend_subtract = false;
        p.glow_on_top = true;
        p.glow_mode = 1;
        p.transparent_background = true;
        p.visualizer_style = 99;
        let u = p.to_uniforms(640, 360, 0.0, 0.0, 0.0, 0.0, 0.0);
        assert_eq!(u.flags[1], 8);
        assert_eq!(u.flags[2], 1);
        assert_eq!(u.flags[3], 1 | 4 | 8 | 16 | 32);
        p.edge_dynamic = false;
        p.transparent_background = false;
        let u2 = p.to_uniforms(640, 360, 0.0, 0.0, 0.0, 0.0, 0.0);
        assert_eq!(u2.flags[3], 1 | 4 | 8);
    }

    #[test]
    fn wayves_audio_point0_controls_bass_radius() {
        let mut spec = [0.0f32; 64];
        spec[50] = 0.95; // high band
        let mut pts = default_sample_points();
        let diffs = [0.02f32; 9];
        pts[0] = 0.05; // low band (silent)
        let (bass_low, _) = compute_wayves_audio_ex(&spec, 0.0, 0.5, 1.02, &pts, &diffs);
        pts[0] = 50.0 / 63.0; // high band (loud)
        let (bass_high, _) = compute_wayves_audio_ex(&spec, 0.0, 0.5, 1.02, &pts, &diffs);
        assert!(bass_low < 0.05, "expected near-zero bass when point0 is silent, got {bass_low}");
        assert!(bass_high > 0.9, "expected high bass when point0 targets bin 50, got {bass_high}");
    }
}
