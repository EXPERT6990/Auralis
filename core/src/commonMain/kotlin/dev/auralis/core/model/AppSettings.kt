package dev.auralis.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Shared persisted application state across Android and Desktop.
 */
@Serializable
data class AppSettings(
    val params: NcsParams = NcsParams.fluidEdge(),
    @SerialName("display_mode") val displayModeName: String = "LYRICS_AND_VISUALIZER",
    @SerialName("inactive_blur_dp") val inactiveBlurDp: Float = 4.5f,
    @SerialName("selected_preset") val selectedPresetName: String = PresetId.FLUID_EDGE.name,
)
