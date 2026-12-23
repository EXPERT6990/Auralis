package dev.auralis.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class LyricsStyle(val label: String) {
    @SerialName("liquid_crystal")
    LIQUID_CRYSTAL("Liquid Crystal"),

    @SerialName("minimal_glow")
    MINIMAL_GLOW("Minimal Glow"),

    @SerialName("classic")
    CLASSIC("Classic");

    companion object {
        fun fromName(name: String): LyricsStyle =
            entries.firstOrNull { it.name == name } ?: LIQUID_CRYSTAL
    }
}

@Serializable
enum class BackgroundMode(val label: String) {
    @SerialName("shader")
    SHADER("Shader"),

    @SerialName("image")
    IMAGE("Image / GIF"),

    @SerialName("solid_color")
    SOLID_COLOR("Solid Color"),

    @SerialName("dynamic_shader")
    DYNAMIC_SHADER("Dynamic Shader");

    companion object {
        fun fromName(name: String): BackgroundMode =
            entries.firstOrNull { it.name == name } ?: SHADER
    }
}

@Serializable
enum class DynamicShaderStyle(val label: String) {
    @SerialName("colored_blend")
    COLORED_BLEND("Colored Blend"),

    @SerialName("sync_song_art")
    SYNC_SONG_ART("Sync with Song Art");

    companion object {
        fun fromName(name: String): DynamicShaderStyle =
            entries.firstOrNull { it.name == name } ?: COLORED_BLEND
    }
}

@Serializable
enum class ColorThemeMode(val label: String, val themeId: Int) {
    @SerialName("custom")
    CUSTOM("Custom", 0),

    @SerialName("google")
    GOOGLE("Google Theme", 1);

    companion object {
        fun fromName(name: String): ColorThemeMode =
            entries.firstOrNull { it.name == name } ?: CUSTOM
    }
}

@Serializable
enum class AodMouseAction(val label: String) {
    @SerialName("exit")
    EXIT("Exit AOD"),

    @SerialName("ignore")
    IGNORE("Ignore");

    companion object {
        fun fromName(name: String): AodMouseAction =
            entries.firstOrNull { it.name == name } ?: EXIT
    }
}

@Serializable
data class NamedPreset(
    val name: String,
    val params: NcsParams,
)

@Serializable
data class OverlayEdges(
    val top: Boolean = true,
    val bottom: Boolean = true,
    val left: Boolean = true,
    val right: Boolean = true,
) {
    fun anyEnabled(): Boolean = top || bottom || left || right
}

/**
 * Shared persisted application state across Android and Desktop.
 */
@Serializable
data class AppSettings(
    val params: NcsParams = NcsParams.fluidEdge(),
    @SerialName("display_mode") val displayModeName: String = "LYRICS_AND_VISUALIZER",
    @SerialName("inactive_blur_dp") val inactiveBlurDp: Float = 4.5f,
    @SerialName("selected_preset") val selectedPresetName: String = PresetId.FLUID_EDGE.name,
    @SerialName("lyric_font_scale") val lyricFontScale: Float = 1.0f,
    @SerialName("scrim_opacity") val scrimOpacity: Float = 0.36f,
    @SerialName("lyrics_style") val lyricsStyleName: String = LyricsStyle.LIQUID_CRYSTAL.name,
    @SerialName("custom_presets") val customPresets: List<NamedPreset> = emptyList(),
    @SerialName("overlay_edge_top") val overlayEdgeTop: Boolean = true,
    @SerialName("overlay_edge_bottom") val overlayEdgeBottom: Boolean = true,
    @SerialName("overlay_edge_left") val overlayEdgeLeft: Boolean = true,
    @SerialName("overlay_edge_right") val overlayEdgeRight: Boolean = true,
    @SerialName("ambient_tint_enabled") val ambientTintEnabled: Boolean = true,
    @SerialName("ambient_sync_visualizer") val ambientSyncVisualizer: Boolean = false,
    @SerialName("background_mode") val backgroundModeName: String = BackgroundMode.SHADER.name,
    @SerialName("background_image_path") val backgroundImagePath: String = "",
    @SerialName("background_color") val backgroundColor: List<Float> = listOf(0.02f, 0.03f, 0.06f),
    @SerialName("color_theme") val colorThemeName: String = ColorThemeMode.CUSTOM.name,
    @SerialName("dynamic_shader_style") val dynamicShaderStyleName: String = DynamicShaderStyle.COLORED_BLEND.name,
    @SerialName("aod_enabled") val aodEnabled: Boolean = false,
    @SerialName("aod_timeout_seconds") val aodTimeoutSeconds: Int = 30,
    @SerialName("aod_mouse_action") val aodMouseActionName: String = AodMouseAction.EXIT.name,
) {
    fun overlayEdges(): OverlayEdges = OverlayEdges(
        top = overlayEdgeTop,
        bottom = overlayEdgeBottom,
        left = overlayEdgeLeft,
        right = overlayEdgeRight,
    )
}
