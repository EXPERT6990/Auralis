package dev.auralis.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VisualizerParamsTest {
    @Test
    fun serializesSnakeCaseKeysMatchingRustCore() {
        val json = Json { encodeDefaults = true }
        val encoded = json.encodeToString(NcsParams.fluidEdge())
        assertTrue(encoded.contains("\"particle_density\""), "missing particle_density")
        assertTrue(encoded.contains("\"sphere_radius_ratio\""), "missing sphere_radius_ratio")
        assertTrue(encoded.contains("\"glow_intensity\""), "missing glow_intensity")
        assertTrue(encoded.contains("\"radial_displacement\""), "missing radial_displacement")
        assertTrue(encoded.contains("\"visualizer_style\""), "missing visualizer_style")
        assertTrue(encoded.contains("\"max_fps\""), "missing max_fps")
        assertTrue(encoded.contains("\"color_theme\""), "missing color_theme")
        assertTrue(encoded.contains("\"transparent_background\""), "missing transparent_background")
        assertTrue(encoded.contains("\"form_scale\""), "missing form_scale")
        assertTrue(encoded.contains("\"grid_z_layers\""), "missing grid_z_layers")
        assertTrue(encoded.contains("\"glow_passes\""), "missing glow_passes")
        assertTrue(encoded.contains("\"glow_max_angle\""), "missing glow_max_angle")
        assertTrue(encoded.contains("\"audio_average_frames\""), "missing audio_average_frames")
        assertTrue(encoded.contains("\"audio_sample_points\""), "missing audio_sample_points")
        assertTrue(encoded.contains("\"sphere_strength\""), "missing sphere_strength")
        assertTrue(encoded.contains("\"constant_noise_multiplier\""), "missing constant_noise_multiplier")
    }

    @Test
    fun sanitizedPreservesPresetsAndFixesInvalidImportedValues() {
        for (preset in PresetId.entries) {
            val raw = preset.toParams()
            assertEquals(raw, raw.sanitized(), "sanitized() must preserve built-in preset $preset")
        }

        val broken = NcsParams(
            gridType = 99,
            particleDensity = Float.NaN,
            opacity = 5.0f,
            color = listOf(1.5f, Float.POSITIVE_INFINITY),
            glowColor = emptyList(),
            displace = listOf(-1.0f),
            flow = listOf(10.0f, -10.0f),
            complexity = 0,
            glowBlendMode = 7,
            visualizerStyle = -3,
            colorTheme = 9,
            maxFps = -60,
            minVal = 2.0f,
            maxVal = 1.0f,
        ).sanitized()

        assertEquals(2, broken.gridType)
        assertEquals(NcsParams.fluidEdge().particleDensity, broken.particleDensity)
        assertEquals(0.99f, broken.opacity)
        assertEquals(3, broken.color.size)
        assertEquals(1.0f, broken.color[0])
        assertEquals(NcsParams.fluidEdge().color[1], broken.color[1])
        assertEquals(NcsParams.fluidEdge().color[2], broken.color[2])
        assertEquals(3, broken.glowColor.size)
        assertEquals(3, broken.displace.size)
        assertEquals(-1.0f, broken.displace[0])
        assertEquals(4, broken.flow.size)
        assertEquals(3.0f, broken.flow[0])
        assertEquals(-3.0f, broken.flow[1])
        assertEquals(1, broken.complexity)
        assertEquals(1, broken.glowBlendMode)
        assertEquals(1, broken.visualizerStyle)
        assertEquals(1, broken.colorTheme)
        assertEquals(0, broken.maxFps)
        assertTrue(broken.maxVal >= broken.minVal)
        assertEquals(3, NcsParams.fluidEdge().copy(visualizerStyle = 0).sanitized().visualizerStyle)
        assertEquals(4, NcsParams.fluidEdge().copy(visualizerStyle = 2).sanitized().visualizerStyle)

        val highStyle = NcsParams.lowEndNcs().copy(visualizerStyle = 99).sanitized()
        assertEquals(8, highStyle.visualizerStyle)
        assertEquals(4, PresetId.FLUID_EDGE.toParams().visualizerStyle)
        assertEquals(3, PresetId.LOW_END_NCS.toParams().visualizerStyle)
        assertEquals(5, PresetId.PRISM_RING.toParams().visualizerStyle)
        assertEquals(7, PresetId.FLUID_SIM.toParams().visualizerStyle)
        assertEquals(
            "\"low_end_ncs\"",
            Json.encodeToString(PresetId.LOW_END_NCS),
        )
        assertEquals(
            "\"prism_ring\"",
            Json.encodeToString(PresetId.PRISM_RING),
        )
        assertEquals(
            "\"fluid_sim\"",
            Json.encodeToString(PresetId.FLUID_SIM),
        )
    }
}
