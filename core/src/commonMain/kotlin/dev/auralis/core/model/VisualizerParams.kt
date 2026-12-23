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
    ULTRA_SPHERE("Ultra Sphere"),

    @SerialName("low_end_ncs")
    LOW_END_NCS("NCS Lite");

    fun toParams(): NcsParams = when (this) {
        FLUID_EDGE -> NcsParams.fluidEdge()
        CLASSIC_BLUE -> NcsParams.classicBlue()
        ULTRA_SPHERE -> NcsParams.ultraSphere()
        LOW_END_NCS -> NcsParams.lowEndNcs()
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
    @SerialName("particle_density") val particleDensity: Float = 0.78f,
    @SerialName("particle_size") val particleSize: Float = 2.5f,
    @SerialName("sphere_radius_ratio") val sphereRadiusRatio: Float = 0.74f,
    @SerialName("sphere_feather") val sphereFeather: Float = 0.44f,
    @SerialName("rotation_speed") val rotationSpeed: Float = 0.12f,
    val color: List<Float> = listOf(0.012f, 0.36f, 1.0f),
    val opacity: Float = 0.22f,
    @SerialName("color_intensity_add_strength") val colorIntensityAddStrength: Float = 0.42f,
    @SerialName("anti_alias") val antiAlias: Float = 5.5f,
    @SerialName("particle_feather") val particleFeather: Float = 0.90f,
    @SerialName("color_tracking") val colorTracking: Boolean = false,
    @SerialName("glow_size_ratio") val glowSizeRatio: Float = 0.028f,
    @SerialName("glow_intensity") val glowIntensity: Float = 1.25f,
    @SerialName("glow_directions") val glowDirections: Float = 12.0f,
    @SerialName("glow_quality") val glowQuality: Float = 4.0f,
    @SerialName("glow_color") val glowColor: List<Float> = listOf(0.008f, 0.26f, 1.0f),
    @SerialName("glow_blend_mode") val glowBlendMode: Int = 1,
    @SerialName("glow_brightness_offset") val glowBrightnessOffset: Float = 0.0f,
    @SerialName("glow_light_strength") val glowLightStrength: Float = 0.56f,
    @SerialName("glow_mix_alpha") val glowMixAlpha: Float = 1.0f,
    @SerialName("radius_audio_multiplier") val radiusAudioMultiplier: Float = 0.16f,
    @SerialName("fractal_audio_mixing") val fractalAudioMixing: Float = 0.52f,
    @SerialName("fractal_audio_multiplier") val fractalAudioMultiplier: Float = 1.85f,
    @SerialName("octave_multiplier") val octaveMultiplier: Float = 0.26f,
    @SerialName("octave_scale") val octaveScale: Float = 1.0f,
    val complexity: Int = 2,
    @SerialName("f_scale") val fScale: Float = 1.35f,
    val gamma: Float = 1.0f,
    @SerialName("min_val") val minVal: Float = -1.8f,
    @SerialName("max_val") val maxVal: Float = 1.8f,
    val offset: Float = 0.0f,
    @SerialName("noise_multiplier") val noiseMultiplier: Float = 1.0f,
    @SerialName("radial_displacement") val radialDisplacement: Boolean = false,
    val displace: List<Float> = listOf(0.36f, 0.32f, 0.44f),
    val flow: List<Float> = listOf(0.0f, 0.18f, 0.0f, 0.16f),
    @SerialName("max_fps") val maxFps: Int = 60,
    /**
     * 0 = NCS Sphere, 1 = Fluid Edge, 2 = Sphere + Fluid Edge,
     * 3 = NCS Lite (low-end single-pass), 4 = NCS Lite + Fluid Edge.
     */
    @SerialName("visualizer_style") val visualizerStyle: Int = 2,
    /** 0 = Custom / Default, 1 = Google Theme (dynamic rainbow palette). */
    @SerialName("color_theme") val colorTheme: Int = 0,
) {
    /**
     * Normalizes imported or untrusted presets so fixed-size Rust arrays (`[f32; 3]`, `[f32; 4]`)
     * and finite scalar ranges always deserialize and render safely across both Kotlin and Rust.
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
        return copy(
            gridType = gridType.coerceIn(0, 1),
            particleDensity = cleanFloat(particleDensity, d.particleDensity, 0.1f, 3.0f),
            particleSize = cleanFloat(particleSize, d.particleSize, 0.5f, 8.0f),
            sphereRadiusRatio = cleanFloat(sphereRadiusRatio, d.sphereRadiusRatio, 0.15f, 0.98f),
            sphereFeather = cleanFloat(sphereFeather, d.sphereFeather, 0.02f, 1.0f),
            rotationSpeed = cleanFloat(rotationSpeed, d.rotationSpeed, -2.0f, 2.0f),
            color = cleanList(color, d.color, 0.0f, 1.0f),
            opacity = cleanFloat(opacity, d.opacity, 0.01f, 0.99f),
            colorIntensityAddStrength = cleanFloat(colorIntensityAddStrength, d.colorIntensityAddStrength, 0.0f, 2.0f),
            antiAlias = cleanFloat(antiAlias, d.antiAlias, 0.5f, 12.0f),
            particleFeather = cleanFloat(particleFeather, d.particleFeather, 0.1f, 3.0f),
            glowSizeRatio = cleanFloat(glowSizeRatio, d.glowSizeRatio, 0.002f, 0.12f),
            glowIntensity = cleanFloat(glowIntensity, d.glowIntensity, 0.0f, 4.0f),
            glowDirections = cleanFloat(glowDirections, d.glowDirections, 4.0f, 32.0f),
            glowQuality = cleanFloat(glowQuality, d.glowQuality, 1.0f, 10.0f),
            glowColor = cleanList(glowColor, d.glowColor, 0.0f, 1.0f),
            glowBlendMode = glowBlendMode.coerceIn(0, 1),
            glowBrightnessOffset = cleanFloat(glowBrightnessOffset, d.glowBrightnessOffset, -0.5f, 1.0f),
            glowLightStrength = cleanFloat(glowLightStrength, d.glowLightStrength, 0.0f, 1.5f),
            glowMixAlpha = cleanFloat(glowMixAlpha, d.glowMixAlpha, 0.0f, 1.0f),
            radiusAudioMultiplier = cleanFloat(radiusAudioMultiplier, d.radiusAudioMultiplier, 0.0f, 1.0f),
            fractalAudioMixing = cleanFloat(fractalAudioMixing, d.fractalAudioMixing, 0.0f, 1.0f),
            fractalAudioMultiplier = cleanFloat(fractalAudioMultiplier, d.fractalAudioMultiplier, 0.0f, 4.0f),
            octaveMultiplier = cleanFloat(octaveMultiplier, d.octaveMultiplier, 0.05f, 0.95f),
            octaveScale = cleanFloat(octaveScale, d.octaveScale, 0.5f, 3.0f),
            complexity = complexity.coerceIn(1, 6),
            fScale = cleanFloat(fScale, d.fScale, 0.2f, 4.0f),
            gamma = cleanFloat(gamma, d.gamma, 0.25f, 3.0f),
            minVal = cleanFloat(minVal, d.minVal, -5.0f, 5.0f),
            maxVal = cleanFloat(maxVal, d.maxVal, -5.0f, 5.0f).let { mx ->
                val mn = cleanFloat(minVal, d.minVal, -5.0f, 5.0f)
                if (mx < mn) mn else mx
            },
            offset = cleanFloat(offset, d.offset, -2.0f, 2.0f),
            noiseMultiplier = cleanFloat(noiseMultiplier, d.noiseMultiplier, 0.0f, 3.0f),
            displace = cleanList(displace, d.displace, 0.0f, 0.75f),
            flow = cleanList(flow, d.flow, -2.0f, 2.0f),
            maxFps = if (maxFps <= 0) 0 else maxFps.coerceIn(15, 240),
            visualizerStyle = visualizerStyle.coerceIn(0, 4),
            colorTheme = colorTheme.coerceIn(0, 1),
        )
    }

    companion object {
        fun fluidEdge(): NcsParams = NcsParams()

        fun classicBlue(): NcsParams = NcsParams(
            gridType = 0,
            particleDensity = 0.98f,
            particleSize = 2.4f,
            sphereRadiusRatio = 0.78f,
            sphereFeather = 0.45f,
            rotationSpeed = 0.08f,
            color = listOf(0.010f, 0.34f, 1.0f),
            opacity = 0.20f,
            colorIntensityAddStrength = 0.38f,
            antiAlias = 5.0f,
            particleFeather = 0.85f,
            glowSizeRatio = 0.026f,
            glowIntensity = 1.20f,
            glowDirections = 16.0f,
            glowQuality = 5.0f,
            glowColor = listOf(0.008f, 0.24f, 1.0f),
            glowLightStrength = 0.55f,
            radiusAudioMultiplier = 0.14f,
            fractalAudioMixing = 0.50f,
            fractalAudioMultiplier = 2.1f,
            octaveMultiplier = 0.25f,
            octaveScale = 1.0f,
            complexity = 3,
            fScale = 1.25f,
            minVal = -2.0f,
            maxVal = 2.0f,
            radialDisplacement = false,
            displace = listOf(0.40f, 0.35f, 0.48f),
            flow = listOf(0.0f, 0.16f, 0.0f, 0.14f),
            visualizerStyle = 0,
        )

        fun ultraSphere(): NcsParams = NcsParams(
            gridType = 1,
            particleDensity = 1.15f,
            particleSize = 2.5f,
            sphereRadiusRatio = 0.76f,
            sphereFeather = 0.48f,
            rotationSpeed = 0.14f,
            color = listOf(0.02f, 0.40f, 1.0f),
            opacity = 0.19f,
            colorIntensityAddStrength = 0.46f,
            antiAlias = 6.0f,
            particleFeather = 0.95f,
            colorTracking = true,
            glowSizeRatio = 0.032f,
            glowIntensity = 1.35f,
            glowDirections = 16.0f,
            glowQuality = 6.0f,
            glowColor = listOf(0.06f, 0.18f, 1.0f),
            glowBrightnessOffset = 0.03f,
            glowLightStrength = 0.58f,
            radiusAudioMultiplier = 0.18f,
            fractalAudioMixing = 0.60f,
            fractalAudioMultiplier = 2.2f,
            octaveMultiplier = 0.28f,
            octaveScale = 1.08f,
            complexity = 3,
            fScale = 1.40f,
            minVal = -2.0f,
            maxVal = 2.0f,
            radialDisplacement = false,
            displace = listOf(0.38f, 0.34f, 0.46f),
            flow = listOf(0.04f, 0.20f, 0.02f, 0.18f),
        )

        fun lowEndNcs(): NcsParams = NcsParams(
            gridType = 0,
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
            radiusAudioMultiplier = 0.14f,
            fractalAudioMixing = 0.50f,
            fractalAudioMultiplier = 1.85f,
            octaveMultiplier = 0.25f,
            octaveScale = 1.0f,
            complexity = 2,
            fScale = 1.35f,
            minVal = -1.8f,
            maxVal = 1.8f,
            radialDisplacement = false,
            displace = listOf(0.34f, 0.30f, 0.36f),
            flow = listOf(0.0f, 0.18f, 0.0f, 0.20f),
            maxFps = 60,
            visualizerStyle = 3,
        )
    }
}
