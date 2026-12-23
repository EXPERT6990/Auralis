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
        assertTrue(decoded.ambientTintEnabled)
        assertEquals(false, decoded.ambientSyncVisualizer)
        assertEquals(BackgroundMode.SHADER.name, decoded.backgroundModeName)
        assertEquals("", decoded.backgroundImagePath)
        assertEquals(3, decoded.backgroundColor.size)
        assertEquals(ColorThemeMode.CUSTOM.name, decoded.colorThemeName)
        assertEquals(DynamicShaderStyle.COLORED_BLEND.name, decoded.dynamicShaderStyleName)
        assertEquals(false, decoded.aodEnabled)
        assertEquals(30, decoded.aodTimeoutSeconds)
        assertEquals(AodMouseAction.EXIT.name, decoded.aodMouseActionName)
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
            ambientTintEnabled = false,
            ambientSyncVisualizer = true,
            backgroundModeName = BackgroundMode.IMAGE.name,
            backgroundImagePath = "/tmp/bg.gif",
            backgroundColor = listOf(0.1f, 0.2f, 0.3f),
            colorThemeName = ColorThemeMode.GOOGLE.name,
            dynamicShaderStyleName = DynamicShaderStyle.SYNC_SONG_ART.name,
            aodEnabled = true,
            aodTimeoutSeconds = 60,
            aodMouseActionName = AodMouseAction.IGNORE.name,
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
        assertTrue(encoded.contains("\"ambient_tint_enabled\""))
        assertTrue(encoded.contains("\"ambient_sync_visualizer\""))
        assertTrue(encoded.contains("\"background_mode\""))
        assertTrue(encoded.contains("\"background_image_path\""))
        assertTrue(encoded.contains("\"background_color\""))
        assertTrue(encoded.contains("\"color_theme\""))
        assertTrue(encoded.contains("\"dynamic_shader_style\""))
        assertTrue(encoded.contains("\"aod_enabled\""))
        assertTrue(encoded.contains("\"aod_timeout_seconds\""))
        assertTrue(encoded.contains("\"aod_mouse_action\""))

        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(original, decoded)
        assertEquals(OverlayEdges(top = true, bottom = false, left = true, right = false), decoded.overlayEdges())
        assertEquals(LyricsStyle.MINIMAL_GLOW, LyricsStyle.fromName(decoded.lyricsStyleName))
        assertEquals(LyricsStyle.LIQUID_CRYSTAL, LyricsStyle.fromName("UNKNOWN_STYLE"))
        assertEquals(BackgroundMode.IMAGE, BackgroundMode.fromName(decoded.backgroundModeName))
        assertEquals(BackgroundMode.SHADER, BackgroundMode.fromName("UNKNOWN_BG"))
        assertEquals(ColorThemeMode.GOOGLE, ColorThemeMode.fromName(decoded.colorThemeName))
        assertEquals(ColorThemeMode.CUSTOM, ColorThemeMode.fromName("UNKNOWN_THEME"))
        assertEquals(AodMouseAction.IGNORE, AodMouseAction.fromName(decoded.aodMouseActionName))
        assertEquals(AodMouseAction.EXIT, AodMouseAction.fromName("UNKNOWN_ACTION"))
    }
}
