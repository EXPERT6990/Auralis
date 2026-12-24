package dev.auralis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.auralis.core.model.AodMouseAction
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NamedPreset
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.PresetId
import kotlinx.serialization.encodeToString
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualizerSettingsTab(state: AuralisSettingsState) {
    val isPrismStyle = state.params.visualizerStyle == 5 || state.params.visualizerStyle == 6
    val isFluidStyle = state.params.visualizerStyle == 7 || state.params.visualizerStyle == 8
    val hasSphere = state.params.visualizerStyle != 1 && !isPrismStyle && !isFluidStyle
    val hasEdge = state.params.visualizerStyle == 1 ||
        state.params.visualizerStyle == 2 ||
        state.params.visualizerStyle == 4 ||
        state.params.visualizerStyle == 6 ||
        state.params.visualizerStyle == 8
    val isLiteStyle = state.params.visualizerStyle == 1 ||
        state.params.visualizerStyle == 3 ||
        state.params.visualizerStyle == 4 ||
        isPrismStyle ||
        isFluidStyle
    val styleSummary = when (state.params.visualizerStyle) {
        0 -> "Full GPU atomic particle sphere (highest visual fidelity, matches NCS GLava)."
        1 -> "Smooth rounded edge-only glow — sphere controls disabled, lowest GPU use."
        2 -> "Full GPU atomic particle sphere combined with rounded Fluid Edge glow."
        3 -> "Single-pass NCS-style sphere — zero compute/atomics (~4x faster, ideal for low-end devices)."
        4 -> "Single-pass NCS-style sphere + rounded Fluid Edge glow (zero compute/atomics)."
        5 -> "Dedicated single-pass holographic orbital ring (prism_ring.wgsl) — iridescent soap-film rim, sweeping plasma arcs & diamond sparkles."
        6 -> "Dedicated holographic orbital ring (prism_ring.wgsl) + rounded Fluid Edge glow."
        7 -> "Music-reactive Eulerian Navier-Stokes fluid simulation (fluid.wgsl) — incompressible swirling ink plumes driven purely by FFT beats."
        else -> "Music-reactive Navier-Stokes fluid simulation (fluid.wgsl) + rounded Fluid Edge glow."
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        VisualizerSection.entries.forEach { sec ->
            val enabled = hasSphere || (sec != VisualizerSection.SPHERE_GRID && sec != VisualizerSection.MOTION_AUDIO)
            val selected = sec == state.activeVizSection
            if (selected && enabled) {
                Button(
                    onClick = { state.activeVizSection = sec },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(sec.label, maxLines = 1, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = { state.activeVizSection = sec },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.alpha(if (enabled) 1f else 0.42f),
                ) { Text(sec.label, maxLines = 1, fontSize = 11.sp) }
            }
        }
    }

    when (state.activeVizSection) {
        VisualizerSection.PRESETS -> VisualizerPresetsSection(state, hasEdge, styleSummary)
        VisualizerSection.COLOR_GLOW -> VisualizerColorGlowSection(state, hasSphere, hasEdge, isLiteStyle)
        VisualizerSection.SPHERE_GRID -> VisualizerSphereGridSection(state, isLiteStyle)
        VisualizerSection.MOTION_AUDIO -> VisualizerMotionAudioSection(state, isLiteStyle)
        VisualizerSection.AUDIO_DSP -> VisualizerAudioDspSection(state)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerPresetsSection(
    state: AuralisSettingsState,
    hasEdge: Boolean,
    styleSummary: String,
) {
    Text("Render Engine & Style", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        StyleOptions.forEach { (styleId, label) ->
            val selected = state.params.visualizerStyle == styleId
            val onPickStyle = {
                state.updateParams(state.params.copy(visualizerStyle = styleId))
                if ((styleId == 1 || styleId in 5..8) && (state.activeVizSection == VisualizerSection.SPHERE_GRID || state.activeVizSection == VisualizerSection.MOTION_AUDIO)) {
                    state.activeVizSection = VisualizerSection.PRESETS
                }
            }
            if (selected) {
                Button(
                    onClick = onPickStyle,
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, maxLines = 1, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = onPickStyle,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, maxLines = 1, fontSize = 11.sp) }
            }
        }
    }
    Text(
        text = styleSummary,
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF94A3B8),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.params.transparentBackground) {
            Button(
                onClick = { state.updateParams(state.params.copy(transparentBackground = false)) },
                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                modifier = Modifier.weight(1f),
            ) { Text("Transparent Shader Compositing: ON", fontSize = 11.sp, maxLines = 1) }
        } else {
            OutlinedButton(
                onClick = { state.updateParams(state.params.copy(transparentBackground = true)) },
                modifier = Modifier.weight(1f),
            ) { Text("Transparent Shader Compositing: OFF", fontSize = 11.sp, maxLines = 1) }
        }
    }
    Text(
        text = "When ON, the live visualizer renders with alpha so Image/GIF, Dynamic Shader, or Solid Color backgrounds show through underneath.",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF94A3B8),
    )

    if (hasEdge) {
        Spacer(Modifier.height(2.dp))
        Text("Fluid Edge Options", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { state.updateParams(state.params.copy(edgeDynamic = !state.params.edgeDynamic)) },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    if (state.params.edgeDynamic) "Dynamic (Rotating n-Band): ON" else "Dynamic (Rotating n-Band): OFF",
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = if (state.params.edgeDynamic) {
                "Smoothly rotates 12 frequency bands around the perimeter so each edge section reacts independently."
            } else {
                "Uniform perimeter glow pulsing with bass and overall audio energy."
            },
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    }

    Text("Built-in Presets (Auralis, WayVes & GLava)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PresetId.entries.forEach { preset ->
            val active = preset == state.selectedPreset
            val applyPreset = {
                state.selectedPreset = preset
                val presetParams = preset.toParams().copy(maxFps = state.params.maxFps)
                state.updateParams(
                    presetParams,
                    nextPreset = preset,
                    nextColorTheme = ColorThemeMode.CUSTOM,
                    nextAmbientSync = false,
                )
            }
            if (active) {
                Button(
                    onClick = applyPreset,
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(preset.displayName, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = applyPreset,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(preset.displayName, fontSize = 11.sp) }
            }
        }
    }

    Spacer(Modifier.height(4.dp))
    Text("Custom Named Presets", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = state.newPresetName,
            onValueChange = { state.newPresetName = it },
            label = { Text("Preset name", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                val trimmed = state.newPresetName.trim()
                if (trimmed.isNotEmpty()) {
                    val nextList = state.customPresets
                        .filterNot { it.name.equals(trimmed, ignoreCase = true) } +
                        NamedPreset(trimmed, state.params)
                    state.customPresets = nextList
                    state.newPresetName = ""
                    state.persistSettings(nextCustomPresets = nextList)
                }
            },
            enabled = state.newPresetName.trim().isNotEmpty(),
        ) { Text("Save") }
    }
    if (state.customPresets.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.customPresets.forEach { preset ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            val nextTheme = if (preset.params.colorTheme == ColorThemeMode.GOOGLE.themeId) {
                                ColorThemeMode.GOOGLE
                            } else {
                                ColorThemeMode.CUSTOM
                            }
                            state.updateParams(
                                preset.params,
                                nextColorTheme = nextTheme,
                                nextAmbientSync = false,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(preset.name, maxLines = 1, fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            val nextList = state.customPresets.filterNot { it.name == preset.name }
                            state.customPresets = nextList
                            state.persistSettings(nextCustomPresets = nextList)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) { Text("✕", fontSize = 12.sp) }
                }
            }
        }
    }

    OutlinedButton(
        onClick = { state.presetJsonExpanded = !state.presetJsonExpanded },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (state.presetJsonExpanded) "Hide JSON Import / Export" else "Import / Export Preset JSON")
    }
    if (state.presetJsonExpanded) {
        OutlinedTextField(
            value = state.presetJsonText,
            onValueChange = { state.presetJsonText = it },
            label = { Text("NcsParams JSON", fontSize = 12.sp) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    state.presetJsonText = state.presetJson.encodeToString(state.params)
                    state.presetJsonStatus = "Exported current preset JSON."
                },
                modifier = Modifier.weight(1f),
            ) { Text("Export Current") }
            Button(
                onClick = {
                    if (state.presetJsonText.isBlank()) {
                        state.presetJsonStatus = "Paste NcsParams JSON first."
                    } else {
                        val parsed = runCatching {
                            state.presetJson.decodeFromString<NcsParams>(state.presetJsonText)
                        }.getOrNull()
                        if (parsed != null) {
                            val safe = parsed.sanitized()
                            val nextTheme = if (safe.colorTheme == ColorThemeMode.GOOGLE.themeId) {
                                ColorThemeMode.GOOGLE
                            } else {
                                ColorThemeMode.CUSTOM
                            }
                            state.updateParams(
                                safe,
                                nextColorTheme = nextTheme,
                                nextAmbientSync = false,
                            )
                            state.presetJsonStatus = if (safe == parsed) {
                                "Imported and applied preset JSON."
                            } else {
                                "Imported preset JSON (clamped invalid values for safety)."
                            }
                        } else {
                            state.presetJsonStatus = "Invalid JSON — check format and try again."
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("Import JSON") }
        }
        if (state.presetJsonStatus != null) {
            Text(
                text = state.presetJsonStatus.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerColorGlowSection(
    state: AuralisSettingsState,
    hasSphere: Boolean,
    hasEdge: Boolean,
    isLiteStyle: Boolean,
) {
    Text("Core Color", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    if (state.isGoogleTheme) {
        Text(
            text = "Google Theme active — picking a swatch or RGB slider switches back to Custom.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    } else if (state.ambientTintEnabled && state.ambientSyncVisualizer && state.ambientColors != null) {
        Text(
            text = "Synced to album art — picking a swatch or RGB slider switches back to manual color.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ColorSwatches.forEach { (_, rgb) ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(rgb[0], rgb[1], rgb[2]))
                    .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                    .clickable {
                        val glow = rgb.map { (it * 0.78f).coerceIn(0f, 1f) }
                        state.updateParams(
                            state.params.copy(color = rgb, glowColor = glow),
                            nextColorTheme = ColorThemeMode.CUSTOM,
                            nextAmbientSync = false,
                        )
                    },
            )
        }
    }
    val curR = state.params.color.getOrElse(0) { 0.012f }.coerceIn(0f, 1f)
    val curG = state.params.color.getOrElse(1) { 0.36f }.coerceIn(0f, 1f)
    val curB = state.params.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
    ParamSlider("Core Red", curR, 0f..1f) { r ->
        val next = listOf(r, curG, curB)
        state.updateParams(state.params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }
    ParamSlider("Core Green", curG, 0f..1f) { g ->
        val next = listOf(curR, g, curB)
        state.updateParams(state.params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }
    ParamSlider("Core Blue", curB, 0f..1f) { b ->
        val next = listOf(curR, curG, b)
        state.updateParams(state.params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Glow Color", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
        OutlinedButton(
            onClick = {
                state.updateParams(
                    state.params.copy(glowColor = listOf(curR, curG, curB).map { (it * 0.78f).coerceIn(0f, 1f) }),
                    nextColorTheme = ColorThemeMode.CUSTOM,
                    nextAmbientSync = false,
                )
            },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) { Text("Match Core", fontSize = 11.sp) }
    }
    val gR = state.params.glowColor.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
    val gG = state.params.glowColor.getOrElse(1) { 0.26f }.coerceIn(0f, 1f)
    val gB = state.params.glowColor.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
    ParamSlider("Glow Red", gR, 0f..1f) { r ->
        state.updateParams(state.params.copy(glowColor = listOf(r, gG, gB)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }
    ParamSlider("Glow Green", gG, 0f..1f) { g ->
        state.updateParams(state.params.copy(glowColor = listOf(gR, g, gB)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }
    ParamSlider("Glow Blue", gB, 0f..1f) { b ->
        state.updateParams(state.params.copy(glowColor = listOf(gR, gG, b)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
    }

    Text("Blending & Glow", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    ParamSlider("Opacity", state.params.opacity, 0.01f..0.99f) {
        state.updateParams(state.params.copy(opacity = it))
    }
    LabeledSlider(
        label = "Opacity Multiplier: ${((state.params.opacityMultiplier * 100).roundToInt()) / 100.0}",
        value = state.params.opacityMultiplier,
        range = 0.0f..3.0f,
        onChange = { state.updateParams(state.params.copy(opacityMultiplier = it)) },
    )
    ParamSlider("Overlap Strength", state.params.colorIntensityAddStrength, 0.0f..2.0f) {
        state.updateParams(state.params.copy(colorIntensityAddStrength = it))
    }
    ParamSlider("Glow Intensity", state.params.glowIntensity, 0.0f..4.0f) {
        state.updateParams(state.params.copy(glowIntensity = it))
    }
    LabeledSlider(
        label = "Glow Size X: ${(state.params.glowSizeRatio * 1000).roundToInt() / 10.0}%",
        value = state.params.glowSizeRatio,
        range = 0.0f..0.15f,
        onChange = { state.updateParams(state.params.copy(glowSizeRatio = it)) },
    )
    LabeledSlider(
        label = "Glow Size Y (0=Match X): ${(state.params.glowSizeYRatio * 1000).roundToInt() / 10.0}%",
        value = state.params.glowSizeYRatio,
        range = 0.0f..0.15f,
        onChange = { state.updateParams(state.params.copy(glowSizeYRatio = it)) },
    )
    LabeledSlider(
        label = "Glow Light Strength: ${((state.params.glowLightStrength * 100).roundToInt()) / 100.0}",
        value = state.params.glowLightStrength,
        range = 0.0f..2.0f,
        onChange = { state.updateParams(state.params.copy(glowLightStrength = it)) },
    )
    LabeledSlider(
        label = "Glow Power / Offset: ${((state.params.glowBrightnessOffset * 100).roundToInt()) / 100.0}",
        value = state.params.glowBrightnessOffset,
        range = 0.0f..2.0f,
        onChange = { state.updateParams(state.params.copy(glowBrightnessOffset = it)) },
    )
    ParamSlider("Glow Mix Alpha", state.params.glowMixAlpha, 0.0f..1.0f) {
        state.updateParams(state.params.copy(glowMixAlpha = it))
    }
    if (!isLiteStyle) {
        LabeledSlider(
            label = "Glow Color Influence: ${((state.params.glowColorInfluence * 100).roundToInt()) / 100.0}",
            value = state.params.glowColorInfluence,
            range = 0.0f..1.0f,
            onChange = { state.updateParams(state.params.copy(glowColorInfluence = it)) },
        )
        LabeledSlider(
            label = "Glow Directions (Full): ${state.params.glowDirections.roundToInt()}",
            value = state.params.glowDirections,
            range = 4f..32f,
            onChange = { state.updateParams(state.params.copy(glowDirections = it.roundToInt().toFloat())) },
        )
        LabeledSlider(
            label = "Glow Quality (Full): ${state.params.glowQuality.roundToInt()}",
            value = state.params.glowQuality,
            range = 1f..10f,
            onChange = { state.updateParams(state.params.copy(glowQuality = it.roundToInt().toFloat())) },
        )
        LabeledSlider(
            label = "Glow Passes (Full): ${state.params.glowPasses}",
            value = state.params.glowPasses.toFloat(),
            range = 1f..3f,
            onChange = { state.updateParams(state.params.copy(glowPasses = it.roundToInt())) },
        )
        LabeledSlider(
            label = "Glow Offset Angle: ${state.params.glowOffsetAngle.roundToInt()}°",
            value = state.params.glowOffsetAngle,
            range = 0f..360f,
            onChange = { state.updateParams(state.params.copy(glowOffsetAngle = it)) },
        )
        LabeledSlider(
            label = "Glow Max Angle: ${state.params.glowMaxAngle.roundToInt()}°",
            value = state.params.glowMaxAngle,
            range = 15f..360f,
            onChange = { state.updateParams(state.params.copy(glowMaxAngle = it)) },
        )
    } else {
        Text(
            text = "Multi-tap glow directions, quality, passes & sweep angles apply in Full Atomic modes.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasEdge) {
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(edgeDynamic = !state.params.edgeDynamic))
            }) {
                Text(if (state.params.edgeDynamic) "Dynamic Edge: ON" else "Dynamic Edge: OFF", fontSize = 11.sp)
            }
        }
        if (state.params.visualizerStyle in 5..8) {
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(colorTracking = !state.params.colorTracking))
            }) {
                val label = if (state.params.visualizerStyle >= 7) {
                    if (state.params.colorTracking) "Palette: Iridescent" else "Palette: Duo-Tone"
                } else {
                    if (state.params.colorTracking) "Palette: Custom Tint" else "Palette: Iridescent"
                }
                Text(label, fontSize = 11.sp)
            }
        }
        if (hasSphere) {
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(glowBlendMode = if (state.params.glowBlendMode == 0) 1 else 0))
            }) {
                Text(if (state.params.glowBlendMode == 0) "Glow: Additive" else "Glow: Overlay", fontSize = 11.sp)
            }
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(glowMode = if (state.params.glowMode == 0) 1 else 0))
            }) {
                Text(if (state.params.glowMode == 0) "Tone: GLava" else "Tone: WayVes", fontSize = 11.sp)
            }
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(glowOnTop = !state.params.glowOnTop))
            }) {
                Text(if (state.params.glowOnTop) "Glow On Top: ON" else "Glow On Top: OFF", fontSize = 11.sp)
            }
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(colorBlendSubtract = !state.params.colorBlendSubtract))
            }) {
                Text(if (state.params.colorBlendSubtract) "Overlap: GLava (-cAS)" else "Overlap: WayVes", fontSize = 11.sp)
            }
            OutlinedButton(onClick = {
                state.updateParams(state.params.copy(colorTracking = !state.params.colorTracking))
            }) {
                Text(if (state.params.colorTracking) "ColorTrack: ON" else "ColorTrack: OFF", fontSize = 11.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerSphereGridSection(
    state: AuralisSettingsState,
    isLiteStyle: Boolean,
) {
    Text("Base Form & Grid", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    if (state.params.visualizerStyle == 1) {
        Text(
            text = "Fluid Edge mode renders border glow only — switch to NCS Sphere or NCS Lite to see sphere and particle changes.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(0 to "Rect Sheet", 1 to "Spherical", 2 to "Polar Rings").forEach { (id, label) ->
            val active = state.params.gridType == id
            if (active) {
                Button(
                    onClick = { state.updateParams(state.params.copy(gridType = id)) },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = { state.updateParams(state.params.copy(gridType = id)) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, fontSize = 11.sp) }
            }
        }
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(outerClampEnabled = !state.params.outerClampEnabled))
        }) {
            Text(if (state.params.outerClampEnabled) "Outer Clamp: ON" else "Outer Clamp: OFF", fontSize = 11.sp)
        }
    }
    if (!isLiteStyle) {
        ParamSlider("Particle Density (Full)", state.params.particleDensity, 0.15f..2.2f) {
            state.updateParams(state.params.copy(particleDensity = it))
        }
        LabeledSlider(
            label = "Z Grid Layers (Full): ${state.params.gridZLayers}",
            value = state.params.gridZLayers.toFloat(),
            range = 1f..8f,
            onChange = { state.updateParams(state.params.copy(gridZLayers = it.roundToInt())) },
        )
        LabeledSlider(
            label = "Z Span: ${((state.params.gridZSize * 100).roundToInt()) / 100.0}",
            value = state.params.gridZSize,
            range = 0.05f..2.0f,
            onChange = { state.updateParams(state.params.copy(gridZSize = it)) },
        )
    }
    val fsX = state.params.formScale.getOrElse(0) { 2.0f }
    val fsY = state.params.formScale.getOrElse(1) { 2.0f }
    val fsZ = state.params.formScale.getOrElse(2) { 2.0f }
    LabeledSlider(
        label = "Form Scale X: ${((fsX * 100).roundToInt()) / 100.0}",
        value = fsX,
        range = 0.5f..4.5f,
        onChange = { state.updateParams(state.params.copy(formScale = listOf(it, fsY, fsZ))) },
    )
    LabeledSlider(
        label = "Form Scale Y: ${((fsY * 100).roundToInt()) / 100.0}",
        value = fsY,
        range = 0.5f..4.5f,
        onChange = { state.updateParams(state.params.copy(formScale = listOf(fsX, it, fsZ))) },
    )
    LabeledSlider(
        label = "Form Scale Z: ${((fsZ * 100).roundToInt()) / 100.0}",
        value = fsZ,
        range = 0.5f..4.5f,
        onChange = { state.updateParams(state.params.copy(formScale = listOf(fsX, fsY, it))) },
    )
    LabeledSlider(
        label = "Particle Size: ${(state.params.particleSize * 10).roundToInt() / 10.0}",
        value = state.params.particleSize,
        range = 0.5f..8.0f,
        onChange = { state.updateParams(state.params.copy(particleSize = it)) },
    )
    ParamSlider("Particle Feather", state.params.particleFeather, 0.0f..2.0f) {
        state.updateParams(state.params.copy(particleFeather = it))
    }

    Text("Sphere Boundary", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    ParamSlider("Sphere Radius", state.params.sphereRadiusRatio, 0.0f..1.25f) {
        state.updateParams(state.params.copy(sphereRadiusRatio = it))
    }
    ParamSlider("Sphere Feather", state.params.sphereFeather, 0.0f..1.0f) {
        state.updateParams(state.params.copy(sphereFeather = it))
    }
    LabeledSlider(
        label = "Sphere Strength: ${((state.params.sphereStrength * 100).roundToInt()) / 100.0}",
        value = state.params.sphereStrength,
        range = -1.5f..2.5f,
        onChange = { state.updateParams(state.params.copy(sphereStrength = it)) },
    )
    val scX = state.params.sphereCenter.getOrElse(0) { 0f }
    val scY = state.params.sphereCenter.getOrElse(1) { 0f }
    val scZ = state.params.sphereCenter.getOrElse(2) { 0f }
    LabeledSlider("Sphere Center X: ${((scX * 100).roundToInt()) / 100.0}", scX, -0.8f..0.8f) {
        state.updateParams(state.params.copy(sphereCenter = listOf(it, scY, scZ)))
    }
    LabeledSlider("Sphere Center Y: ${((scY * 100).roundToInt()) / 100.0}", scY, -0.8f..0.8f) {
        state.updateParams(state.params.copy(sphereCenter = listOf(scX, it, scZ)))
    }
    LabeledSlider("Sphere Center Z: ${((scZ * 100).roundToInt()) / 100.0}", scZ, -0.8f..0.8f) {
        state.updateParams(state.params.copy(sphereCenter = listOf(scX, scY, it)))
    }
    val ssX = state.params.sphereScale.getOrElse(0) { 1f }
    val ssY = state.params.sphereScale.getOrElse(1) { 1f }
    val ssZ = state.params.sphereScale.getOrElse(2) { 1f }
    LabeledSlider("Sphere Scale X: ${((ssX * 100).roundToInt()) / 100.0}", ssX, -1.0f..2.0f) {
        state.updateParams(state.params.copy(sphereScale = listOf(it, ssY, ssZ)))
    }
    LabeledSlider("Sphere Scale Y: ${((ssY * 100).roundToInt()) / 100.0}", ssY, -1.0f..2.0f) {
        state.updateParams(state.params.copy(sphereScale = listOf(ssX, it, ssZ)))
    }
    LabeledSlider("Sphere Scale Z: ${((ssZ * 100).roundToInt()) / 100.0}", ssZ, -1.0f..2.0f) {
        state.updateParams(state.params.copy(sphereScale = listOf(ssX, ssY, it)))
    }
    LabeledSlider(
        label = "Edge Anti-Alias: ${(state.params.antiAlias * 10).roundToInt() / 10.0}",
        value = state.params.antiAlias,
        range = 0.5f..16.0f,
        onChange = { state.updateParams(state.params.copy(antiAlias = it)) },
    )

    Text("3D Rotation & Pivot", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    LabeledSlider(
        label = "Spin Speed: ${((state.params.rotationSpeed * 100).roundToInt()) / 100.0}",
        value = state.params.rotationSpeed,
        range = -1.5f..1.5f,
        onChange = { state.updateParams(state.params.copy(rotationSpeed = it)) },
    )
    val rX = state.params.rotationAngles.getOrElse(0) { 0f }
    val rY = state.params.rotationAngles.getOrElse(1) { 0f }
    val rZ = state.params.rotationAngles.getOrElse(2) { 0f }
    LabeledSlider("Rotate X: ${rX.roundToInt()}°", rX, -180f..180f) {
        state.updateParams(state.params.copy(rotationAngles = listOf(it, rY, rZ)))
    }
    LabeledSlider("Rotate Y: ${rY.roundToInt()}°", rY, -180f..180f) {
        state.updateParams(state.params.copy(rotationAngles = listOf(rX, it, rZ)))
    }
    LabeledSlider("Rotate Z: ${rZ.roundToInt()}°", rZ, -180f..180f) {
        state.updateParams(state.params.copy(rotationAngles = listOf(rX, rY, it)))
    }
    val rcX = state.params.rotationCenter.getOrElse(0) { 0f }
    val rcY = state.params.rotationCenter.getOrElse(1) { 0f }
    val rcZ = state.params.rotationCenter.getOrElse(2) { 0f }
    LabeledSlider("Pivot X: ${((rcX * 100).roundToInt()) / 100.0}", rcX, -0.8f..0.8f) {
        state.updateParams(state.params.copy(rotationCenter = listOf(it, rcY, rcZ)))
    }
    LabeledSlider("Pivot Y: ${((rcY * 100).roundToInt()) / 100.0}", rcY, -0.8f..0.8f) {
        state.updateParams(state.params.copy(rotationCenter = listOf(rcX, it, rcZ)))
    }
    LabeledSlider("Pivot Z: ${((rcZ * 100).roundToInt()) / 100.0}", rcZ, -0.8f..0.8f) {
        state.updateParams(state.params.copy(rotationCenter = listOf(rcX, rcY, it)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerMotionAudioSection(
    state: AuralisSettingsState,
    isLiteStyle: Boolean,
) {
    Text("Fractal Field (WayVes & GLava)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(radialDisplacement = !state.params.radialDisplacement))
        }) {
            Text(if (state.params.radialDisplacement) "Radial Disp: ON" else "Radial Disp: OFF", fontSize = 11.sp)
        }
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(noiseType = if (state.params.noiseType == 0) 1 else 0))
        }) {
            Text(if (state.params.noiseType == 0) "Noise: Normal" else "Noise: Abs Ridged", fontSize = 11.sp)
        }
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(noiseLoop = !state.params.noiseLoop))
        }) {
            Text(if (state.params.noiseLoop) "Periodic Loop: ON" else "Periodic Loop: OFF", fontSize = 11.sp)
        }
    }
    LabeledSlider(
        label = "Complexity (Octaves / Layers): ${state.params.complexity}",
        value = state.params.complexity.toFloat(),
        range = 1f..6f,
        onChange = { state.updateParams(state.params.copy(complexity = it.roundToInt())) },
    )
    LabeledSlider(
        label = "Fractal Scale: ${(state.params.fScale * 100).roundToInt() / 100.0}",
        value = state.params.fScale,
        range = 0.2f..18.0f,
        onChange = { state.updateParams(state.params.copy(fScale = it)) },
    )
    ParamSlider("Octave Detail", state.params.octaveMultiplier, 0.01f..0.90f) {
        state.updateParams(state.params.copy(octaveMultiplier = it))
    }
    LabeledSlider(
        label = "Octave Scale: ${(state.params.octaveScale * 100).roundToInt() / 100.0}",
        value = state.params.octaveScale,
        range = 0.4f..2.8f,
        onChange = { state.updateParams(state.params.copy(octaveScale = it)) },
    )
    LabeledSlider(
        label = "Noise Gamma: ${(state.params.gamma * 100).roundToInt() / 100.0}",
        value = state.params.gamma,
        range = 0.2f..3.0f,
        onChange = { state.updateParams(state.params.copy(gamma = it)) },
    )
    ParamSlider("Noise Multiplier", state.params.noiseMultiplier, 0.0f..3.0f) {
        state.updateParams(state.params.copy(noiseMultiplier = it))
    }
    LabeledSlider(
        label = "Constant Noise Floor: ${((state.params.constantNoiseMultiplier * 100).roundToInt()) / 100.0}",
        value = state.params.constantNoiseMultiplier,
        range = 0.0f..1.0f,
        onChange = { state.updateParams(state.params.copy(constantNoiseMultiplier = it)) },
    )
    LabeledSlider(
        label = "Noise Offset: ${((state.params.offset * 100).roundToInt()) / 100.0}",
        value = state.params.offset,
        range = -2.0f..2.0f,
        onChange = { state.updateParams(state.params.copy(offset = it)) },
    )
    LabeledSlider(
        label = "Min Clamp: ${((state.params.minVal * 10).roundToInt()) / 10.0}",
        value = state.params.minVal,
        range = -8.0f..0.0f,
        onChange = { state.updateParams(state.params.copy(minVal = it)) },
    )
    LabeledSlider(
        label = "Max Clamp: ${((state.params.maxVal * 10).roundToInt()) / 10.0}",
        value = state.params.maxVal,
        range = 0.0f..8.0f,
        onChange = { state.updateParams(state.params.copy(maxVal = it)) },
    )
    LabeledSlider(
        label = "Affect Opacity: ${((state.params.affectOpacity * 100).roundToInt()) / 100.0}",
        value = state.params.affectOpacity,
        range = -1.5f..1.5f,
        onChange = { state.updateParams(state.params.copy(affectOpacity = it)) },
    )
    LabeledSlider(
        label = "Affect Size: ${((state.params.affectSize * 100).roundToInt()) / 100.0}",
        value = state.params.affectSize,
        range = -3.0f..3.0f,
        onChange = { state.updateParams(state.params.copy(affectSize = it)) },
    )
    if (state.params.noiseLoop) {
        LabeledSlider(
            label = "Loop Frames: ${state.params.noiseLoopFrames}",
            value = state.params.noiseLoopFrames.toFloat(),
            range = 60f..600f,
            onChange = { state.updateParams(state.params.copy(noiseLoopFrames = it.roundToInt())) },
        )
    }

    val fdX = state.params.fractalDimensions.getOrElse(0) { 1f }
    val fdY = state.params.fractalDimensions.getOrElse(1) { 1f }
    val fdZ = state.params.fractalDimensions.getOrElse(2) { 1f }
    val fdW = state.params.fractalDimensions.getOrElse(3) { 1f }
    Text("Fractal Dimensions (X / Y / Z / W)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    LabeledSlider("Dim X: ${((fdX * 100).roundToInt()) / 100.0}", fdX, 0.2f..4.0f) {
        state.updateParams(state.params.copy(fractalDimensions = listOf(it, fdY, fdZ, fdW)))
    }
    LabeledSlider("Dim Y: ${((fdY * 100).roundToInt()) / 100.0}", fdY, 0.2f..4.0f) {
        state.updateParams(state.params.copy(fractalDimensions = listOf(fdX, it, fdZ, fdW)))
    }
    LabeledSlider("Dim Z: ${((fdZ * 100).roundToInt()) / 100.0}", fdZ, 0.2f..4.0f) {
        state.updateParams(state.params.copy(fractalDimensions = listOf(fdX, fdY, it, fdW)))
    }
    LabeledSlider("Dim W: ${((fdW * 100).roundToInt()) / 100.0}", fdW, 0.2f..4.0f) {
        state.updateParams(state.params.copy(fractalDimensions = listOf(fdX, fdY, fdZ, it)))
    }

    Text("Displacement (X / Y / Z)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    val dX = state.params.displace.getOrElse(0) { 0.32f }
    val dY = state.params.displace.getOrElse(1) { 0.28f }
    val dZ = state.params.displace.getOrElse(2) { 0.34f }
    LabeledSlider("Displace X: ${((dX * 100).roundToInt()) / 100.0}", dX, -1.2f..1.2f) {
        state.updateParams(state.params.copy(displace = listOf(it, dY, dZ)))
    }
    LabeledSlider("Displace Y: ${((dY * 100).roundToInt()) / 100.0}", dY, -1.2f..1.2f) {
        state.updateParams(state.params.copy(displace = listOf(dX, it, dZ)))
    }
    LabeledSlider("Displace Z: ${((dZ * 100).roundToInt()) / 100.0}", dZ, -1.2f..1.2f) {
        state.updateParams(state.params.copy(displace = listOf(dX, dY, it)))
    }

    Text("Flow (X / Y / Z / Evolution)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    val fX = state.params.flow.getOrElse(0) { 0.0f }
    val fY = state.params.flow.getOrElse(1) { 0.18f }
    val fZ = state.params.flow.getOrElse(2) { 0.0f }
    val fW = state.params.flow.getOrElse(3) { 0.12f }
    LabeledSlider("Flow X: ${((fX * 100).roundToInt()) / 100.0}", fX, -1.5f..1.5f) {
        state.updateParams(state.params.copy(flow = listOf(it, fY, fZ, fW)))
    }
    LabeledSlider("Flow Y: ${((fY * 100).roundToInt()) / 100.0}", fY, -1.5f..1.5f) {
        state.updateParams(state.params.copy(flow = listOf(fX, it, fZ, fW)))
    }
    LabeledSlider("Flow Z: ${((fZ * 100).roundToInt()) / 100.0}", fZ, -1.5f..1.5f) {
        state.updateParams(state.params.copy(flow = listOf(fX, fY, it, fW)))
    }
    LabeledSlider("Flow Evolution: ${((fW * 100).roundToInt()) / 100.0}", fW, -1.5f..1.5f) {
        state.updateParams(state.params.copy(flow = listOf(fX, fY, fZ, it)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerAudioDspSection(state: AuralisSettingsState) {
    Text("Shader Audio Reactivity", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    ParamSlider("Bass Radius Pulse", state.params.radiusAudioMultiplier, 0.0f..0.8f) {
        state.updateParams(state.params.copy(radiusAudioMultiplier = it))
    }
    ParamSlider("Fractal Audio Mix", state.params.fractalAudioMixing, 0.0f..1.0f) {
        state.updateParams(state.params.copy(fractalAudioMixing = it))
    }
    LabeledSlider(
        label = "Audio Reaction Multiplier: ${((state.params.fractalAudioMultiplier * 10).roundToInt()) / 10.0}",
        value = state.params.fractalAudioMultiplier,
        range = 0.0f..12.0f,
        onChange = { state.updateParams(state.params.copy(fractalAudioMultiplier = it)) },
    )
    LabeledSlider(
        label = "Audio Exponent: ${((state.params.audioExponent * 100).roundToInt()) / 100.0}",
        value = state.params.audioExponent,
        range = 0.5f..2.5f,
        onChange = { state.updateParams(state.params.copy(audioExponent = it)) },
    )

    Text("WayVes Audio DSP Pipeline", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    LabeledSlider(
        label = "Gravity Drop Step: ${((state.params.audioGravity * 10).roundToInt()) / 10.0}",
        value = state.params.audioGravity,
        range = 0.5f..16.0f,
        onChange = { state.updateParams(state.params.copy(audioGravity = it)) },
    )
    LabeledSlider(
        label = "Average Frames: ${state.params.audioAverageFrames}",
        value = state.params.audioAverageFrames.toFloat(),
        range = 1f..16f,
        onChange = { state.updateParams(state.params.copy(audioAverageFrames = it.roundToInt())) },
    )
    ParamSlider("Smooth Factor", state.params.audioSmoothFactor, 0.0f..1.0f) {
        state.updateParams(state.params.copy(audioSmoothFactor = it))
    }
    LabeledSlider(
        label = "Adjacent Bins: ${state.params.audioAdjacentSamples}",
        value = state.params.audioAdjacentSamples.toFloat(),
        range = 0f..8f,
        onChange = { state.updateParams(state.params.copy(audioAdjacentSamples = it.roundToInt())) },
    )
    LabeledSlider(
        label = "FFT Gain Scale: ${((state.params.audioFftScale * 100).roundToInt()) / 100.0}",
        value = state.params.audioFftScale,
        range = 0.25f..3.0f,
        onChange = { state.updateParams(state.params.copy(audioFftScale = it)) },
    )
    LabeledSlider(
        label = "FFT Bass Cutoff: ${(state.params.audioFftCutoff * 100).roundToInt()}%",
        value = state.params.audioFftCutoff,
        range = 0.0f..0.40f,
        onChange = { state.updateParams(state.params.copy(audioFftCutoff = it)) },
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(audioSampleMode = (state.params.audioSampleMode + 1) % 3))
        }) {
            val lbl = when (state.params.audioSampleMode) {
                1 -> "Mode: Peak"
                2 -> "Mode: Hybrid"
                else -> "Mode: Average"
            }
            Text(lbl, fontSize = 11.sp)
        }
        OutlinedButton(onClick = {
            state.updateParams(state.params.copy(audioRoundFormula = (state.params.audioRoundFormula + 1) % 3))
        }) {
            val lbl = when (state.params.audioRoundFormula) {
                1 -> "Curve: Sinusoidal"
                2 -> "Curve: Linear"
                else -> "Curve: Circular"
            }
            Text(lbl, fontSize = 11.sp)
        }
    }
    if (state.params.audioSampleMode == 2) {
        ParamSlider("Hybrid Weight (Avg vs Peak)", state.params.audioHybridWeight, 0.0f..1.0f) {
            state.updateParams(state.params.copy(audioHybridWeight = it))
        }
    }

    Text("9-Point Frequency Sampling (WayVes)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Text(
        text = "Point 0 drives bass sphere pulse; Points 1–8 feed the sorted fractal audio response. Each point has its own step width (Δ).",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF94A3B8),
    )
    val pts = List(9) { i -> state.params.audioSamplePoints.getOrElse(i) { (i + 1) * 0.1f } }
    val diffs = List(9) { i -> state.params.audioSampleDiffs.getOrElse(i) { 0.05f } }
    pts.forEachIndexed { i, v ->
        val role = if (i == 0) "Bass" else "F$i"
        LabeledSlider(
            label = "Point $i ($role): ${((v * 100).roundToInt()) / 100.0}",
            value = v,
            range = 0.0f..1.0f,
            onChange = { next ->
                val updated = pts.toMutableList().apply { set(i, next) }
                state.updateParams(state.params.copy(audioSamplePoints = updated))
            },
        )
        LabeledSlider(
            label = "  Δ$i ($role Width): ${((diffs[i] * 100).roundToInt()) / 100.0}",
            value = diffs[i],
            range = 0.0f..0.25f,
            onChange = { next ->
                val updated = diffs.toMutableList().apply { set(i, next) }
                state.updateParams(state.params.copy(audioSampleDiffs = updated))
            },
        )
    }
    LabeledSlider(
        label = "Set All Δ Widths: ${((diffs[0] * 100).roundToInt()) / 100.0}",
        value = diffs[0],
        range = 0.0f..0.25f,
        onChange = { next ->
            state.updateParams(state.params.copy(audioSampleDiffs = List(9) { next }))
        },
    )
}
