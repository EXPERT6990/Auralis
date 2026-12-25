package dev.auralis.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PresetId(val displayName: String) {
    @SerialName("fluid_edge")
    FLUID_EDGE("Fluid Edge"),

    @SerialName("low_end_ncs")
    LOW_END_NCS("NCS Lite"),

    @SerialName("prism_ring")
    PRISM_RING("Prism Ring"),

    @SerialName("fluid_sim")
    FLUID_SIM("Fluid Sim");

    fun toParams(): NcsParams = when (this) {
        FLUID_EDGE -> NcsParams.fluidEdge()
        LOW_END_NCS -> NcsParams.lowEndNcs()
        PRISM_RING -> NcsParams.prismRing()
        FLUID_SIM -> NcsParams.fluidSim()
    }
}

@Serializable
enum class VisualizerMode {
    @SerialName("ncs")
    NCS,

    @SerialName("fluid")
    FLUID,
}

/**
 * Mirrors `visualizer-core/src/params.rs` with identical snake_case JSON keys so
 * presets round-trip seamlessly between Kotlin and Rust.
 * All spatial sizes are ratios of `min(viewport.x, viewport.y) * 0.5`.
 * Colors are linear-space RGB (swapchain is sRGB).
 */
@Serializable
data class NcsParams(
    // 1. Base form & particle density
    @SerialName("grid_type") val gridType: Int = 0,
    @SerialName("particle_density") val particleDensity: Float = 0.72f,
    @SerialName("particle_size") val particleSize: Float = 3.0f,
    @SerialName("sphere_radius_ratio") val sphereRadiusRatio: Float = 0.7236f,
    @SerialName("sphere_feather") val sphereFeather: Float = 0.48f,
    @SerialName("rotation_speed") val rotationSpeed: Float = 0.0f,
    @SerialName("grid_z_layers") val gridZLayers: Int = 1,
    @SerialName("grid_z_size") val gridZSize: Float = 0.5f,
    @SerialName("form_scale") val formScale: List<Float> = listOf(2.0f, 2.0f, 2.0f),
    @SerialName("rotation_angles") val rotationAngles: List<Float> = listOf(0.0f, 0.0f, 0.0f),
    @SerialName("rotation_center") val rotationCenter: List<Float> = listOf(0.0f, 0.0f, 0.0f),

    // 2. Sphere controls
    @SerialName("sphere_strength") val sphereStrength: Float = 1.0f,
    @SerialName("sphere_center") val sphereCenter: List<Float> = listOf(0.0f, 0.0f, 0.0f),
    @SerialName("sphere_scale") val sphereScale: List<Float> = listOf(1.0f, 1.0f, 1.0f),
    @SerialName("outer_clamp_enabled") val outerClampEnabled: Boolean = true,

    // 3. Particle color & blending
    val color: List<Float> = listOf(0.0027f, 0.2345f, 0.9387f),
    val opacity: Float = 0.20f,
    @SerialName("opacity_multiplier") val opacityMultiplier: Float = 1.0f,
    @SerialName("color_intensity_add_strength") val colorIntensityAddStrength: Float = 0.32f,
    @SerialName("color_blend_subtract") val colorBlendSubtract: Boolean = true,
    @SerialName("anti_alias") val antiAlias: Float = 6.5f,
    @SerialName("particle_feather") val particleFeather: Float = 1.0f,
    @SerialName("color_tracking") val colorTracking: Boolean = false,

    // 4. Glow post-process
    @SerialName("glow_size_ratio") val glowSizeRatio: Float = 0.036f,
    @SerialName("glow_size_y_ratio") val glowSizeYRatio: Float = 0.0f,
    @SerialName("glow_intensity") val glowIntensity: Float = 0.95f,
    @SerialName("glow_directions") val glowDirections: Float = 12.0f,
    @SerialName("glow_quality") val glowQuality: Float = 4.0f,
    @SerialName("glow_color") val glowColor: List<Float> = listOf(0.0021f, 0.045f, 0.72f),
    /** 0 = Additive, 1 = Overlay. */
    @SerialName("glow_blend_mode") val glowBlendMode: Int = 0,
    @SerialName("glow_brightness_offset") val glowBrightnessOffset: Float = 0.5f,
    @SerialName("glow_light_strength") val glowLightStrength: Float = 0.92f,
    @SerialName("glow_mix_alpha") val glowMixAlpha: Float = 1.0f,
    @SerialName("glow_offset_angle") val glowOffsetAngle: Float = 0.0f,
    @SerialName("glow_max_angle") val glowMaxAngle: Float = 360.0f,
    @SerialName("glow_color_influence") val glowColorInfluence: Float = 1.0f,
    @SerialName("glow_on_top") val glowOnTop: Boolean = false,
    @SerialName("glow_passes") val glowPasses: Int = 1,
    @SerialName("glow_mode") val glowMode: Int = 0,

    // 5. Audio reactivity (shader)
    @SerialName("radius_audio_multiplier") val radiusAudioMultiplier: Float = 0.14f,
    @SerialName("fractal_audio_mixing") val fractalAudioMixing: Float = 0.50f,
    @SerialName("fractal_audio_multiplier") val fractalAudioMultiplier: Float = 6.0f,
    @SerialName("audio_exponent") val audioExponent: Float = 1.02f,
    @SerialName("audio_sample_points") val audioSamplePoints: List<Float> = DEFAULT_SAMPLE_POINTS,
    @SerialName("audio_sample_diffs") val audioSampleDiffs: List<Float> = DEFAULT_SAMPLE_DIFFS,

    // 6. Audio DSP
    @SerialName("audio_gravity") val audioGravity: Float = 4.2f,
    @SerialName("audio_average_frames") val audioAverageFrames: Int = 5,
    @SerialName("audio_smooth_factor") val audioSmoothFactor: Float = 0.025f,
    @SerialName("audio_adjacent_samples") val audioAdjacentSamples: Int = 1,
    @SerialName("audio_sample_mode") val audioSampleMode: Int = 0,
    @SerialName("audio_round_formula") val audioRoundFormula: Int = 0,
    @SerialName("audio_hybrid_weight") val audioHybridWeight: Float = 0.65f,
    @SerialName("audio_fft_scale") val audioFftScale: Float = 1.0f,
    @SerialName("audio_fft_cutoff") val audioFftCutoff: Float = 0.0f,

    // 7. Wave field & flow
    @SerialName("octave_multiplier") val octaveMultiplier: Float = 0.25f,
    @SerialName("octave_scale") val octaveScale: Float = 1.0f,
    val complexity: Int = 3,
    @SerialName("f_scale") val fScale: Float = 4.2f,
    val gamma: Float = 1.0f,
    @SerialName("min_val") val minVal: Float = -5.0f,
    @SerialName("max_val") val maxVal: Float = 5.0f,
    val offset: Float = 0.0f,
    @SerialName("noise_multiplier") val noiseMultiplier: Float = 1.0f,
    @SerialName("noise_type") val noiseType: Int = 0,
    @SerialName("constant_noise_multiplier") val constantNoiseMultiplier: Float = 0.03f,
    @SerialName("affect_opacity") val affectOpacity: Float = 0.0f,
    @SerialName("affect_size") val affectSize: Float = 0.0f,
    @SerialName("noise_loop") val noiseLoop: Boolean = false,
    @SerialName("noise_loop_frames") val noiseLoopFrames: Int = 200,
    @SerialName("fractal_dimensions") val fractalDimensions: List<Float> = listOf(1.0f, 1.0f, 1.0f, 1.0f),
    @SerialName("radial_displacement") val radialDisplacement: Boolean = false,
    val displace: List<Float> = listOf(0.32f, 0.28f, 0.34f),
    val flow: List<Float> = listOf(0.0f, 0.18f, 0.0f, 0.12f),

    // 8. Runtime performance & visualizer style
    @SerialName("max_fps") val maxFps: Int = 60,
    /**
     * 1 = Fluid Edge, 3 = NCS Lite (single-pass), 4 = NCS Lite + Fluid Edge,
     * 5 = Prism Ring, 6 = Prism + Fluid Edge,
     * 7 = Fluid Sim (Navier-Stokes), 8 = Fluid Sim + Fluid Edge.
     * Legacy styles 0/2 automatically map to 3/4.
     */
    @SerialName("visualizer_style") val visualizerStyle: Int = 4,
    /** 0 = Custom / Default, 1 = Google Theme (dynamic rainbow palette). */
    @SerialName("color_theme") val colorTheme: Int = 0,
    /** When true, Fluid Edge smoothly rotates an asymmetric n-band FFT wave around the perimeter. */
    @SerialName("edge_dynamic") val edgeDynamic: Boolean = true,
    /** When true, shaders output premultiplied alpha so custom backgrounds show directly underneath. */
    @SerialName("transparent_background") val transparentBackground: Boolean = false,
) {
    /**
     * Normalizes imported or untrusted presets so fixed-size Rust arrays
     * and finite scalar ranges always deserialize and render safely across Kotlin and Rust.
     */
    fun sanitized(): NcsParams {
        fun cleanFloat(value: Float, fallback: Float, min: Float, max: Float): Float =
            if (value.isFinite()) value.coerceIn(min, max) else fallback

        fun cleanList(
            values: List<Float>,
            defaults: List<Float>,
            min: Float,
            max: Float,
        ): List<Float> = defaults.mapIndexed { idx, fallback ->
            cleanFloat(values.getOrElse(idx) { fallback }, fallback, min, max)
        }

        val d = Companion.fluidEdge()
        val mn = cleanFloat(minVal, d.minVal, -10.0f, 10.0f)
        val mx = cleanFloat(maxVal, d.maxVal, -10.0f, 10.0f).coerceAtLeast(mn)
        return copy(
            gridType = gridType.coerceIn(0, 2),
            particleDensity = cleanFloat(particleDensity, d.particleDensity, 0.1f, 3.0f),
            particleSize = cleanFloat(particleSize, d.particleSize, 0.5f, 10.0f),
            sphereRadiusRatio = cleanFloat(sphereRadiusRatio, d.sphereRadiusRatio, 0.0f, 1.5f),
            sphereFeather = cleanFloat(sphereFeather, d.sphereFeather, 0.0f, 1.0f),
            rotationSpeed = cleanFloat(rotationSpeed, d.rotationSpeed, -4.0f, 4.0f),
            gridZLayers = gridZLayers.coerceIn(1, 8),
            gridZSize = cleanFloat(gridZSize, d.gridZSize, 0.01f, 3.0f),
            formScale = cleanList(formScale, d.formScale, 0.25f, 6.0f),
            rotationAngles = cleanList(rotationAngles, d.rotationAngles, -180.0f, 180.0f),
            rotationCenter = cleanList(rotationCenter, d.rotationCenter, -1.5f, 1.5f),
            sphereStrength = cleanFloat(sphereStrength, d.sphereStrength, -2.0f, 3.0f),
            sphereCenter = cleanList(sphereCenter, d.sphereCenter, -1.5f, 1.5f),
            sphereScale = cleanList(sphereScale, d.sphereScale, -2.0f, 3.0f),
            color = cleanList(color, d.color, 0.0f, 1.0f),
            opacity = cleanFloat(opacity, d.opacity, 0.01f, 0.99f),
            opacityMultiplier = cleanFloat(opacityMultiplier, d.opacityMultiplier, 0.0f, 4.0f),
            colorIntensityAddStrength = cleanFloat(colorIntensityAddStrength, d.colorIntensityAddStrength, 0.0f, 2.0f),
            antiAlias = cleanFloat(antiAlias, d.antiAlias, 0.1f, 20.0f),
            particleFeather = cleanFloat(particleFeather, d.particleFeather, 0.0f, 3.0f),
            glowSizeRatio = cleanFloat(glowSizeRatio, d.glowSizeRatio, 0.0f, 0.20f),
            glowSizeYRatio = cleanFloat(glowSizeYRatio, d.glowSizeYRatio, 0.0f, 0.20f),
            glowIntensity = cleanFloat(glowIntensity, d.glowIntensity, 0.0f, 4.0f),
            glowDirections = cleanFloat(glowDirections, d.glowDirections, 4.0f, 32.0f),
            glowQuality = cleanFloat(glowQuality, d.glowQuality, 1.0f, 10.0f),
            glowColor = cleanList(glowColor, d.glowColor, 0.0f, 1.0f),
            glowBlendMode = glowBlendMode.coerceIn(0, 1),
            glowBrightnessOffset = cleanFloat(glowBrightnessOffset, d.glowBrightnessOffset, 0.0f, 2.0f),
            glowLightStrength = cleanFloat(glowLightStrength, d.glowLightStrength, 0.0f, 2.0f),
            glowMixAlpha = cleanFloat(glowMixAlpha, d.glowMixAlpha, 0.0f, 1.0f),
            glowOffsetAngle = cleanFloat(glowOffsetAngle, d.glowOffsetAngle, 0.0f, 360.0f),
            glowMaxAngle = cleanFloat(glowMaxAngle, d.glowMaxAngle, 1.0f, 360.0f),
            glowColorInfluence = cleanFloat(glowColorInfluence, d.glowColorInfluence, 0.0f, 1.0f),
            glowPasses = glowPasses.coerceIn(1, 3),
            glowMode = glowMode.coerceIn(0, 1),
            radiusAudioMultiplier = cleanFloat(radiusAudioMultiplier, d.radiusAudioMultiplier, 0.0f, 1.5f),
            fractalAudioMixing = cleanFloat(fractalAudioMixing, d.fractalAudioMixing, 0.0f, 1.0f),
            fractalAudioMultiplier = cleanFloat(fractalAudioMultiplier, d.fractalAudioMultiplier, 0.0f, 16.0f),
            audioExponent = cleanFloat(audioExponent, d.audioExponent, 0.25f, 4.0f),
            audioSamplePoints = cleanList(audioSamplePoints, DEFAULT_SAMPLE_POINTS, 0.0f, 1.0f),
            audioSampleDiffs = cleanList(audioSampleDiffs, DEFAULT_SAMPLE_DIFFS, 0.0f, 0.5f),
            audioGravity = cleanFloat(audioGravity, d.audioGravity, 0.2f, 20.0f),
            audioAverageFrames = audioAverageFrames.coerceIn(1, 16),
            audioSmoothFactor = cleanFloat(audioSmoothFactor, d.audioSmoothFactor, 0.0f, 1.0f),
            audioAdjacentSamples = audioAdjacentSamples.coerceIn(0, 8),
            audioSampleMode = audioSampleMode.coerceIn(0, 2),
            audioRoundFormula = audioRoundFormula.coerceIn(0, 2),
            audioHybridWeight = cleanFloat(audioHybridWeight, d.audioHybridWeight, 0.0f, 1.0f),
            audioFftScale = cleanFloat(audioFftScale, d.audioFftScale, 0.1f, 4.0f),
            audioFftCutoff = cleanFloat(audioFftCutoff, d.audioFftCutoff, 0.0f, 0.45f),
            octaveMultiplier = cleanFloat(octaveMultiplier, d.octaveMultiplier, 0.01f, 0.95f),
            octaveScale = cleanFloat(octaveScale, d.octaveScale, 0.25f, 3.0f),
            complexity = complexity.coerceIn(1, 6),
            fScale = cleanFloat(fScale, d.fScale, 0.2f, 24.0f),
            gamma = cleanFloat(gamma, d.gamma, 0.15f, 4.0f),
            minVal = mn,
            maxVal = mx,
            offset = cleanFloat(offset, d.offset, -3.0f, 3.0f),
            noiseMultiplier = cleanFloat(noiseMultiplier, d.noiseMultiplier, 0.0f, 4.0f),
            noiseType = noiseType.coerceIn(0, 1),
            constantNoiseMultiplier = cleanFloat(constantNoiseMultiplier, d.constantNoiseMultiplier, 0.0f, 1.5f),
            affectOpacity = cleanFloat(affectOpacity, d.affectOpacity, -2.0f, 2.0f),
            affectSize = cleanFloat(affectSize, d.affectSize, -4.0f, 4.0f),
            noiseLoopFrames = noiseLoopFrames.coerceIn(30, 1200),
            fractalDimensions = cleanList(fractalDimensions, d.fractalDimensions, 0.05f, 10.0f),
            displace = cleanList(displace, d.displace, -2.0f, 2.0f),
            flow = cleanList(flow, d.flow, -3.0f, 3.0f),
            maxFps = if (maxFps <= 0) 0 else maxFps.coerceIn(15, 240),
            visualizerStyle = when (visualizerStyle) {
                0 -> 3
                2 -> 4
                else -> visualizerStyle.coerceIn(1, 8)
            },
            colorTheme = colorTheme.coerceIn(0, 1),
            edgeDynamic = edgeDynamic,
            transparentBackground = transparentBackground,
        )
    }

    companion object {
        val DEFAULT_SAMPLE_POINTS: List<Float> = listOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f)
        val DEFAULT_SAMPLE_DIFFS: List<Float> = List(9) { 0.05f }

        fun fluidEdge(): NcsParams = NcsParams()

        fun lowEndNcs(): NcsParams = fluidEdge().copy(
            particleDensity = 0.50f,
            particleSize = 2.2f,
            sphereRadiusRatio = 0.78f,
            sphereFeather = 0.44f,
            rotationSpeed = 0.08f,
            color = listOf(0.014f, 0.40f, 1.0f),
            opacity = 0.28f,
            colorIntensityAddStrength = 0.42f,
            antiAlias = 5.0f,
            particleFeather = 0.85f,
            glowSizeRatio = 0.024f,
            glowIntensity = 1.15f,
            glowDirections = 8.0f,
            glowQuality = 2.0f,
            glowColor = listOf(0.008f, 0.26f, 1.0f),
            glowLightStrength = 0.55f,
            glowBrightnessOffset = 0.0f,
            radiusAudioMultiplier = 0.14f,
            fractalAudioMixing = 0.50f,
            fractalAudioMultiplier = 1.85f,
            complexity = 2,
            fScale = 1.35f,
            minVal = -1.8f,
            maxVal = 1.8f,
            constantNoiseMultiplier = 0.0f,
            displace = listOf(0.34f, 0.30f, 0.36f),
            flow = listOf(0.0f, 0.18f, 0.0f, 0.20f),
            maxFps = 60,
            visualizerStyle = 3,
        )

        fun prismRing(): NcsParams = fluidEdge().copy(
            particleDensity = 1.0f,
            particleSize = 2.6f,
            sphereRadiusRatio = 0.72f,
            sphereFeather = 0.65f,
            rotationSpeed = 0.34f,
            color = listOf(0.025f, 0.76f, 1.0f),
            glowColor = listOf(0.78f, 0.075f, 0.96f),
            opacity = 0.28f,
            glowSizeRatio = 0.032f,
            glowIntensity = 1.08f,
            colorTracking = false,
            radiusAudioMultiplier = 0.14f,
            fractalAudioMultiplier = 2.2f,
            outerClampEnabled = true,
            edgeDynamic = true,
            maxFps = 60,
            visualizerStyle = 5,
        )

        fun fluidSim(): NcsParams = fluidEdge().copy(
            color = listOf(0.025f, 0.64f, 1.0f),
            glowColor = listOf(0.78f, 0.065f, 0.94f),
            opacity = 0.42f,
            glowIntensity = 1.05f,
            glowSizeRatio = 0.030f,
            glowMixAlpha = 1.0f,
            sphereFeather = 0.55f,
            noiseMultiplier = 1.25f,
            fractalAudioMultiplier = 3.2f,
            flow = listOf(0.0f, 0.18f, 0.0f, 0.24f),
            colorTracking = true,
            edgeDynamic = true,
            transparentBackground = false,
            maxFps = 60,
            visualizerStyle = 7,
        )
    }
}
