package dev.auralis.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppSettingsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun decodesLegacySettingsWithoutNewFields() {
        val legacy = """
            {
              "display_mode": "LYRICS_ONLY",
              "inactive_blur_dp": 6.0,
              "selected_preset": "CLASSIC_BLUE"
            }
        """.trimIndent()

        val decoded = json.decodeFromString<AppSettings>(legacy)
        assertEquals("LYRICS_ONLY", decoded.displayModeName)
        assertEquals(6.0f, decoded.inactiveBlurDp)
        assertEquals("CLASSIC_BLUE", decoded.selectedPresetName)
        assertEquals(1.0f, decoded.lyricFontScale)
        assertEquals(0.36f, decoded.scrimOpacity)
        assertEquals(LyricsStyle.LIQUID_CRYSTAL.name, decoded.lyricsStyleName)
        assertTrue(decoded.customPresets.isEmpty())
        assertEquals(OverlayEdges(), decoded.overlayEdges())
    }

    @Test
    fun roundTripsNewCustomizationAndNamedPresets() {
        val custom = NamedPreset(
            name = "Neon Pulse",
            params = NcsParams.ultraSphere().copy(maxFps = 120, glowBlendMode = 0),
        )
        val original = AppSettings(
            params = NcsParams.fluidEdge(),
            displayModeName = "LYRICS_AND_VISUALIZER",
            inactiveBlurDp = 3.0f,
            selectedPresetName = PresetId.FLUID_EDGE.name,
            lyricFontScale = 1.25f,
            scrimOpacity = 0.5f,
            lyricsStyleName = LyricsStyle.MINIMAL_GLOW.name,
            customPresets = listOf(custom),
            overlayEdgeTop = true,
            overlayEdgeBottom = false,
            overlayEdgeLeft = true,
            overlayEdgeRight = false,
        )

        val encoded = json.encodeToString(original)
        assertTrue(encoded.contains("\"lyric_font_scale\""))
        assertTrue(encoded.contains("\"scrim_opacity\""))
        assertTrue(encoded.contains("\"lyrics_style\""))
        assertTrue(encoded.contains("\"custom_presets\""))
        assertTrue(encoded.contains("\"overlay_edge_top\""))
        assertTrue(encoded.contains("\"overlay_edge_bottom\""))
        assertTrue(encoded.contains("\"overlay_edge_left\""))
        assertTrue(encoded.contains("\"overlay_edge_right\""))

        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(original, decoded)
        assertEquals(OverlayEdges(top = true, bottom = false, left = true, right = false), decoded.overlayEdges())
        assertEquals(LyricsStyle.MINIMAL_GLOW, LyricsStyle.fromName(decoded.lyricsStyleName))
        assertEquals(LyricsStyle.LIQUID_CRYSTAL, LyricsStyle.fromName("UNKNOWN_STYLE"))
    }
}
