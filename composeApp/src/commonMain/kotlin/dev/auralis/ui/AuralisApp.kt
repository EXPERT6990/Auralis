package dev.auralis.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.auralis.core.color.AmbientColors
import dev.auralis.core.lyrics.LrcParser
import dev.auralis.core.lyrics.LrclibLyricsRepository
import dev.auralis.core.lyrics.LyricsCacheStore
import dev.auralis.core.lyrics.LyricsResult
import dev.auralis.core.model.AodMouseAction
import dev.auralis.core.model.AppSettings
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NamedPreset
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.OverlayEdges
import dev.auralis.core.model.PresetId
import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.MediaSessionBridge
import dev.auralis.core.platform.monotonicTimeMs
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val SharedProcessLyricsMemoryCache = mutableMapOf<String, LyricsResult>()

internal val AuralisColors = darkColorScheme(
    primary = Color(0xFF0D94FA),
    secondary = Color(0xFF4F46E5),
    background = Color(0xFF03050A),
    surface = Color(0xFF0C1220),
    onPrimary = Color.White,
    onBackground = Color(0xFFE5EEFF),
    onSurface = Color(0xFFE5EEFF),
)

internal val FpsOptions = listOf(30, 60, 90, 120, 144)

internal val StyleOptions = listOf(
    0 to "NCS Sphere",
    2 to "Sphere + Edge",
    3 to "NCS Lite",
    4 to "Lite + Edge",
    5 to "Prism Ring",
    6 to "Prism + Edge",
    7 to "Fluid Sim",
    8 to "Fluid + Edge",
    1 to "Fluid Edge",
)

internal val ColorSwatches = listOf(
    "Blue" to listOf(0.008f, 0.28f, 1.0f),
    "Cyan" to listOf(0.0f, 0.72f, 1.0f),
    "Violet" to listOf(0.45f, 0.12f, 1.0f),
    "Crimson" to listOf(1.0f, 0.08f, 0.22f),
    "Emerald" to listOf(0.04f, 0.85f, 0.42f),
    "Amber" to listOf(1.0f, 0.50f, 0.04f),
    "Ice" to listOf(0.75f, 0.88f, 1.0f),
)

internal val SolidBgSwatches = listOf(
    "Obsidian" to listOf(0.02f, 0.03f, 0.06f),
    "Midnight" to listOf(0.04f, 0.07f, 0.16f),
    "Pure Black" to listOf(0.0f, 0.0f, 0.0f),
    "Charcoal" to listOf(0.10f, 0.11f, 0.14f),
    "Plum" to listOf(0.13f, 0.05f, 0.16f),
    "Forest" to listOf(0.04f, 0.11f, 0.08f),
    "Burgundy" to listOf(0.16f, 0.04f, 0.07f),
)

private val GooglePalette = listOf(
    Color(0xFF4285F4), // Blue
    Color(0xFFEA4335), // Red
    Color(0xFFFBBC05), // Yellow
    Color(0xFF34A853), // Green
)

internal fun googleColorAt(phase: Float): Color {
    val p = ((phase % 1f) + 1f) % 1f
    val scaled = p * GooglePalette.size
    val i0 = scaled.toInt() % GooglePalette.size
    val i1 = (i0 + 1) % GooglePalette.size
    val t = scaled - scaled.toInt()
    val smooth = t * t * (3f - 2f * t)
    return lerp(GooglePalette[i0], GooglePalette[i1], smooth)
}

internal fun googleRainbowBrush(phase: Float, alpha: Float = 1f): Brush =
    Brush.horizontalGradient(
        colors = listOf(
            googleColorAt(phase).copy(alpha = alpha),
            googleColorAt(phase + 0.25f).copy(alpha = alpha),
            googleColorAt(phase + 0.50f).copy(alpha = alpha),
            googleColorAt(phase + 0.75f).copy(alpha = alpha),
            googleColorAt(phase + 1.0f).copy(alpha = alpha),
        ),
    )

internal fun cleanRgbList(values: List<Float>, fallback: List<Float>): List<Float> =
    List(3) { idx ->
        val raw = values.getOrElse(idx) { fallback.getOrElse(idx) { 0f } }
        if (raw.isFinite()) raw.coerceIn(0f, 1f) else fallback.getOrElse(idx) { 0f }
    }

enum class DisplayMode(val label: String) {
    LYRICS_AND_VISUALIZER("Lyrics + Visualizer"),
    LYRICS_ONLY("Lyrics Only"),
    VISUALIZER_ONLY("Visualizer Only"),
}

internal enum class SettingsTab(val label: String) {
    DISPLAY("Display"),
    VISUALIZER("Visualizer"),
    LYRICS("Lyrics"),
    AUDIO("Audio"),
    ABOUT("About"),
}

internal enum class VisualizerSection(val label: String) {
    PRESETS("Style"),
    COLOR_GLOW("Color & Glow"),
    SPHERE_GRID("Form & Sphere"),
    MOTION_AUDIO("Fractal & Flow"),
    AUDIO_DSP("Audio DSP"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuralisApp(
    initialParams: NcsParams = PresetId.FLUID_EDGE.toParams(),
    initialDisplayMode: DisplayMode = DisplayMode.LYRICS_AND_VISUALIZER,
    initialInactiveBlurDp: Float = 4.5f,
    initialPreset: PresetId = PresetId.FLUID_EDGE,
    initialLyricFontScale: Float = 1.0f,
    initialScrimOpacity: Float = 0.36f,
    initialLyricsStyle: LyricsStyle = LyricsStyle.LIQUID_CRYSTAL,
    initialCustomPresets: List<NamedPreset> = emptyList(),
    initialOverlayEdges: OverlayEdges = OverlayEdges(),
    initialAmbientTintEnabled: Boolean = true,
    initialAmbientSyncVisualizer: Boolean = false,
    initialBackgroundMode: BackgroundMode = BackgroundMode.SHADER,
    initialDynamicShaderStyle: DynamicShaderStyle = DynamicShaderStyle.COLORED_BLEND,
    initialBackgroundImagePath: String = "",
    initialBackgroundColor: List<Float> = listOf(0.02f, 0.03f, 0.06f),
    initialColorTheme: ColorThemeMode = ColorThemeMode.CUSTOM,
    initialAodEnabled: Boolean = false,
    initialAodTimeoutSeconds: Int = 30,
    initialAodMouseAction: AodMouseAction = AodMouseAction.EXIT,
    aodActive: Boolean = false,
    aodStatus: String? = null,
    onAodSettingsChanged: (enabled: Boolean, timeoutSeconds: Int, mouseAction: AodMouseAction) -> Unit = { _, _, _ -> },
    onExitAod: (() -> Unit)? = null,
    appVersion: String = "0.2.0-beta",
    pickedBackgroundImagePath: String? = null,
    pickedBackgroundImageNonce: Int = 0,
    mediaBridge: MediaSessionBridge? = null,
    lyricsCacheStore: LyricsCacheStore? = null,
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
    onStopOverlay: (() -> Unit)? = null,
    onOverlayEdgesChanged: (OverlayEdges) -> Unit = {},
    onPlayingChanged: (Boolean) -> Unit = {},
    onDisplayModeChanged: (DisplayMode) -> Unit = {},
    onBackgroundModeChanged: (BackgroundMode) -> Unit = {},
    onPickBackgroundImage: (() -> Unit)? = null,
    backgroundImageSlot: (@Composable (String, Modifier) -> Unit)? = null,
    visualizerSlot: (@Composable (Modifier) -> Unit)? = null,
    onParamsChanged: (NcsParams) -> Unit = {},
    onAppSettingsChanged: (AppSettings) -> Unit = {},
    onToggleVisualizer: ((NcsParams) -> Unit)? = null,
) {
    val lyricsRepo = remember(lyricsCacheStore) {
        LrclibLyricsRepository(
            diskCache = lyricsCacheStore,
            cache = SharedProcessLyricsMemoryCache,
        )
    }
    val presetJson = remember {
        Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    }
    val trackState: TrackInfo? = if (mediaBridge != null) {
        mediaBridge.currentTrack.collectAsState().value
    } else {
        null
    }
    val ambientColors: AmbientColors? = if (mediaBridge != null) {
        mediaBridge.ambientColors.collectAsState().value
    } else {
        null
    }

    val settingsState = remember(lyricsRepo) {
        AuralisSettingsState(
            initialParams = initialParams,
            initialDisplayMode = initialDisplayMode,
            initialInactiveBlurDp = initialInactiveBlurDp,
            initialPreset = initialPreset,
            initialLyricFontScale = initialLyricFontScale,
            initialScrimOpacity = initialScrimOpacity,
            initialLyricsStyle = initialLyricsStyle,
            initialCustomPresets = initialCustomPresets,
            initialOverlayEdges = initialOverlayEdges,
            initialAmbientTintEnabled = initialAmbientTintEnabled,
            initialAmbientSyncVisualizer = initialAmbientSyncVisualizer,
            initialBackgroundMode = initialBackgroundMode,
            initialDynamicShaderStyle = initialDynamicShaderStyle,
            initialBackgroundImagePath = initialBackgroundImagePath,
            initialBackgroundColor = initialBackgroundColor,
            initialColorTheme = initialColorTheme,
            initialAodEnabled = initialAodEnabled,
            initialAodTimeoutSeconds = initialAodTimeoutSeconds,
            initialAodMouseAction = initialAodMouseAction,
            lyricsRepo = lyricsRepo,
            presetJson = presetJson,
        )
    }
    settingsState.appVersion = appVersion
    settingsState.visualizerRunning = visualizerRunning
    settingsState.nativeStatus = nativeStatus
    settingsState.bannerMessage = bannerMessage
    settingsState.bannerActionLabel = bannerActionLabel
    settingsState.onBannerAction = onBannerAction
    settingsState.audioStatus = audioStatus
    settingsState.audioActionLabel = audioActionLabel
    settingsState.onAudioAction = onAudioAction
    settingsState.overlayEnabled = overlayEnabled
    settingsState.overlayStatus = overlayStatus
    settingsState.onToggleOverlay = onToggleOverlay
    settingsState.onStopOverlay = onStopOverlay
    settingsState.onOverlayEdgesChanged = onOverlayEdgesChanged
    settingsState.onDisplayModeChanged = onDisplayModeChanged
    settingsState.onBackgroundModeChanged = onBackgroundModeChanged
    settingsState.onPickBackgroundImage = onPickBackgroundImage
    settingsState.onToggleVisualizer = onToggleVisualizer
    settingsState.onParamsChanged = onParamsChanged
    settingsState.onAppSettingsChanged = onAppSettingsChanged
    settingsState.aodStatus = aodStatus
    settingsState.onAodSettingsChanged = onAodSettingsChanged
    settingsState.trackState = trackState
    settingsState.ambientColors = ambientColors

    val params = settingsState.params
    val displayMode = settingsState.displayMode
    val inactiveBlurDp = settingsState.inactiveBlurDp
    val lyricFontScale = settingsState.lyricFontScale
    val scrimOpacity = settingsState.scrimOpacity
    val lyricsStyle = settingsState.lyricsStyle
    val ambientTintEnabled = settingsState.ambientTintEnabled
    val ambientSyncVisualizer = settingsState.ambientSyncVisualizer
    val backgroundMode = settingsState.backgroundMode
    val dynamicShaderStyle = settingsState.dynamicShaderStyle
    val backgroundImagePath = settingsState.backgroundImagePath
    val backgroundColor = settingsState.backgroundColor
    val colorTheme = settingsState.colorTheme
    val aodMouseAction = settingsState.aodMouseAction
    val isGoogleTheme = settingsState.isGoogleTheme
    val isDynamicBg = backgroundMode == BackgroundMode.DYNAMIC_SHADER

    LaunchedEffect(pickedBackgroundImageNonce) {
        if (pickedBackgroundImageNonce > 0 && !pickedBackgroundImagePath.isNullOrBlank()) {
            settingsState.backgroundImagePath = pickedBackgroundImagePath
            settingsState.backgroundMode = BackgroundMode.IMAGE
            onBackgroundModeChanged(BackgroundMode.IMAGE)
            settingsState.persistSettings(
                nextBackgroundMode = BackgroundMode.IMAGE,
                nextBackgroundImagePath = pickedBackgroundImagePath,
            )
        }
    }

    LaunchedEffect(isGoogleTheme) {
        if (!isGoogleTheme) {
            settingsState.googlePhase = 0f
            return@LaunchedEffect
        }
        while (true) {
            settingsState.googlePhase = (settingsState.googlePhase + 0.008f) % 1f
            delay(50L)
        }
    }

    LaunchedEffect(isDynamicBg) {
        if (!isDynamicBg) return@LaunchedEffect
        while (true) {
            settingsState.dynamicPhase = (settingsState.dynamicPhase + 0.012f) % 6.2831855f
            delay(50L)
        }
    }

    // Auto-hiding HUD (top-right settings icon + bottom compact playback controls).
    var hudVisible by remember { mutableStateOf(false) }
    var hudTouchNonce by remember { mutableIntStateOf(0) }
    var hudScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { settingsState.nowMs = monotonicTimeMs() }

    fun revealHud() {
        if (aodActive) {
            if (aodMouseAction == AodMouseAction.EXIT) {
                onExitAod?.invoke()
            }
            return
        }
        hudVisible = true
        hudTouchNonce += 1
    }

    LaunchedEffect(aodActive) {
        if (aodActive) {
            settingsState.settingsOpen = false
            hudVisible = false
            hudScrubbing = false
        }
    }

    // Auto-hide the settings icon & playback controls HUD after 3.5s of inactivity.
    // Pause auto-hide while the user is actively scrubbing the progress slider.
    LaunchedEffect(hudTouchNonce, settingsState.settingsOpen, hudScrubbing) {
        if (settingsState.settingsOpen) {
            hudVisible = false
            hudScrubbing = false
            return@LaunchedEffect
        }
        if (hudVisible && !hudScrubbing) {
            delay(3_500L)
            hudVisible = false
        }
    }

    // Emit initial display & background mode once on mount; user toggles also invoke callbacks
    // synchronously inside the button click so Android's SurfaceView never sees stale mode.
    LaunchedEffect(Unit) {
        onDisplayModeChanged(displayMode)
        onBackgroundModeChanged(backgroundMode)
    }

    // Notify host (Android native renderer / audio bridge) whenever playback state flips.
    val isPlaying = trackState?.isPlaying == true
    LaunchedEffect(isPlaying) {
        onPlayingChanged(isPlaying)
    }

    // Fetch word-by-word lyrics & reset manual offset whenever the active track changes.
    val trackKey = trackState?.let { "${it.artist}|${it.title}" }.orEmpty()
    LaunchedEffect(trackKey) {
        settingsState.syncOffsetMs = 0L
        val current = trackState
        if (current == null || current.title.isBlank()) {
            settingsState.lyricsResult = null
            settingsState.lyricsStatus = if (mediaBridge == null) {
                "Media bridge not active on this platform yet"
            } else {
                "Play a song to load synced lyrics"
            }
            return@LaunchedEffect
        }
        val cached = lyricsRepo.getCached(current)
        if (cached != null) {
            settingsState.lyricsResult = cached
            settingsState.cacheEntryCount = lyricsRepo.cachedCount()
            settingsState.lyricsStatus = when {
                cached.isInstrumental -> "Instrumental • ${cached.source} • cached"
                cached.isWordSynced -> "Word-by-word sync • ${cached.source} • cached"
                cached.isSynced -> "Line sync (word-interpolated) • ${cached.source} • cached"
                else -> "Unsynced lyrics • ${cached.source} • cached"
            }
            return@LaunchedEffect
        }
        settingsState.lyricsStatus = "Fetching lyrics for ${current.title}..."
        val fetched = lyricsRepo.fetchLyrics(current)
        settingsState.lyricsResult = fetched
        settingsState.cacheEntryCount = lyricsRepo.cachedCount()
        val cacheSuffix = if (fetched?.fromCache == true) " • cached" else ""
        settingsState.lyricsStatus = when {
            fetched == null -> "No lyrics found"
            fetched.isInstrumental -> "Instrumental • ${fetched.source}$cacheSuffix"
            fetched.isWordSynced -> "Word-by-word sync • ${fetched.source}$cacheSuffix"
            fetched.isSynced -> "Line sync (word-interpolated) • ${fetched.source}$cacheSuffix"
            else -> "Unsynced lyrics • ${fetched.source}$cacheSuffix"
        }
    }

    // High-resolution monotonic clock tick for smooth word-by-word fill.
    LaunchedEffect(isPlaying) {
        while (true) {
            settingsState.nowMs = monotonicTimeMs()
            delay(if (isPlaying) 50L else 400L)
        }
    }

    val basePosMs = trackState?.interpolatedPositionMs(settingsState.nowMs) ?: 0L
    val livePosMs = (basePosMs + settingsState.syncOffsetMs).coerceAtLeast(0L)
    settingsState.livePosMs = livePosMs
    val activeLineIdx = remember(settingsState.lyricsResult, livePosMs) {
        val res = settingsState.lyricsResult
        if (res != null && res.isSynced) LrcParser.activeLineIndex(res.lines, livePosMs) else -1
    }

    val effectiveParams = remember(params, colorTheme, ambientTintEnabled, ambientSyncVisualizer, ambientColors) {
        when {
            colorTheme == ColorThemeMode.GOOGLE -> params.copy(colorTheme = ColorThemeMode.GOOGLE.themeId)
            ambientTintEnabled && ambientSyncVisualizer && ambientColors != null -> params.copy(
                colorTheme = 0,
                color = ambientColors.primaryLinear,
                glowColor = ambientColors.glowLinear,
            )
            else -> params.copy(colorTheme = 0)
        }
    }

    LaunchedEffect(effectiveParams) {
        onParamsChanged(effectiveParams)
    }

    val customAccentColor = remember(params.color) {
        val r = params.color.getOrElse(0) { 0.05f }.coerceIn(0f, 1f)
        val g = params.color.getOrElse(1) { 0.58f }.coerceIn(0f, 1f)
        val b = params.color.getOrElse(2) { 0.98f }.coerceIn(0f, 1f)
        lerp(Color(r, g, b), Color(0xFF38BDF8), 0.35f)
    }

    val targetAccentColor = when {
        isGoogleTheme -> googleColorAt(settingsState.googlePhase)
        ambientTintEnabled && ambientColors != null -> Color(ambientColors.primarySrgb)
        else -> customAccentColor
    }
    val targetSecondaryWashColor = when {
        isGoogleTheme -> googleColorAt(settingsState.googlePhase + 0.35f)
        ambientTintEnabled && ambientColors != null -> Color(ambientColors.secondarySrgb)
        else -> customAccentColor
    }
    val accentColor by animateColorAsState(
        targetValue = targetAccentColor,
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 650),
    )
    val secondaryWashColor by animateColorAsState(
        targetValue = targetSecondaryWashColor,
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 650),
    )
    val artTopColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(settingsState.googlePhase)
            ambientColors != null -> Color(ambientColors.topSrgb)
            else -> accentColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artBottomColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(settingsState.googlePhase + 0.50f)
            ambientColors != null -> Color(ambientColors.bottomSrgb)
            else -> secondaryWashColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artLeftColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(settingsState.googlePhase + 0.25f)
            ambientColors != null -> Color(ambientColors.leftSrgb)
            else -> secondaryWashColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artRightColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(settingsState.googlePhase + 0.75f)
            ambientColors != null -> Color(ambientColors.rightSrgb)
            else -> accentColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    settingsState.accentColor = accentColor
    val ambientWashActive = isGoogleTheme || (ambientTintEnabled && ambientColors != null)

    fun seekToPosition(targetMs: Long) {
        val clamped = targetMs.coerceAtLeast(0L)
        if (trackState?.hasReliablePosition == true && mediaBridge != null) {
            mediaBridge.seekTo(clamped)
            settingsState.syncOffsetMs = 0L
            settingsState.nowMs = monotonicTimeMs()
        } else {
            mediaBridge?.seekTo(clamped)
            settingsState.syncOffsetMs = clamped - basePosMs
        }
    }

    val showVisualizer = displayMode != DisplayMode.LYRICS_ONLY &&
        (backgroundMode == BackgroundMode.SHADER || params.transparentBackground)
    val showLyrics = displayMode != DisplayMode.VISUALIZER_ONLY
    val solidBgColor = remember(backgroundColor) {
        Color(
            red = backgroundColor.getOrElse(0) { 0.02f }.coerceIn(0f, 1f),
            green = backgroundColor.getOrElse(1) { 0.03f }.coerceIn(0f, 1f),
            blue = backgroundColor.getOrElse(2) { 0.06f }.coerceIn(0f, 1f),
        )
    }

    MaterialTheme(colorScheme = AuralisColors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (backgroundMode == BackgroundMode.SOLID_COLOR) solidBgColor else AuralisColors.background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { revealHud() },
        ) {
            // 1. Fullscreen Background Layer: Shader, Custom Image/GIF, or Solid RGB Color
            when (backgroundMode) {
                BackgroundMode.SHADER -> {
                    if (showVisualizer && visualizerSlot != null) {
                        visualizerSlot(Modifier.fillMaxSize())
                    } else if (isGoogleTheme) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            googleColorAt(settingsState.googlePhase).copy(alpha = 0.24f),
                                            googleColorAt(settingsState.googlePhase + 0.25f).copy(alpha = 0.16f),
                                            Color(0xFF040812),
                                            googleColorAt(settingsState.googlePhase + 0.55f).copy(alpha = 0.20f),
                                            googleColorAt(settingsState.googlePhase + 0.78f).copy(alpha = 0.18f),
                                        ),
                                    ),
                                ),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = if (showVisualizer) 0.28f else if (ambientWashActive) 0.22f else 0.14f),
                                            secondaryWashColor.copy(alpha = if (ambientWashActive) 0.10f else 0.04f),
                                            Color(0xFF040812),
                                            Color(0xFF020308),
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                BackgroundMode.IMAGE -> {
                    if (backgroundImageSlot != null && backgroundImagePath.isNotBlank()) {
                        backgroundImageSlot(backgroundImagePath, Modifier.fillMaxSize())
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.20f),
                                            Color(0xFF060B18),
                                            Color(0xFF020308),
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                BackgroundMode.SOLID_COLOR -> {
                    Box(modifier = Modifier.fillMaxSize().background(solidBgColor))
                }

                BackgroundMode.DYNAMIC_SHADER -> {
                    val useSongArt = dynamicShaderStyle == DynamicShaderStyle.SYNC_SONG_ART && (ambientColors != null || isGoogleTheme)
                    val blendBase = if (isGoogleTheme) {
                        Color(0xFF05070E)
                    } else {
                        lerp(solidBgColor, Color(0xFF040711), 0.55f)
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(color = blendBase)
                        val w = size.width
                        val h = size.height
                        val rad = maxOf(w, h) * 0.72f
                        val driftX = cos(settingsState.dynamicPhase) * w * 0.08f
                        val driftY = sin(settingsState.dynamicPhase * 0.85f) * h * 0.08f

                        val topC = if (useSongArt) artTopColor else if (isGoogleTheme) googleColorAt(settingsState.googlePhase) else accentColor
                        val botC = if (useSongArt) artBottomColor else if (isGoogleTheme) googleColorAt(settingsState.googlePhase + 0.5f) else secondaryWashColor
                        val leftC = if (useSongArt) artLeftColor else if (isGoogleTheme) googleColorAt(settingsState.googlePhase + 0.25f) else lerp(accentColor, Color(0xFF38BDF8), 0.45f)
                        val rightC = if (useSongArt) artRightColor else if (isGoogleTheme) googleColorAt(settingsState.googlePhase + 0.75f) else lerp(secondaryWashColor, solidBgColor, 0.35f)

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(topC.copy(alpha = 0.62f), Color.Transparent),
                                center = Offset(w * 0.5f + driftX, h * 0.08f),
                                radius = rad,
                            ),
                            radius = rad,
                            center = Offset(w * 0.5f + driftX, h * 0.08f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(botC.copy(alpha = 0.58f), Color.Transparent),
                                center = Offset(w * 0.5f - driftX, h * 0.94f),
                                radius = rad,
                            ),
                            radius = rad,
                            center = Offset(w * 0.5f - driftX, h * 0.94f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(leftC.copy(alpha = 0.46f), Color.Transparent),
                                center = Offset(w * 0.06f, h * 0.52f + driftY),
                                radius = rad * 0.92f,
                            ),
                            radius = rad * 0.92f,
                            center = Offset(w * 0.06f, h * 0.52f + driftY),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(rightC.copy(alpha = 0.46f), Color.Transparent),
                                center = Offset(w * 0.94f, h * 0.48f - driftY),
                                radius = rad * 0.92f,
                            ),
                            radius = rad * 0.92f,
                            center = Offset(w * 0.94f, h * 0.48f - driftY),
                        )
                    }
                }
            }

            // 1b. Optional transparent shader overlay directly above custom Image/GIF, Dynamic Shader, or Solid Color.
            if (backgroundMode != BackgroundMode.SHADER && showVisualizer && visualizerSlot != null) {
                visualizerSlot(Modifier.fillMaxSize())
            }

            // Ambient tint wash (album-art tint or Google rainbow wash) over background.
            if (isGoogleTheme && backgroundMode != BackgroundMode.DYNAMIC_SHADER && !(backgroundMode == BackgroundMode.SHADER && showVisualizer && visualizerSlot != null)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(googleRainbowBrush(settingsState.googlePhase, alpha = if (backgroundMode == BackgroundMode.IMAGE) 0.16f else 0.20f)),
                )
            } else if (ambientTintEnabled && ambientColors != null && backgroundMode != BackgroundMode.SHADER && backgroundMode != BackgroundMode.DYNAMIC_SHADER) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = if (backgroundMode == BackgroundMode.IMAGE) 0.16f else 0.22f),
                                    secondaryWashColor.copy(alpha = 0.08f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            } else if (ambientTintEnabled && ambientColors != null && backgroundMode == BackgroundMode.SHADER && showVisualizer && visualizerSlot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.10f),
                                    secondaryWashColor.copy(alpha = 0.04f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            // Configurable readability scrim when lyrics float directly over shader or image/GIF.
            val applyScrim = showLyrics && scrimOpacity > 0.01f && (
                (showVisualizer && visualizerSlot != null) ||
                    (backgroundMode == BackgroundMode.IMAGE && backgroundImagePath.isNotBlank())
                )
            if (applyScrim) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimOpacity)),
                )
            }

            // 2. Fullscreen Lyrics Overlay Layer
            if (showLyrics) {
                LyricsOverlayStage(
                    trackState = trackState,
                    lyricsResult = settingsState.lyricsResult,
                    lyricsStatus = settingsState.lyricsStatus,
                    activeLineIdx = activeLineIdx,
                    livePosMs = livePosMs,
                    inactiveBlurDp = inactiveBlurDp,
                    fontScale = lyricFontScale,
                    lyricsStyle = lyricsStyle,
                    accentColor = accentColor,
                    isGoogleTheme = isGoogleTheme,
                    googlePhase = settingsState.googlePhase,
                    ambientTintActive = ambientWashActive,
                    onSeek = ::seekToPosition,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 3. Invisible Top-Right Touch Hotspot to reveal the auto-hiding HUD
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(96.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { revealHud() },
            )

            // 4a. Auto-Hiding Top Song Title Header (appears only with Settings & Controls HUD)
            AnimatedVisibility(
                visible = hudVisible && !settingsState.settingsOpen && trackState != null && trackState.title.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 78.dp, vertical = 22.dp),
            ) {
                val track = trackState
                if (track != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(
                                track.artist.takeIf { it.isNotBlank() },
                                if (track.isPlaying) formatTime(livePosMs) else "Paused",
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB8C7E0),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 4. Dynamically Appearing Top-Right Settings Icon
            AnimatedVisibility(
                visible = hudVisible && !settingsState.settingsOpen,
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
                        .then(
                            if (isGoogleTheme) {
                                Modifier.border(1.5.dp, googleRainbowBrush(settingsState.googlePhase, 0.85f), CircleShape)
                            } else {
                                Modifier.border(1.dp, accentColor.copy(alpha = 0.6f), CircleShape)
                            },
                        )
                        .clickable {
                            hudVisible = false
                            settingsState.settingsOpen = true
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

            // 4b. Auto-Hiding Compact Playback Controls HUD
            AnimatedVisibility(
                visible = hudVisible && !settingsState.settingsOpen && trackState != null && mediaBridge != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                val track = trackState
                if (track != null && mediaBridge != null) {
                    CompactPlaybackHud(
                        track = track,
                        positionMs = livePosMs,
                        accentColor = accentColor,
                        isGoogleTheme = isGoogleTheme,
                        googlePhase = settingsState.googlePhase,
                        onPrevious = {
                            revealHud()
                            mediaBridge.skipPrevious()
                        },
                        onPlayPause = {
                            revealHud()
                            mediaBridge.playPause()
                        },
                        onNext = {
                            revealHud()
                            mediaBridge.skipNext()
                        },
                        onSeek = { target ->
                            revealHud()
                            seekToPosition(target)
                        },
                        onScrubbingChanged = { scrubbing ->
                            if (hudScrubbing != scrubbing) {
                                hudScrubbing = scrubbing
                                if (!scrubbing && hudVisible && !settingsState.settingsOpen) {
                                    revealHud()
                                }
                            }
                        },
                    )
                }
            }

            // 5. Categorized Tabbed Settings Overlay
            AnimatedVisibility(
                visible = settingsState.settingsOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                SettingsOverlayPanel(settingsState)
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
    fontScale: Float,
    lyricsStyle: LyricsStyle,
    accentColor: Color,
    isGoogleTheme: Boolean,
    googlePhase: Float,
    ambientTintActive: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (trackState == null || trackState.title.isBlank()) {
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
                                ActiveLyricLine(
                                    line = line,
                                    positionMs = livePosMs,
                                    accentColor = accentColor,
                                    fontScale = fontScale,
                                    style = lyricsStyle,
                                    isGoogleTheme = isGoogleTheme,
                                    googlePhase = googlePhase,
                                    ambientTintActive = ambientTintActive,
                                    onSeek = onSeek,
                                )
                            } else {
                                Text(
                                    text = line.text.ifBlank { "♪" },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = (16f * fontScale).sp,
                                        lineHeight = (22f * fontScale).sp,
                                    ),
                                    color = if (ambientTintActive) lerp(Color(0xFFE2E8F0), accentColor, 0.14f) else Color(0xFFE2E8F0),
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
private fun ActiveLyricLine(
    line: LyricLine,
    positionMs: Long,
    accentColor: Color,
    fontScale: Float,
    style: LyricsStyle,
    isGoogleTheme: Boolean,
    googlePhase: Float,
    ambientTintActive: Boolean,
    onSeek: (Long) -> Unit,
) {
    val lineDuration = (line.endTimeMs - line.timestampMs).coerceAtLeast(1L)
    val lineProgress = ((positionMs - line.timestampMs).toFloat() / lineDuration).coerceIn(0f, 1f)
    val activeFontSize = (24f * fontScale).sp
    val activeLineHeight = (31f * fontScale).sp
    val pillShape = RoundedCornerShape(24.dp)

    val containerModifier = when (style) {
        LyricsStyle.LIQUID_CRYSTAL -> Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clip(pillShape)
            .background(
                brush = if (isGoogleTheme) {
                    googleRainbowBrush(googlePhase, alpha = 0.22f + lineProgress * 0.10f)
                } else {
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF0E121B).copy(alpha = 0.58f),
                            accentColor.copy(alpha = if (ambientTintActive) 0.28f + lineProgress * 0.14f else 0.22f + lineProgress * 0.14f),
                            Color(0xFF0E121B).copy(alpha = 0.58f),
                        ),
                    )
                },
                shape = pillShape,
            )
            .border(
                width = if (isGoogleTheme) 1.5.dp else 1.dp,
                brush = if (isGoogleTheme) {
                    googleRainbowBrush(googlePhase + 0.1f, alpha = 0.85f)
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.46f),
                            accentColor.copy(alpha = if (ambientTintActive) 0.48f else 0.28f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                    )
                },
                shape = pillShape,
            )
            .clickable { onSeek(line.timestampMs) }
            .padding(horizontal = 22.dp, vertical = 16.dp)

        LyricsStyle.MINIMAL_GLOW -> Modifier
            .widthIn(max = 700.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                brush = if (isGoogleTheme) {
                    googleRainbowBrush(googlePhase, alpha = 0.18f + lineProgress * 0.10f)
                } else {
                    Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.18f + lineProgress * 0.10f),
                            Color.Transparent,
                        ),
                    )
                },
            )
            .clickable { onSeek(line.timestampMs) }
            .padding(horizontal = 18.dp, vertical = 12.dp)

        LyricsStyle.CLASSIC -> Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.34f))
            .then(
                if (isGoogleTheme) {
                    Modifier.border(1.dp, googleRainbowBrush(googlePhase, 0.55f), RoundedCornerShape(14.dp))
                } else {
                    Modifier
                },
            )
            .clickable { onSeek(line.timestampMs) }
            .padding(horizontal = 20.dp, vertical = 12.dp)
    }

    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        if (line.words.isEmpty()) {
            Text(
                text = line.text.ifBlank { "♪" },
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = activeFontSize,
                    lineHeight = activeLineHeight,
                ),
                fontWeight = FontWeight.Bold,
                color = when {
                    isGoogleTheme -> lerp(Color.White, googleColorAt(googlePhase), 0.25f)
                    style == LyricsStyle.MINIMAL_GLOW || ambientTintActive -> lerp(Color.White, accentColor, 0.22f)
                    else -> Color.White
                },
                textAlign = TextAlign.Center,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                line.words.forEachIndexed { wordIdx, word ->
                    val isWordActive = positionMs >= word.startTimeMs && positionMs < word.endTimeMs
                    val isWordDone = positionMs >= word.endTimeMs
                    val lift by animateDpAsState(
                        targetValue = when {
                            isWordActive && style == LyricsStyle.LIQUID_CRYSTAL -> (-2.5).dp
                            isWordActive && style == LyricsStyle.MINIMAL_GLOW -> (-1.5).dp
                            else -> 0.dp
                        },
                        animationSpec = tween(durationMillis = 120),
                    )
                    val scale by animateFloatAsState(
                        targetValue = when {
                            isWordActive && style == LyricsStyle.CLASSIC -> 1.0f
                            isWordActive -> 1.07f
                            else -> 1.0f
                        },
                        animationSpec = tween(durationMillis = 120),
                    )
                    val wordColor = when {
                        isWordActive && isGoogleTheme -> lerp(
                            Color.White,
                            googleColorAt(googlePhase + wordIdx * 0.14f),
                            0.55f,
                        )
                        isWordDone && isGoogleTheme -> lerp(
                            Color.White,
                            googleColorAt(googlePhase + wordIdx * 0.14f),
                            0.22f,
                        )
                        isWordActive && (style == LyricsStyle.MINIMAL_GLOW || ambientTintActive) -> lerp(
                            Color.White,
                            accentColor,
                            if (style == LyricsStyle.MINIMAL_GLOW) 0.42f else 0.24f,
                        )
                        isWordDone -> Color.White
                        isWordActive -> Color.White
                        else -> Color.White.copy(alpha = if (style == LyricsStyle.CLASSIC) 0.45f else 0.36f)
                    }
                    val weight = if (isWordActive || isWordDone) FontWeight.Bold else FontWeight.Medium
                    Text(
                        text = word.text,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = activeFontSize,
                            lineHeight = activeLineHeight,
                        ),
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
private fun CompactPlaybackHud(
    track: TrackInfo,
    positionMs: Long,
    accentColor: Color,
    isGoogleTheme: Boolean,
    googlePhase: Float,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val trackIdentity = "${track.artist}|${track.title}|${track.durationMs}"
    val durationMs = track.durationMs.coerceAtLeast(0L)
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    var isDragging by remember(trackIdentity) { mutableStateOf(false) }
    var dragFraction by remember(trackIdentity) { mutableStateOf(progress) }
    val shownFraction = if (isDragging) dragFraction else progress
    val shownPosMs = if (isDragging) (dragFraction * durationMs).toLong() else positionMs

    DisposableEffect(trackIdentity) {
        onDispose {
            onScrubbingChanged(false)
        }
    }

    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xDD0C1220))
            .then(
                if (isGoogleTheme) {
                    Modifier.border(1.5.dp, googleRainbowBrush(googlePhase, 0.75f), shape)
                } else {
                    Modifier.border(1.dp, accentColor.copy(alpha = 0.45f), shape)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {}
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = listOfNotNull(
                    track.title.takeIf { it.isNotBlank() },
                    track.artist.takeIf { it.isNotBlank() },
                ).joinToString(" — "),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE2E8F0),
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (durationMs > 0L) "${formatTime(shownPosMs)} / ${formatTime(durationMs)}" else formatTime(shownPosMs),
                style = MaterialTheme.typography.labelSmall,
                color = if (isDragging) accentColor else Color(0xFF94A3B8),
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        if (durationMs > 0L) {
            AuralisSlider(
                value = shownFraction,
                range = 0f..1f,
                onChange = { nextFrac ->
                    if (!isDragging) {
                        isDragging = true
                        onScrubbingChanged(true)
                    }
                    dragFraction = nextFrac
                },
                onChangeFinished = {
                    val target = (dragFraction * durationMs).toLong()
                    isDragging = false
                    onScrubbingChanged(false)
                    onSeek(target)
                },
                modifier = Modifier.fillMaxWidth().height(32.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onPrevious,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) { Text("⏮", fontSize = 15.sp) }
            Button(
                onClick = onPlayPause,
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
            ) { Text(if (track.isPlaying) "❚❚" else "▶", fontSize = 16.sp, color = Color.White) }
            OutlinedButton(
                onClick = onNext,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) { Text("⏭", fontSize = 15.sp) }
        }
    }
}

@Composable
internal fun PermissionCard(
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
internal fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    LabeledSlider(
        label = "$label: ${(value * 100).roundToInt()}%",
        value = value,
        range = range,
        onChange = onChange,
    )
}

@Composable
internal fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
        )
        AuralisSlider(
            value = value,
            range = range,
            onChange = onChange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuralisSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onChangeFinished: (() -> Unit)? = null,
) {
    val clamped = value.coerceIn(range.start, range.endInclusive)
    val state = remember(range) {
        SliderState(
            value = clamped,
            steps = 0,
            trackRange = range,
        )
    }
    LaunchedEffect(clamped) {
        if (abs(state.value - clamped) > 0.0001f) {
            state.value = clamped
        }
    }
    Slider(
        state = state,
        onValueChange = { next ->
            state.value = next
            onChange(next)
        },
        onValueChangeFinished = onChangeFinished,
        modifier = modifier,
    )
}

internal fun formatTime(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

internal fun formatOffset(ms: Long): String {
    val sec = ms / 1000.0
    val sign = if (ms > 0) "+" else ""
    return "$sign${((sec * 10).roundToInt() / 10.0)}s"
}
