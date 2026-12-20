package dev.auralis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.auralis.core.lyrics.LrcParser
import dev.auralis.core.lyrics.LrclibLyricsRepository
import dev.auralis.core.lyrics.LyricsResult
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
    background = Color(0xFF060913),
    surface = Color(0xFF0E1424),
    onPrimary = Color.White,
    onBackground = Color(0xFFE5EEFF),
    onSurface = Color(0xFFE5EEFF),
)

private val FpsOptions = listOf(30, 60, 90, 120, 144)

@Composable
fun AuralisApp(
    initialParams: NcsParams = PresetId.FLUID_EDGE.toParams(),
    mediaBridge: MediaSessionBridge? = null,
    visualizerRunning: Boolean = false,
    nativeStatus: String? = null,
    bannerMessage: String? = null,
    bannerActionLabel: String? = null,
    onBannerAction: (() -> Unit)? = null,
    visualizerSlot: (@Composable (Modifier) -> Unit)? = null,
    onParamsChanged: (NcsParams) -> Unit = {},
    onToggleVisualizer: ((NcsParams) -> Unit)? = null,
) {
    val lyricsRepo = remember { LrclibLyricsRepository() }
    val trackState: TrackInfo? = if (mediaBridge != null) {
        mediaBridge.currentTrack.collectAsState().value
    } else {
        null
    }

    var selectedPreset by remember { mutableStateOf(PresetId.FLUID_EDGE) }
    var params by remember { mutableStateOf(initialParams) }
    var lyricsResult by remember { mutableStateOf<LyricsResult?>(null) }
    var lyricsStatus by remember { mutableStateOf("Play a song to load synced lyrics") }
    var nowMs by remember { mutableLongStateOf(monotonicTimeMs()) }
    var syncOffsetMs by remember { mutableLongStateOf(0L) }

    fun updateParams(next: NcsParams) {
        params = next
        onParamsChanged(next)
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
                "Play a song (Spotify, YouTube Music, SimpMusic, VLC, etc.) to load synced lyrics"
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
    LaunchedEffect(trackState?.isPlaying) {
        while (true) {
            nowMs = monotonicTimeMs()
            delay(if (trackState?.isPlaying == true) 50L else 400L)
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

    MaterialTheme(colorScheme = AuralisColors) {
        Surface(
            modifier = Modifier.fillMaxSize().background(AuralisColors.background),
            color = AuralisColors.background,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val isWide = maxWidth >= 700.dp

                val controlsPanel: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Auralis", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = listOfNotNull(platformDisplayName(), nativeStatus).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                        )

                        if (bannerMessage != null) {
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
                                        text = bannerMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFE2E8F0),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (bannerActionLabel != null && onBannerAction != null) {
                                        Button(onClick = onBannerAction) {
                                            Text(bannerActionLabel)
                                        }
                                    }
                                }
                            }
                        }

                        if (onToggleVisualizer != null) {
                            Button(
                                onClick = { onToggleVisualizer(params) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (visualizerRunning) Color(0xFFDC2626) else AuralisColors.primary,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (visualizerRunning) "Stop GPU Visualizer" else "Launch GPU Visualizer")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PresetId.entries.forEach { preset ->
                                val active = preset == selectedPreset
                                if (active) {
                                    Button(
                                        onClick = {
                                            selectedPreset = preset
                                            updateParams(preset.toParams().copy(maxFps = params.maxFps))
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                    ) { Text(preset.displayName) }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            selectedPreset = preset
                                            updateParams(preset.toParams().copy(maxFps = params.maxFps))
                                        },
                                    ) { Text(preset.displayName) }
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))

                        Text(
                            text = "Max FPS: ${if (params.maxFps == 0) "Uncapped" else params.maxFps}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FpsOptions.forEach { fps ->
                                val active = params.maxFps == fps
                                if (active) {
                                    Button(
                                        onClick = { updateParams(params.copy(maxFps = fps)) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                    ) { Text("$fps") }
                                } else {
                                    OutlinedButton(onClick = { updateParams(params.copy(maxFps = fps)) }) {
                                        Text("$fps")
                                    }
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
                }

                val lyricsPanel: @Composable (Modifier) -> Unit = { mod ->
                    Box(
                        modifier = mod
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.22f),
                                        Color(0xFF050A14),
                                        accentColor.copy(alpha = 0.18f),
                                    ),
                                ),
                            )
                            .border(
                                width = 1.5.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        accentColor.copy(alpha = 0.55f),
                                        accentColor.copy(alpha = 0.18f),
                                        accentColor.copy(alpha = 0.55f),
                                    ),
                                ),
                                shape = RoundedCornerShape(24.dp),
                            )
                            .padding(20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (trackState != null && trackState.title.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = trackState.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (trackState.artist.isNotBlank()) {
                                            Text(
                                                text = trackState.artist,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color(0xFF94A3B8),
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (trackState.isPlaying) {
                                            "PLAYING • ${formatTime(livePosMs)}"
                                        } else {
                                            "PAUSED • ${formatTime(livePosMs)}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (trackState.isPlaying) accentColor else Color(0xFF64748B),
                                    )
                                }

                                if (lyricsResult?.isSynced == true) {
                                    val clockHint = if (!trackState.hasReliablePosition) {
                                        "Player reports no position — click any line or nudge sync"
                                    } else {
                                        "Offset: ${formatOffset(syncOffsetMs)}"
                                    }
                                    Text(
                                        text = clockHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!trackState.hasReliablePosition) Color(0xFFF59E0B) else Color(0xFF64748B),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { syncOffsetMs -= 2_000L }) { Text("-2s") }
                                        OutlinedButton(onClick = { syncOffsetMs -= 500L }) { Text("-0.5s") }
                                        OutlinedButton(onClick = { syncOffsetMs = 0L }) { Text("0s") }
                                        OutlinedButton(onClick = { syncOffsetMs += 500L }) { Text("+0.5s") }
                                        OutlinedButton(onClick = { syncOffsetMs += 2_000L }) { Text("+2s") }
                                    }
                                }
                            } else {
                                Text("Now Playing", style = MaterialTheme.typography.titleLarge)
                            }

                            Text(
                                text = lyricsStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                            )

                            val result = lyricsResult
                            if (result?.isInstrumental == true && trackState != null) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = trackState.title,
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                trackState.artist.takeIf { it.isNotBlank() },
                                                "Instrumental",
                                            ).joinToString(" • "),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color(0xFF94A3B8),
                                        )
                                    }
                                }
                            } else {
                                val lines = result?.lines.orEmpty()
                                val listState = rememberLazyListState()
                                LaunchedEffect(activeLineIdx) {
                                    if (activeLineIdx >= 0) {
                                        listState.animateScrollToItem((activeLineIdx - 2).coerceAtLeast(0))
                                    }
                                }

                                if (lines.isNotEmpty()) {
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        itemsIndexed(lines) { index, line ->
                                            val isActive = index == activeLineIdx
                                            val dist = if (activeLineIdx >= 0) abs(index - activeLineIdx) else 1
                                            val lineAlpha = when {
                                                isActive -> 1.0f
                                                dist == 1 -> 0.50f
                                                dist == 2 -> 0.30f
                                                else -> 0.16f
                                            }

                                            if (isActive && result?.isSynced == true) {
                                                ActiveWordByWordPill(
                                                    line = line,
                                                    positionMs = livePosMs,
                                                    accentColor = accentColor,
                                                    onClick = { syncOffsetMs = line.timestampMs - basePosMs },
                                                )
                                            } else {
                                                Text(
                                                    text = line.text.ifBlank { "♪" },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = Color(0xFFE2E8F0),
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .alpha(lineAlpha)
                                                        .clickable(enabled = result?.isSynced == true) {
                                                            syncOffsetMs = line.timestampMs - basePosMs
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        controlsPanel(Modifier.weight(1f).fillMaxSize())
                        lyricsPanel(Modifier.weight(1.1f).fillMaxSize())
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (visualizerSlot != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(0.95f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(20.dp)),
                            ) {
                                visualizerSlot(Modifier.fillMaxSize())
                            }
                        }
                        lyricsPanel(Modifier.weight(1.0f).fillMaxWidth())
                        controlsPanel(Modifier.weight(0.85f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveWordByWordPill(
    line: LyricLine,
    positionMs: Long,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val pillShape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.24f),
                        Color(0xFF0A1426).copy(alpha = 0.85f),
                        accentColor.copy(alpha = 0.24f),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), pillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (line.words.isEmpty()) {
            Text(
                text = line.text.ifBlank { "♪" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        } else {
            val annotated = buildAnnotatedString {
                line.words.forEachIndexed { idx, word ->
                    val spanColor = when {
                        positionMs >= word.endTimeMs -> Color.White
                        positionMs >= word.startTimeMs -> {
                            val dur = (word.endTimeMs - word.startTimeMs).coerceAtLeast(1L)
                            val frac = ((positionMs - word.startTimeMs).toFloat() / dur).coerceIn(0f, 1f)
                            lerp(Color(0xFF93C5FD), Color.White, 0.45f + 0.55f * frac)
                        }
                        else -> Color.White.copy(alpha = 0.34f)
                    }
                    val weight = if (positionMs >= word.startTimeMs) FontWeight.Bold else FontWeight.Medium
                    pushStyle(SpanStyle(color = spanColor, fontWeight = weight))
                    append(word.text)
                    pop()
                    if (idx != line.words.lastIndex) append(" ")
                }
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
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
