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
) {
    fun overlayEdges(): OverlayEdges = OverlayEdges(
        top = overlayEdgeTop,
        bottom = overlayEdgeBottom,
        left = overlayEdgeLeft,
        right = overlayEdgeRight,
    )
}
