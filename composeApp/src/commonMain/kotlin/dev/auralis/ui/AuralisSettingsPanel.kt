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
internal fun SettingsOverlayPanel(state: AuralisSettingsState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { state.settingsOpen = false }
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = Color(0xF00B1120),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .then(
                    if (state.isGoogleTheme) {
                        Modifier.border(1.5.dp, googleRainbowBrush(state.googlePhase, 0.65f), RoundedCornerShape(24.dp))
                    } else {
                        Modifier.border(1.dp, state.accentColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                    },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = state.resetStatusMessage ?: listOfNotNull(platformDisplayName(), state.nativeStatus).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.resetStatusMessage != null) Color(0xFF34D399) else Color(0xFF94A3B8),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { state.resetConfirmPending = !state.resetConfirmPending },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) { Text("Reset", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = {
                                state.resetConfirmPending = false
                                state.settingsOpen = false
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text("Close", fontSize = 12.sp) }
                    }
                }

                if (state.resetConfirmPending) {
                    Surface(
                        color = Color(0xFF3B0E14),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Reset all settings & stop overlay?",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFECACA),
                                modifier = Modifier.weight(1f),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { state.resetConfirmPending = false },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("Cancel", fontSize = 11.sp) }
                                Button(
                                    onClick = state::resetAllSettings,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) { Text("Confirm Reset", fontSize = 11.sp) }
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SettingsTab.entries.forEach { tab ->
                        val selected = tab == state.activeTab
                        if (selected) {
                            Button(
                                onClick = { state.activeTab = tab },
                                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) { Text(tab.label, maxLines = 1, fontSize = 12.sp) }
                        } else {
                            OutlinedButton(
                                onClick = { state.activeTab = tab },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) { Text(tab.label, maxLines = 1, fontSize = 12.sp) }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    key(state.resetGeneration) {
                        when (state.activeTab) {
                            SettingsTab.DISPLAY -> DisplaySettingsTab(state)
                            SettingsTab.VISUALIZER -> VisualizerSettingsTab(state)
                            SettingsTab.LYRICS -> LyricsSettingsTab(state)
                            SettingsTab.AUDIO -> AudioSettingsTab(state)
                            SettingsTab.ABOUT -> AboutSettingsTab(state)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplaySettingsTab(state: AuralisSettingsState) {
    val onPickBackgroundImage = state.onPickBackgroundImage
    val ambientColors = state.ambientColors
    val overlayStatus = state.overlayStatus
    val onToggleOverlay = state.onToggleOverlay
    val onToggleVisualizer = state.onToggleVisualizer
    val bannerMessage = state.bannerMessage
    val aodStatus = state.aodStatus
    Text("Screen Mode", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DisplayMode.entries.forEach { mode ->
            val selected = mode == state.displayMode
            if (selected) {
                Button(
                    onClick = {
                        state.displayMode = mode
                        state.onDisplayModeChanged(mode)
                        state.persistSettings(nextMode = mode)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(mode.label) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.displayMode = mode
                        state.onDisplayModeChanged(mode)
                        state.persistSettings(nextMode = mode)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(mode.label) }
            }
        }
    }

    Text(
        text = "Background Mode",
        style = MaterialTheme.typography.titleSmall,
        color = Color(0xFFE2E8F0),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BackgroundMode.entries.forEach { bgMode ->
            val selected = bgMode == state.backgroundMode
            if (selected) {
                Button(
                    onClick = {
                        state.backgroundMode = bgMode
                        state.onBackgroundModeChanged(bgMode)
                        state.persistSettings(nextBackgroundMode = bgMode)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(bgMode.label, maxLines = 1, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.backgroundMode = bgMode
                        state.onBackgroundModeChanged(bgMode)
                        state.persistSettings(nextBackgroundMode = bgMode)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(bgMode.label, maxLines = 1, fontSize = 11.sp) }
            }
        }
    }

    if (state.backgroundMode == BackgroundMode.DYNAMIC_SHADER) {
        Text(
            text = "Dynamic Shader Style",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            DynamicShaderStyle.entries.forEach { styleOpt ->
                val selected = styleOpt == state.dynamicShaderStyle
                if (selected) {
                    Button(
                        onClick = {
                            state.dynamicShaderStyle = styleOpt
                            state.persistSettings(nextDynamicShaderStyle = styleOpt)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text(styleOpt.label, maxLines = 1, fontSize = 11.sp) }
                } else {
                    OutlinedButton(
                        onClick = {
                            state.dynamicShaderStyle = styleOpt
                            state.persistSettings(nextDynamicShaderStyle = styleOpt)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text(styleOpt.label, maxLines = 1, fontSize = 11.sp) }
                }
            }
        }
        Text(
            text = if (state.dynamicShaderStyle == DynamicShaderStyle.SYNC_SONG_ART) {
                "Blends top, bottom, left, and right screen glow from matching regions of the song's album art."
            } else {
                "Smoothly blends theme accent colors across the screen with zero wgpu overhead."
            },
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
        )
    }

    if (state.backgroundMode == BackgroundMode.IMAGE) {
        val fileLabel = state.backgroundImagePath.substringAfterLast('/').substringAfterLast('\\')
            .ifBlank { "No image / GIF selected" }
        Text(
            text = "Selected: $fileLabel",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
        )
        OutlinedTextField(
            value = state.backgroundImagePath,
            onValueChange = { nextPath ->
                state.backgroundImagePath = nextPath
                state.persistSettings(nextBackgroundImagePath = nextPath)
            },
            label = { Text("Image or GIF path", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onPickBackgroundImage != null) {
                Button(
                    onClick = onPickBackgroundImage,
                    modifier = Modifier.weight(1f),
                ) { Text("Choose Image / GIF") }
            }
            OutlinedButton(
                onClick = {
                    state.backgroundImagePath = ""
                    state.persistSettings(nextBackgroundImagePath = "")
                },
                enabled = state.backgroundImagePath.isNotBlank(),
            ) { Text("Clear") }
        }
    }

    if (state.backgroundMode == BackgroundMode.SOLID_COLOR) {
        Text(
            text = "Background Color (RGB)",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SolidBgSwatches.forEach { (_, rgb) ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(rgb[0], rgb[1], rgb[2]))
                        .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                        .clickable {
                            state.backgroundColor = rgb
                            state.persistSettings(nextBackgroundColor = rgb)
                        },
                )
            }
        }
        val bgR = state.backgroundColor.getOrElse(0) { 0.02f }.coerceIn(0f, 1f)
        val bgG = state.backgroundColor.getOrElse(1) { 0.03f }.coerceIn(0f, 1f)
        val bgB = state.backgroundColor.getOrElse(2) { 0.06f }.coerceIn(0f, 1f)
        ParamSlider("Bg Red", bgR, 0f..1f) { r ->
            val next = listOf(r, bgG, bgB)
            state.backgroundColor = next
            state.persistSettings(nextBackgroundColor = next)
        }
        ParamSlider("Bg Green", bgG, 0f..1f) { g ->
            val next = listOf(bgR, g, bgB)
            state.backgroundColor = next
            state.persistSettings(nextBackgroundColor = next)
        }
        ParamSlider("Bg Blue", bgB, 0f..1f) { b ->
            val next = listOf(bgR, bgG, b)
            state.backgroundColor = next
            state.persistSettings(nextBackgroundColor = next)
        }
    }

    Text(
        text = "Color Theme & Ambient Tinting",
        style = MaterialTheme.typography.titleSmall,
        color = Color(0xFFE2E8F0),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ColorThemeMode.entries.forEach { theme ->
            val selected = theme == state.colorTheme
            if (selected) {
                Button(
                    onClick = {
                        state.colorTheme = theme
                        state.params = state.params.copy(colorTheme = theme.themeId)
                        state.persistSettings(nextParams = state.params, nextColorTheme = theme)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (theme == ColorThemeMode.GOOGLE) {
                            googleColorAt(state.googlePhase)
                        } else {
                            AuralisColors.primary
                        },
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(theme.label, maxLines = 1, fontSize = 12.sp) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.colorTheme = theme
                        state.params = state.params.copy(colorTheme = theme.themeId)
                        state.persistSettings(nextParams = state.params, nextColorTheme = theme)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(theme.label, maxLines = 1, fontSize = 12.sp) }
            }
        }
    }
    if (state.isGoogleTheme) {
        Text(
            text = "Google Theme applies dynamic rainbow colors across the fluid overlay, background, lyrics, and visualizer.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.ambientTintEnabled) {
            Button(
                onClick = {
                    state.ambientTintEnabled = false
                    state.persistSettings(nextAmbientTint = false)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                modifier = Modifier.weight(1f),
            ) { Text("Ambient Tint: ON", maxLines = 1, fontSize = 11.sp) }
        } else {
            OutlinedButton(
                onClick = {
                    state.ambientTintEnabled = true
                    state.persistSettings(nextAmbientTint = true)
                },
                modifier = Modifier.weight(1f),
            ) { Text("Ambient Tint: OFF", maxLines = 1, fontSize = 11.sp) }
        }
        if (state.ambientSyncVisualizer) {
            Button(
                onClick = {
                    state.ambientSyncVisualizer = false
                    state.persistSettings(nextAmbientSync = false)
                },
                enabled = state.ambientTintEnabled,
                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                modifier = Modifier.weight(1f),
            ) { Text("Sync Visualizer: ON", maxLines = 1, fontSize = 11.sp) }
        } else {
            OutlinedButton(
                onClick = {
                    state.ambientSyncVisualizer = true
                    state.persistSettings(nextAmbientSync = true)
                },
                enabled = state.ambientTintEnabled,
                modifier = Modifier.weight(1f),
            ) { Text("Sync Visualizer: OFF", maxLines = 1, fontSize = 11.sp) }
        }
    }
    if (ambientColors != null) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(ambientColors.primarySrgb))
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
            )
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(ambientColors.secondarySrgb))
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
            )
            Text(
                text = when {
                    state.isGoogleTheme -> "Album art detected (overridden by Google Theme)"
                    state.ambientTintEnabled && state.ambientSyncVisualizer -> "Tinting lyrics, HUD, wash & visualizer from album art"
                    state.ambientTintEnabled -> "Tinting lyrics, HUD & background wash from album art"
                    else -> "Album art colors ready (ambient tinting disabled)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
            )
        }
    }

    Text(
        text = "Max FPS: ${if (state.params.maxFps == 0) "Uncapped" else state.params.maxFps}",
        style = MaterialTheme.typography.titleSmall,
        color = Color(0xFFE2E8F0),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FpsOptions.forEach { fps ->
            val active = state.params.maxFps == fps
            if (active) {
                Button(
                    onClick = { state.updateParams(state.params.copy(maxFps = fps)) },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text("$fps") }
            } else {
                OutlinedButton(
                    onClick = { state.updateParams(state.params.copy(maxFps = fps)) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text("$fps") }
            }
        }
    }
    Text(
        text = "Tip: Choose NCS Lite in the Visualizer tab for ultra-low GPU/battery use on budget devices.",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF94A3B8),
    )

    if (onToggleOverlay != null || overlayStatus != null) {
        Spacer(Modifier.height(4.dp))
        Text("Background Fluid Edge Overlay", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
        if (overlayStatus != null) {
            Text(overlayStatus, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
        }
        if (onToggleOverlay != null) {
            Button(
                onClick = onToggleOverlay,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.overlayEnabled) Color(0xFFDC2626) else AuralisColors.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.overlayEnabled) "Disable Background Overlay" else "Enable Background Fluid Edge Overlay")
            }
            Text("Active Overlay Edges", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val edgeItems = listOf(
                    Triple("Top", state.overlayEdges.top) { state.overlayEdges.copy(top = !state.overlayEdges.top) },
                    Triple("Bottom", state.overlayEdges.bottom) { state.overlayEdges.copy(bottom = !state.overlayEdges.bottom) },
                    Triple("Left", state.overlayEdges.left) { state.overlayEdges.copy(left = !state.overlayEdges.left) },
                    Triple("Right", state.overlayEdges.right) { state.overlayEdges.copy(right = !state.overlayEdges.right) },
                )
                edgeItems.forEach { (label, active, toggle) ->
                    if (active) {
                        Button(
                            onClick = {
                                val next = toggle()
                                state.overlayEdges = next
                                state.onOverlayEdgesChanged(next)
                                state.persistSettings(nextOverlayEdges = next)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f),
                        ) { Text(label, maxLines = 1) }
                    } else {
                        OutlinedButton(
                            onClick = {
                                val next = toggle()
                                state.overlayEdges = next
                                state.onOverlayEdgesChanged(next)
                                state.persistSettings(nextOverlayEdges = next)
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f),
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }
        }
    }

    if (onToggleVisualizer != null) {
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = { onToggleVisualizer(state.params) },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.visualizerRunning) Color(0xFFDC2626) else AuralisColors.primary,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.visualizerRunning) "Stop Desktop GPU Visualizer" else "Launch Desktop GPU Visualizer")
        }
    }

    if (bannerMessage != null) {
        PermissionCard(
            message = bannerMessage,
            actionLabel = state.bannerActionLabel,
            onAction = state.onBannerAction,
        )
    }

    Spacer(Modifier.height(4.dp))
    Text("Always-On Display (AOD) & Lock Screen", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    if (aodStatus != null) {
        Text(aodStatus, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
    }
    Button(
        onClick = {
            val next = !state.aodEnabled
            state.aodEnabled = next
            state.onAodSettingsChanged(next, state.aodTimeoutSeconds, state.aodMouseAction)
            state.persistSettings(nextAodEnabled = next)
        },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (state.aodEnabled) Color(0xFFDC2626) else AuralisColors.primary,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (state.aodEnabled) "Disable AOD / Lock-Screen Trigger" else "Enable AOD / Lock-Screen Trigger")
    }
    Text("Idle Timeout (Auto Re-Appear)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(15, 30, 60, 120, 300).forEach { sec ->
            val active = state.aodTimeoutSeconds == sec
            val label = if (sec < 60) "${sec}s" else "${sec / 60}m"
            if (active) {
                Button(
                    onClick = {
                        state.aodTimeoutSeconds = sec
                        state.onAodSettingsChanged(state.aodEnabled, sec, state.aodMouseAction)
                        state.persistSettings(nextAodTimeoutSeconds = sec)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.aodTimeoutSeconds = sec
                        state.onAodSettingsChanged(state.aodEnabled, sec, state.aodMouseAction)
                        state.persistSettings(nextAodTimeoutSeconds = sec)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, fontSize = 11.sp) }
            }
        }
    }
    Text("On Mouse Move / Tap During AOD", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        AodMouseAction.entries.forEach { act ->
            val active = state.aodMouseAction == act
            if (active) {
                Button(
                    onClick = {
                        state.aodMouseAction = act
                        state.onAodSettingsChanged(state.aodEnabled, state.aodTimeoutSeconds, act)
                        state.persistSettings(nextAodMouseAction = act)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(act.label, maxLines = 1, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.aodMouseAction = act
                        state.onAodSettingsChanged(state.aodEnabled, state.aodTimeoutSeconds, act)
                        state.persistSettings(nextAodMouseAction = act)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(act.label, maxLines = 1, fontSize = 11.sp) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsSettingsTab(state: AuralisSettingsState) {
    val trackState = state.trackState
    Text("Status: ${state.lyricsStatus}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE2E8F0))
    if (trackState != null) {
        Text(
            text = "Playback: ${if (trackState.isPlaying) "PLAYING" else "PAUSED"} • ${formatTime(state.livePosMs)}",
            style = MaterialTheme.typography.bodySmall,
            color = state.accentColor,
        )
    }
    Text(
        text = "Tip: Tap any lyric line or individual word on the main screen to seek playback to that moment. Tap empty space for playback controls.",
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF94A3B8),
    )
    Text("Lyrics Style", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LyricsStyle.entries.forEach { style ->
            val selected = style == state.lyricsStyle
            if (selected) {
                Button(
                    onClick = {
                        state.lyricsStyle = style
                        state.persistSettings(nextStyle = style)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(style.label, maxLines = 1, fontSize = 11.sp) }
            } else {
                OutlinedButton(
                    onClick = {
                        state.lyricsStyle = style
                        state.persistSettings(nextStyle = style)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(style.label, maxLines = 1, fontSize = 11.sp) }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = {
                val next = !state.ambientTintEnabled
                state.ambientTintEnabled = next
                state.persistSettings(nextAmbientTint = next)
            },
            modifier = Modifier.weight(1f),
        ) {
            Text(
                if (state.ambientTintEnabled) "Ambient Tint: ON" else "Ambient Tint: OFF",
                maxLines = 1,
                fontSize = 11.sp,
            )
        }
        OutlinedButton(
            onClick = {
                val next = !state.ambientSyncVisualizer
                state.ambientSyncVisualizer = next
                state.persistSettings(nextAmbientSync = next)
            },
            enabled = state.ambientTintEnabled,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                if (state.ambientSyncVisualizer) "Sync Viz: ON" else "Sync Viz: OFF",
                maxLines = 1,
                fontSize = 11.sp,
            )
        }
    }
    LabeledSlider(
        label = "Font Size: ${(state.lyricFontScale * 100).roundToInt()}%",
        value = state.lyricFontScale,
        range = 0.75f..1.45f,
        onChange = {
            state.lyricFontScale = it
            state.persistSettings(nextFontScale = it)
        },
    )
    LabeledSlider(
        label = "Background Scrim: ${(state.scrimOpacity * 100).roundToInt()}%",
        value = state.scrimOpacity,
        range = 0.0f..0.75f,
        onChange = {
            state.scrimOpacity = it
            state.persistSettings(nextScrim = it)
        },
    )
    LabeledSlider(
        label = "Inactive Lines Blur: ${(state.inactiveBlurDp * 10).roundToInt() / 10.0} dp",
        value = state.inactiveBlurDp,
        range = 0f..14f,
        onChange = {
            state.inactiveBlurDp = it
            state.persistSettings(nextBlur = it)
        },
    )
    Text(
        text = "Manual Offset: ${formatOffset(state.syncOffsetMs)}",
        style = MaterialTheme.typography.titleSmall,
        color = Color(0xFFE2E8F0),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { state.syncOffsetMs -= 2_000L }) { Text("-2s") }
        OutlinedButton(onClick = { state.syncOffsetMs -= 500L }) { Text("-0.5s") }
        OutlinedButton(onClick = { state.syncOffsetMs = 0L }) { Text("0s") }
        OutlinedButton(onClick = { state.syncOffsetMs += 500L }) { Text("+0.5s") }
        OutlinedButton(onClick = { state.syncOffsetMs += 2_000L }) { Text("+2s") }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Lyrics Cache: ${state.cacheEntryCount} saved",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8),
        )
        OutlinedButton(
            onClick = {
                state.lyricsRepo.clearCache()
                state.cacheEntryCount = 0
            },
        ) { Text("Clear Cache") }
    }
}

@Composable
private fun AudioSettingsTab(state: AuralisSettingsState) {
    val onAudioAction = state.onAudioAction
    val audioActionLabel = state.audioActionLabel
    val bannerMessage = state.bannerMessage
    Text(
        text = state.audioStatus ?: "Using platform default audio source.",
        style = MaterialTheme.typography.bodyMedium,
        color = Color(0xFFE2E8F0),
    )
    Text(
        text = "Visualizer stays calm when playback is paused and reacts only to live audio.",
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF94A3B8),
    )
    if (audioActionLabel != null && onAudioAction != null) {
        Button(onClick = onAudioAction, modifier = Modifier.fillMaxWidth()) {
            Text(audioActionLabel)
        }
    }
    if (bannerMessage != null) {
        PermissionCard(
            message = bannerMessage,
            actionLabel = state.bannerActionLabel,
            onAction = state.onBannerAction,
        )
    }
}

@Composable
private fun AboutSettingsTab(state: AuralisSettingsState) {
    val styleLabel = StyleOptions.firstOrNull { it.first == state.params.visualizerStyle }?.second ?: "Custom"
    Text("About Auralis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
    Text(
        text = "Version: ${state.appVersion}\nPlatform: ${platformDisplayName()}",
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFFCBD5E1),
    )
    Spacer(Modifier.height(4.dp))
    Text("GPU API & Status", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Surface(
        color = Color(0xFF0F172A),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = state.nativeStatus ?: "GPU status unavailable",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF38BDF8),
            )
            Text(
                text = "Visualizer Style: $styleLabel • Max FPS: ${if (state.params.maxFps == 0) "Uncapped" else state.params.maxFps}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
            )
            Text(
                text = "Background: ${state.backgroundMode.label}" +
                    if (state.backgroundMode == BackgroundMode.DYNAMIC_SHADER) " (${state.dynamicShaderStyle.label})" else "",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
            )
            Text(
                text = "Color Theme: ${state.colorTheme.label} • Overlay: ${if (state.overlayEnabled) "Active" else "Off"}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Text("Help & Controls", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Text(
        text = "• Tap any non-interactive area or top-right corner to show the HUD & Settings button.\n" +
            "• Tap any lyric line or word to seek playback.\n" +
            "• Desktop shortcuts: F11 toggles fullscreen; Esc exits fullscreen or stops the overlay.\n" +
            "• Android audio: uses internal AudioPlaybackCapture only (never the microphone).\n" +
            "• Low-end devices: pick NCS Lite or Fluid Edge, or switch Background to Dynamic Shader.",
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF94A3B8),
    )
    Spacer(Modifier.height(4.dp))
    Text("About Auralis", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
    Text(
        text = "Auralis 0.2.0 — Clean Release Edition\n" +
            "Single-pass NCS Lite, Fluid Edge, Prism Ring & Navier-Stokes Fluid visualizers paired with word-by-word synced lyrics.\n" +
            "Built with Rust, wgpu, rustfft, Kotlin Multiplatform & Compose Multiplatform.",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF94A3B8),
    )
}
