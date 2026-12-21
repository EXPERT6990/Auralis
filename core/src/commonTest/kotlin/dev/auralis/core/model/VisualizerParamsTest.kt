package dev.auralis.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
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
    }
}
