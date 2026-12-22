package dev.auralis.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.auralis.core.lyrics.LrcParser
import dev.auralis.core.lyrics.LrclibLyricsRepository
import dev.auralis.core.lyrics.LyricsResult
import dev.auralis.core.model.AppSettings
import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.PresetId
import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.MediaSessionBridge
import dev.auralis.core.platform.monotonicTimeMs
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val AuralisColors = darkColorScheme(
    primary = Color(0xFF0D94FA),
    secondary = Color(0xFF4F46E5),
    background = Color(0xFF03050A),
    surface = Color(0xFF0C1220),
    onPrimary = Color.White,
    onBackground = Color(0xFFE5EEFF),
    onSurface = Color(0xFFE5EEFF),
)

private val FpsOptions = listOf(30, 60, 90, 120, 144)

private val StyleOptions = listOf(
    0 to "NCS Sphere",
    1 to "Fluid Edge",
    2 to "Sphere + Edge",
)

private val ColorSwatches = listOf(
    "Blue" to listOf(0.008f, 0.28f, 1.0f),
    "Cyan" to listOf(0.0f, 0.72f, 1.0f),
    "Violet" to listOf(0.45f, 0.12f, 1.0f),
    "Crimson" to listOf(1.0f, 0.08f, 0.22f),
    "Emerald" to listOf(0.04f, 0.85f, 0.42f),
    "Amber" to listOf(1.0f, 0.50f, 0.04f),
    "Ice" to listOf(0.75f, 0.88f, 1.0f),
)

enum class DisplayMode(val label: String) {
    LYRICS_AND_VISUALIZER("Lyrics + Visualizer"),
    LYRICS_ONLY("Lyrics Only"),
    VISUALIZER_ONLY("Visualizer Only"),
}

private enum class SettingsTab(val label: String) {
    DISPLAY("Display"),
    VISUALIZER("Visualizer"),
    LYRICS("Lyrics"),
    AUDIO("Audio"),
}

@Composable
fun AuralisApp(
    initialParams: NcsParams = PresetId.FLUID_EDGE.toParams(),
    initialDisplayMode: DisplayMode = DisplayMode.LYRICS_AND_VISUALIZER,
    initialInactiveBlurDp: Float = 4.5f,
    initialPreset: PresetId = PresetId.FLUID_EDGE,
    mediaBridge: MediaSessionBridge? = null,
    visualizerRunning: Boolean = false,
    nativeStatus: String? = null,
    bannerMessage: String? = null,
    bannerActionLabel: String? = null,
    onBannerAction: (() -> Unit)? = null,
    audioStatus: String? = null,
    audioActionLabel: String? = null,
    onAudioAction: (() -> Unit)? = null,
    overlayEnabled: Boolean = false,
    overlayStatus: String? = null,
    onToggleOverlay: (() -> Unit)? = null,
    onPlayingChanged: (Boolean) -> Unit = {},
    visualizerSlot: (@Composable (Modifier) -> Unit)? = null,
    onParamsChanged: (NcsParams) -> Unit = {},
    onAppSettingsChanged: (AppSettings) -> Unit = {},
    onToggleVisualizer: ((NcsParams) -> Unit)? = null,
) {
    val lyricsRepo = remember { LrclibLyricsRepository() }
    val trackState: TrackInfo? = if (mediaBridge != null) {
        mediaBridge.currentTrack.collectAsState().value
    } else {
        null
    }

    var selectedPreset by remember { mutableStateOf(initialPreset) }
    var params by remember { mutableStateOf(initialParams) }
    var displayMode by remember { mutableStateOf(initialDisplayMode) }
    var settingsOpen by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(SettingsTab.DISPLAY) }
    var inactiveBlurDp by remember { mutableStateOf(initialInactiveBlurDp) }

    fun persistSettings(
        nextParams: NcsParams = params,
        nextMode: DisplayMode = displayMode,
        nextBlur: Float = inactiveBlurDp,
        nextPreset: PresetId = selectedPreset,
    ) {
        onAppSettingsChanged(
            AppSettings(
                params = nextParams,
                displayModeName = nextMode.name,
                inactiveBlurDp = nextBlur,
                selectedPresetName = nextPreset.name,
            ),
        )
    }

    // Top-right corner settings icon auto-hide state.
    var cornerIconVisible by remember { mutableStateOf(false) }
    var cornerTouchNonce by remember { mutableIntStateOf(0) }

    var lyricsResult by remember { mutableStateOf<LyricsResult?>(null) }
    var lyricsStatus by remember { mutableStateOf("Play a song to load synced lyrics") }
    var nowMs by remember { mutableLongStateOf(monotonicTimeMs()) }
    var syncOffsetMs by remember { mutableLongStateOf(0L) }

    fun updateParams(next: NcsParams, nextPreset: PresetId = selectedPreset) {
        params = next
        onParamsChanged(next)
        persistSettings(nextParams = next, nextPreset = nextPreset)
    }

    fun revealCornerSettings() {
        cornerIconVisible = true
        cornerTouchNonce += 1
    }

    // Auto-hide the corner settings icon after 3.5s of inactivity.
    LaunchedEffect(cornerTouchNonce, settingsOpen) {
        if (settingsOpen) {
            cornerIconVisible = false
            return@LaunchedEffect
        }
        if (cornerIconVisible) {
            delay(3_500L)
            cornerIconVisible = false
        }
    }

    // Notify host (Android native renderer / audio bridge) whenever playback state flips.
    val isPlaying = trackState?.isPlaying == true
    LaunchedEffect(isPlaying) {
        onPlayingChanged(isPlaying)
    }

    // Fetch word-by-word lyrics & reset manual offset whenever the active track changes.
    val trackKey = trackState?.let { "${it.artist}|${it.title}" }.orEmpty()
    LaunchedEffect(trackKey) {
        syncOffsetMs = 0L
        val current = trackState
        if (current == null || current.title.isBlank()) {
            lyricsResult = null
            lyricsStatus = if (mediaBridge == null) {
                "Media bridge not active on this platform yet"
            } else {
                "Play a song to load synced lyrics"
            }
            return@LaunchedEffect
        }
        lyricsStatus = "Fetching lyrics for ${current.title}..."
        val fetched = lyricsRepo.fetchLyrics(current)
        lyricsResult = fetched
        lyricsStatus = when {
            fetched == null -> "No lyrics found"
            fetched.isInstrumental -> "Instrumental • ${fetched.source}"
            fetched.isWordSynced -> "Word-by-word sync • ${fetched.source}"
            fetched.isSynced -> "Line sync (word-interpolated) • ${fetched.source}"
            else -> "Unsynced lyrics • ${fetched.source}"
        }
    }

    // High-resolution monotonic clock tick for smooth word-by-word fill.
    LaunchedEffect(isPlaying) {
        while (true) {
            nowMs = monotonicTimeMs()
            delay(if (isPlaying) 50L else 400L)
        }
    }

    val basePosMs = trackState?.interpolatedPositionMs(nowMs) ?: 0L
    val livePosMs = (basePosMs + syncOffsetMs).coerceAtLeast(0L)
    val activeLineIdx = remember(lyricsResult, livePosMs) {
        val res = lyricsResult
        if (res != null && res.isSynced) LrcParser.activeLineIndex(res.lines, livePosMs) else -1
    }

    val accentColor = remember(params.color) {
        val r = params.color.getOrElse(0) { 0.05f }.coerceIn(0f, 1f)
        val g = params.color.getOrElse(1) { 0.58f }.coerceIn(0f, 1f)
        val b = params.color.getOrElse(2) { 0.98f }.coerceIn(0f, 1f)
        lerp(Color(r, g, b), Color(0xFF38BDF8), 0.35f)
    }

    fun seekToPosition(targetMs: Long) {
        val clamped = targetMs.coerceAtLeast(0L)
        if (trackState?.hasReliablePosition == true && mediaBridge != null) {
            mediaBridge.seekTo(clamped)
            syncOffsetMs = 0L
            nowMs = monotonicTimeMs()
        } else {
            mediaBridge?.seekTo(clamped)
            syncOffsetMs = clamped - basePosMs
        }
    }

    val showVisualizer = displayMode != DisplayMode.LYRICS_ONLY
    val showLyrics = displayMode != DisplayMode.VISUALIZER_ONLY

    MaterialTheme(colorScheme = AuralisColors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuralisColors.background),
        ) {
            // 1. Fullscreen Background Layer: Live GPU Visualizer or Ambient Gradient
            if (showVisualizer && visualizerSlot != null) {
                visualizerSlot(Modifier.fillMaxSize())
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = if (showVisualizer) 0.28f else 0.16f),
                                    Color(0xFF040812),
                                    Color(0xFF020308),
                                ),
                            ),
                        ),
                )
            }

            // Subtle readability scrim when lyrics float directly over the visualizer.
            if (showLyrics && showVisualizer && visualizerSlot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f)),
                )
            }

            // 2. Fullscreen Lyrics Overlay Layer
            if (showLyrics) {
                LyricsOverlayStage(
                    trackState = trackState,
                    lyricsResult = lyricsResult,
                    lyricsStatus = lyricsStatus,
                    activeLineIdx = activeLineIdx,
                    livePosMs = livePosMs,
                    inactiveBlurDp = inactiveBlurDp,
                    accentColor = accentColor,
                    onSeek = ::seekToPosition,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 3. Invisible Top-Right Touch Hotspot to reveal the auto-hiding Settings icon
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(96.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { revealCornerSettings() },
            )

            // 4. Dynamically Appearing Top-Right Settings Icon
            AnimatedVisibility(
                visible = cornerIconVisible && !settingsOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0C1220))
                        .border(1.dp, accentColor.copy(alpha = 0.6f), CircleShape)
                        .clickable {
                            cornerIconVisible = false
                            settingsOpen = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "⚙",
                        fontSize = 22.sp,
                        color = Color.White,
                    )
                }
            }

            // 5. Categorized Tabbed Settings Overlay
            AnimatedVisibility(
                visible = settingsOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { settingsOpen = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = Color(0xF20C1220),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(20.dp)
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .fillMaxHeight(0.84f)
                            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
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
                                Column {
                                    Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = listOfNotNull(platformDisplayName(), nativeStatus).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                    )
                                }
                                OutlinedButton(onClick = { settingsOpen = false }) {
                                    Text("Close")
                                }
                            }

                            // Categorized Tab Bar
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SettingsTab.entries.forEach { tab ->
                                    val selected = tab == activeTab
                                    if (selected) {
                                        Button(
                                            onClick = { activeTab = tab },
                                            colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f),
                                        ) { Text(tab.label, maxLines = 1, fontSize = 12.sp) }
                                    } else {
                                        OutlinedButton(
                                            onClick = { activeTab = tab },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f),
                                        ) { Text(tab.label, maxLines = 1, fontSize = 12.sp) }
                                    }
                                }
                            }

                            // Active Tab Body
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                when (activeTab) {
                                    SettingsTab.DISPLAY -> {
                                        Text("Screen Mode", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            DisplayMode.entries.forEach { mode ->
                                                val selected = mode == displayMode
                                                if (selected) {
                                                    Button(
                                                        onClick = {
                                                            displayMode = mode
                                                            persistSettings(nextMode = mode)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) { Text(mode.label) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            displayMode = mode
                                                            persistSettings(nextMode = mode)
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) { Text(mode.label) }
                                                }
                                            }
                                        }

                                        Text(
                                            text = "Max FPS: ${if (params.maxFps == 0) "Uncapped" else params.maxFps}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color(0xFFE2E8F0),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FpsOptions.forEach { fps ->
                                                val active = params.maxFps == fps
                                                if (active) {
                                                    Button(
                                                        onClick = { updateParams(params.copy(maxFps = fps)) },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text("$fps") }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = { updateParams(params.copy(maxFps = fps)) },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text("$fps") }
                                                }
                                            }
                                        }

                                        if (onToggleOverlay != null) {
                                            Spacer(Modifier.height(4.dp))
                                            Text("Background Fluid Edge Overlay", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                            if (overlayStatus != null) {
                                                Text(overlayStatus, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                                            }
                                            Button(
                                                onClick = onToggleOverlay,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (overlayEnabled) Color(0xFFDC2626) else AuralisColors.primary,
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(if (overlayEnabled) "Disable Background Overlay" else "Enable Background Fluid Edge Overlay")
                                            }
                                        }

                                        if (onToggleVisualizer != null) {
                                            Spacer(Modifier.height(4.dp))
                                            Button(
                                                onClick = { onToggleVisualizer(params) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (visualizerRunning) Color(0xFFDC2626) else AuralisColors.primary,
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(if (visualizerRunning) "Stop Desktop GPU Visualizer" else "Launch Desktop GPU Visualizer")
                                            }
                                        }

                                        if (bannerMessage != null) {
                                            PermissionCard(
                                                message = bannerMessage,
                                                actionLabel = bannerActionLabel,
                                                onAction = onBannerAction,
                                            )
                                        }
                                    }

                                    SettingsTab.VISUALIZER -> {
                                        Text("Visualizer Style", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StyleOptions.forEach { (styleId, label) ->
                                                val selected = params.visualizerStyle == styleId
                                                if (selected) {
                                                    Button(
                                                        onClick = { updateParams(params.copy(visualizerStyle = styleId)) },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(label, maxLines = 1, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = { updateParams(params.copy(visualizerStyle = styleId)) },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(label, maxLines = 1, fontSize = 11.sp) }
                                                }
                                            }
                                        }

                                        Text("Color", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            ColorSwatches.forEach { (_, rgb) ->
                                                val swatchCol = Color(rgb[0], rgb[1], rgb[2])
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(swatchCol)
                                                        .border(
                                                            width = 1.5.dp,
                                                            color = Color.White.copy(alpha = 0.65f),
                                                            shape = CircleShape,
                                                        )
                                                        .clickable {
                                                            val glow = rgb.map { (it * 0.78f).coerceIn(0f, 1f) }
                                                            updateParams(params.copy(color = rgb, glowColor = glow))
                                                        },
                                                )
                                            }
                                        }
                                        val curR = params.color.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
                                        val curG = params.color.getOrElse(1) { 0.28f }.coerceIn(0f, 1f)
                                        val curB = params.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
                                        ParamSlider("Red", curR, 0f..1f) { r ->
                                            val next = listOf(r, curG, curB)
                                            updateParams(params.copy(color = next, glowColor = next.map { it * 0.78f }))
                                        }
                                        ParamSlider("Green", curG, 0f..1f) { g ->
                                            val next = listOf(curR, g, curB)
                                            updateParams(params.copy(color = next, glowColor = next.map { it * 0.78f }))
                                        }
                                        ParamSlider("Blue", curB, 0f..1f) { b ->
                                            val next = listOf(curR, curG, b)
                                            updateParams(params.copy(color = next, glowColor = next.map { it * 0.78f }))
                                        }

                                        Text("Presets", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            PresetId.entries.forEach { preset ->
                                                val active = preset == selectedPreset
                                                if (active) {
                                                    Button(
                                                        onClick = {
                                                            selectedPreset = preset
                                                            updateParams(
                                                                preset.toParams().copy(
                                                                    maxFps = params.maxFps,
                                                                    color = params.color,
                                                                    glowColor = params.glowColor,
                                                                ),
                                                                nextPreset = preset,
                                                            )
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(preset.displayName, fontSize = 12.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            selectedPreset = preset
                                                            updateParams(
                                                                preset.toParams().copy(
                                                                    maxFps = params.maxFps,
                                                                    color = params.color,
                                                                    glowColor = params.glowColor,
                                                                ),
                                                                nextPreset = preset,
                                                            )
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(preset.displayName, fontSize = 12.sp) }
                                                }
                                            }
                                        }

                                        ParamSlider("Particle Density", params.particleDensity, 0.2f..2.0f) {
                                            updateParams(params.copy(particleDensity = it))
                                        }
                                        ParamSlider("Glow Intensity", params.glowIntensity, 0.0f..2.5f) {
                                            updateParams(params.copy(glowIntensity = it))
                                        }
                                        ParamSlider("Sphere Radius", params.sphereRadiusRatio, 0.25f..0.92f) {
                                            updateParams(params.copy(sphereRadiusRatio = it))
                                        }
                                        ParamSlider("Sphere Feather", params.sphereFeather, 0.08f..0.95f) {
                                            updateParams(params.copy(sphereFeather = it))
                                        }
                                        ParamSlider("Audio Reaction", params.fractalAudioMultiplier, 0.0f..3.0f) {
                                            updateParams(params.copy(fractalAudioMultiplier = it))
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = {
                                                updateParams(params.copy(gridType = if (params.gridType == 0) 1 else 0))
                                            }) {
                                                Text(if (params.gridType == 0) "Grid: Flat Sheet" else "Grid: Polar Rings")
                                            }
                                            OutlinedButton(onClick = {
                                                updateParams(params.copy(colorTracking = !params.colorTracking))
                                            }) {
                                                Text(if (params.colorTracking) "ColorTrack: ON" else "ColorTrack: OFF")
                                            }
                                        }
                                    }

                                    SettingsTab.LYRICS -> {
                                        Text("Status: $lyricsStatus", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE2E8F0))
                                        if (trackState != null) {
                                            Text(
                                                text = "Playback: ${if (trackState.isPlaying) "PLAYING" else "PAUSED"} • ${formatTime(livePosMs)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = accentColor,
                                            )
                                        }
                                        Text(
                                            text = "Tip: Tap any lyric line or individual word on the main screen to seek playback to that moment.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF94A3B8),
                                        )
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "Inactive Lines Blur: ${(inactiveBlurDp * 10).roundToInt() / 10.0} dp",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFFCBD5E1),
                                            )
                                            Slider(
                                                value = inactiveBlurDp,
                                                onValueChange = {
                                                    inactiveBlurDp = it
                                                    persistSettings(nextBlur = it)
                                                },
                                                valueRange = 0f..14f,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        Text(
                                            text = "Manual Offset: ${formatOffset(syncOffsetMs)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color(0xFFE2E8F0),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(onClick = { syncOffsetMs -= 2_000L }) { Text("-2s") }
                                            OutlinedButton(onClick = { syncOffsetMs -= 500L }) { Text("-0.5s") }
                                            OutlinedButton(onClick = { syncOffsetMs = 0L }) { Text("0s") }
                                            OutlinedButton(onClick = { syncOffsetMs += 500L }) { Text("+0.5s") }
                                            OutlinedButton(onClick = { syncOffsetMs += 2_000L }) { Text("+2s") }
                                        }
                                    }

                                    SettingsTab.AUDIO -> {
                                        Text(
                                            text = audioStatus ?: "Using platform default audio source.",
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
                                                actionLabel = bannerActionLabel,
                                                onAction = onBannerAction,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsOverlayStage(
    trackState: TrackInfo?,
    lyricsResult: LyricsResult?,
    lyricsStatus: String,
    activeLineIdx: Int,
    livePosMs: Long,
    inactiveBlurDp: Float,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (trackState != null && trackState.title.isNotBlank()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = trackState.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = listOfNotNull(
                        trackState.artist.takeIf { it.isNotBlank() },
                        if (trackState.isPlaying) formatTime(livePosMs) else "Paused",
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB8C7E0),
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Text(
                text = lyricsStatus,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
            )
        }

        if (lyricsResult?.isInstrumental == true && trackState != null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = trackState.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOfNotNull(
                            trackState.artist.takeIf { it.isNotBlank() },
                            "Instrumental",
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1),
                    )
                }
            }
        } else {
            val lines = lyricsResult?.lines.orEmpty()
            val listState = rememberLazyListState()

            if (lines.isNotEmpty()) {
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    // With symmetric top/bottom padding of ~half viewport minus half active pill,
                    // `animateScrollToItem(activeLineIdx, 0)` places EVERY active line dead-center
                    // vertically (no buggy negative scrollOffset clamping).
                    val centerPad = (maxHeight / 2f - 44.dp).coerceAtLeast(80.dp)

                    LaunchedEffect(activeLineIdx, lines.size) {
                        if (activeLineIdx in lines.indices) {
                            listState.animateScrollToItem(index = activeLineIdx, scrollOffset = 0)
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = centerPad),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val isActive = index == activeLineIdx
                            val dist = if (activeLineIdx >= 0) abs(index - activeLineIdx) else 1
                            val targetAlpha = when {
                                isActive -> 1.0f
                                dist == 1 -> 0.58f
                                dist == 2 -> 0.36f
                                else -> 0.20f
                            }
                            val targetBlur = when {
                                isActive || inactiveBlurDp <= 0.1f -> 0.dp
                                dist == 1 -> (inactiveBlurDp * 0.45f).dp
                                dist == 2 -> (inactiveBlurDp * 0.78f).dp
                                else -> inactiveBlurDp.dp
                            }
                            val animatedBlur by animateDpAsState(
                                targetValue = targetBlur,
                                animationSpec = tween(durationMillis = 220),
                            )
                            val animatedAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(durationMillis = 220),
                            )

                            if (isActive && lyricsResult?.isSynced == true) {
                                LiquidCrystalActivePill(
                                    line = line,
                                    positionMs = livePosMs,
                                    accentColor = accentColor,
                                    onSeek = onSeek,
                                )
                            } else {
                                Text(
                                    text = line.text.ifBlank { "♪" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFFE2E8F0),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (animatedBlur > 0.2.dp) Modifier.blur(animatedBlur) else Modifier)
                                        .alpha(animatedAlpha)
                                        .clickable(enabled = lyricsResult?.isSynced == true) {
                                            onSeek(line.timestampMs)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            } else if (trackState != null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = lyricsStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiquidCrystalActivePill(
    line: LyricLine,
    positionMs: Long,
    accentColor: Color,
    onSeek: (Long) -> Unit,
) {
    val lineDuration = (line.endTimeMs - line.timestampMs).coerceAtLeast(1L)
    val lineProgress = ((positionMs - line.timestampMs).toFloat() / lineDuration).coerceIn(0f, 1f)
    val pillShape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clip(pillShape)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF0E121B).copy(alpha = 0.58f),
                        accentColor.copy(alpha = 0.22f + lineProgress * 0.14f),
                        Color(0xFF0E121B).copy(alpha = 0.58f),
                    ),
                ),
                shape = pillShape,
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.46f),
                        accentColor.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.10f),
                    ),
                ),
                shape = pillShape,
            )
            .clickable { onSeek(line.timestampMs) }
            .padding(horizontal = 22.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (line.words.isEmpty()) {
            Text(
                text = line.text.ifBlank { "♪" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                line.words.forEach { word ->
                    val isWordActive = positionMs >= word.startTimeMs && positionMs < word.endTimeMs
                    val isWordDone = positionMs >= word.endTimeMs
                    val lift by animateDpAsState(
                        targetValue = if (isWordActive) (-2.5).dp else 0.dp,
                        animationSpec = tween(durationMillis = 120),
                    )
                    val scale by animateFloatAsState(
                        targetValue = if (isWordActive) 1.07f else 1.0f,
                        animationSpec = tween(durationMillis = 120),
                    )
                    val wordColor = when {
                        isWordDone -> Color.White
                        isWordActive -> Color.White
                        else -> Color.White.copy(alpha = 0.36f)
                    }
                    val weight = if (isWordActive || isWordDone) FontWeight.Bold else FontWeight.Medium
                    Text(
                        text = word.text,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = weight,
                        color = wordColor,
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = with(this) { lift.toPx() }
                                scaleX = scale
                                scaleY = scale
                            }
                            .clickable { onSeek(word.startTimeMs) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Surface(
        color = Color(0xFF1E293B),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE2E8F0),
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "$label: ${(value * 100).roundToInt()}%",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

private fun formatOffset(ms: Long): String {
    val sec = ms / 1000.0
    val sign = if (ms > 0) "+" else ""
    return "$sign${((sec * 10).roundToInt() / 10.0)}s"
}
