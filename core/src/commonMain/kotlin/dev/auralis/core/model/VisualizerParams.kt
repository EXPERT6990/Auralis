package dev.auralis.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PresetId(val displayName: String) {
    @SerialName("fluid_edge")
    FLUID_EDGE("Fluid Edge"),

    @SerialName("classic_blue")
    CLASSIC_BLUE("Classic Blue"),

    @SerialName("ultra_sphere")
    ULTRA_SPHERE("Ultra Sphere");

    fun toParams(): NcsParams = when (this) {
        FLUID_EDGE -> NcsParams.fluidEdge()
        CLASSIC_BLUE -> NcsParams.classicBlue()
        ULTRA_SPHERE -> NcsParams.ultraSphere()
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
 * All spatial sizes are ratios of `min(viewport.x, viewport.y)`.
 */
@Serializable
data class NcsParams(
    @SerialName("grid_type") val gridType: Int = 0,
    @SerialName("particle_density") val particleDensity: Float = 0.75f,
    @SerialName("particle_size") val particleSize: Float = 2.3f,
    @SerialName("sphere_radius_ratio") val sphereRadiusRatio: Float = 0.74f,
    @SerialName("sphere_feather") val sphereFeather: Float = 0.42f,
    @SerialName("rotation_speed") val rotationSpeed: Float = 0.12f,
    val color: List<Float> = listOf(0.008f, 0.28f, 1.0f),
    val opacity: Float = 0.18f,
    @SerialName("color_intensity_add_strength") val colorIntensityAddStrength: Float = 0.42f,
    @SerialName("anti_alias") val antiAlias: Float = 5.0f,
    @SerialName("particle_feather") val particleFeather: Float = 0.85f,
    @SerialName("color_tracking") val colorTracking: Boolean = false,
    @SerialName("glow_size_ratio") val glowSizeRatio: Float = 0.026f,
    @SerialName("glow_intensity") val glowIntensity: Float = 1.05f,
    @SerialName("glow_directions") val glowDirections: Float = 12.0f,
    @SerialName("glow_quality") val glowQuality: Float = 4.0f,
    @SerialName("glow_color") val glowColor: List<Float> = listOf(0.006f, 0.19f, 1.0f),
    @SerialName("glow_blend_mode") val glowBlendMode: Int = 1,
    @SerialName("glow_brightness_offset") val glowBrightnessOffset: Float = 0.0f,
    @SerialName("glow_light_strength") val glowLightStrength: Float = 0.52f,
    @SerialName("glow_mix_alpha") val glowMixAlpha: Float = 1.0f,
    @SerialName("radius_audio_multiplier") val radiusAudioMultiplier: Float = 0.16f,
    @SerialName("fractal_audio_mixing") val fractalAudioMixing: Float = 0.52f,
    @SerialName("fractal_audio_multiplier") val fractalAudioMultiplier: Float = 1.35f,
    @SerialName("octave_multiplier") val octaveMultiplier: Float = 0.28f,
    @SerialName("octave_scale") val octaveScale: Float = 1.0f,
    val complexity: Int = 2,
    @SerialName("f_scale") val fScale: Float = 1.15f,
    val gamma: Float = 1.0f,
    @SerialName("min_val") val minVal: Float = -1.5f,
    @SerialName("max_val") val maxVal: Float = 1.5f,
    val offset: Float = 0.0f,
    @SerialName("noise_multiplier") val noiseMultiplier: Float = 1.0f,
    @SerialName("radial_displacement") val radialDisplacement: Boolean = false,
    val displace: List<Float> = listOf(0.22f, 0.19f, 0.22f),
    val flow: List<Float> = listOf(0.0f, 0.18f, 0.0f, 0.14f),
    @SerialName("max_fps") val maxFps: Int = 60,
    /** 0 = NCS Sphere, 1 = Fluid Edge, 2 = Sphere + Fluid Edge. */
    @SerialName("visualizer_style") val visualizerStyle: Int = 2,
) {
    companion object {
        fun fluidEdge(): NcsParams = NcsParams()

        fun classicBlue(): NcsParams = NcsParams(
            gridType = 0,
            particleDensity = 0.92f,
            particleSize = 2.2f,
            sphereRadiusRatio = 0.78f,
            sphereFeather = 0.45f,
            rotationSpeed = 0.08f,
            color = listOf(0.004f, 0.22f, 1.0f),
            opacity = 0.16f,
            colorIntensityAddStrength = 0.36f,
            antiAlias = 5.0f,
            particleFeather = 0.78f,
            glowSizeRatio = 0.024f,
            glowIntensity = 0.95f,
            glowDirections = 16.0f,
            glowQuality = 5.0f,
            glowColor = listOf(0.004f, 0.15f, 1.0f),
            glowLightStrength = 0.50f,
            radiusAudioMultiplier = 0.14f,
            fractalAudioMixing = 0.50f,
            fractalAudioMultiplier = 1.5f,
            octaveMultiplier = 0.25f,
            octaveScale = 1.0f,
            complexity = 2,
            fScale = 1.05f,
            minVal = -1.6f,
            maxVal = 1.6f,
            radialDisplacement = false,
            displace = listOf(0.26f, 0.22f, 0.25f),
            flow = listOf(0.0f, 0.14f, 0.0f, 0.12f),
            visualizerStyle = 0,
        )

        fun ultraSphere(): NcsParams = NcsParams(
            gridType = 1,
            particleDensity = 1.15f,
            particleSize = 2.4f,
            sphereRadiusRatio = 0.76f,
            sphereFeather = 0.48f,
            rotationSpeed = 0.14f,
            color = listOf(0.02f, 0.34f, 1.0f),
            opacity = 0.16f,
            colorIntensityAddStrength = 0.46f,
            antiAlias = 6.0f,
            particleFeather = 0.95f,
            colorTracking = true,
            glowSizeRatio = 0.034f,
            glowIntensity = 1.25f,
            glowDirections = 16.0f,
            glowQuality = 6.0f,
            glowColor = listOf(0.06f, 0.10f, 1.0f),
            glowBrightnessOffset = 0.03f,
            glowLightStrength = 0.55f,
            radiusAudioMultiplier = 0.18f,
            fractalAudioMixing = 0.60f,
            fractalAudioMultiplier = 1.65f,
            octaveMultiplier = 0.30f,
            octaveScale = 1.08f,
            complexity = 3,
            fScale = 1.25f,
            minVal = -1.8f,
            maxVal = 1.8f,
            radialDisplacement = false,
            displace = listOf(0.25f, 0.21f, 0.24f),
            flow = listOf(0.04f, 0.20f, 0.02f, 0.16f),
        )
    }
}
