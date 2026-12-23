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
    2 to "Sphere + Edge",
    3 to "NCS Lite",
    4 to "Lite + Edge",
    1 to "Fluid Edge",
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

private val SolidBgSwatches = listOf(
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

private fun googleColorAt(phase: Float): Color {
    val p = ((phase % 1f) + 1f) % 1f
    val scaled = p * GooglePalette.size
    val i0 = scaled.toInt() % GooglePalette.size
    val i1 = (i0 + 1) % GooglePalette.size
    val t = scaled - scaled.toInt()
    val smooth = t * t * (3f - 2f * t)
    return lerp(GooglePalette[i0], GooglePalette[i1], smooth)
}

private fun googleRainbowBrush(phase: Float, alpha: Float = 1f): Brush =
    Brush.horizontalGradient(
        colors = listOf(
            googleColorAt(phase).copy(alpha = alpha),
            googleColorAt(phase + 0.25f).copy(alpha = alpha),
            googleColorAt(phase + 0.50f).copy(alpha = alpha),
            googleColorAt(phase + 0.75f).copy(alpha = alpha),
            googleColorAt(phase + 1.0f).copy(alpha = alpha),
        ),
    )

private fun cleanRgbList(values: List<Float>, fallback: List<Float>): List<Float> =
    List(3) { idx ->
        val raw = values.getOrElse(idx) { fallback.getOrElse(idx) { 0f } }
        if (raw.isFinite()) raw.coerceIn(0f, 1f) else fallback.getOrElse(idx) { 0f }
    }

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
    ABOUT("About"),
}

private enum class VisualizerSection(val label: String) {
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

    var selectedPreset by remember { mutableStateOf(initialPreset) }
    var params by remember { mutableStateOf(initialParams) }
    var displayMode by remember { mutableStateOf(initialDisplayMode) }
    var settingsOpen by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(SettingsTab.DISPLAY) }
    var activeVizSection by remember { mutableStateOf(VisualizerSection.PRESETS) }
    var inactiveBlurDp by remember { mutableStateOf(initialInactiveBlurDp) }
    var lyricFontScale by remember { mutableStateOf(initialLyricFontScale.coerceIn(0.75f, 1.45f)) }
    var scrimOpacity by remember { mutableStateOf(initialScrimOpacity.coerceIn(0.0f, 0.75f)) }
    var lyricsStyle by remember { mutableStateOf(initialLyricsStyle) }
    var customPresets by remember { mutableStateOf(initialCustomPresets) }
    var overlayEdges by remember { mutableStateOf(initialOverlayEdges) }
    var ambientTintEnabled by remember { mutableStateOf(initialAmbientTintEnabled) }
    var ambientSyncVisualizer by remember { mutableStateOf(initialAmbientSyncVisualizer) }
    var backgroundMode by remember { mutableStateOf(initialBackgroundMode) }
    var dynamicShaderStyle by remember { mutableStateOf(initialDynamicShaderStyle) }
    var backgroundImagePath by remember { mutableStateOf(initialBackgroundImagePath) }
    var backgroundColor by remember {
        mutableStateOf(cleanRgbList(initialBackgroundColor, listOf(0.02f, 0.03f, 0.06f)))
    }
    var colorTheme by remember { mutableStateOf(initialColorTheme) }
    var aodEnabled by remember { mutableStateOf(initialAodEnabled) }
    var aodTimeoutSeconds by remember { mutableIntStateOf(initialAodTimeoutSeconds.coerceIn(10, 600)) }
    var aodMouseAction by remember { mutableStateOf(initialAodMouseAction) }
    var googlePhase by remember { mutableFloatStateOf(0f) }
    var dynamicPhase by remember { mutableFloatStateOf(0f) }
    var newPresetName by remember { mutableStateOf("") }
    var presetJsonText by remember { mutableStateOf("") }
    var presetJsonExpanded by remember { mutableStateOf(false) }
    var presetJsonStatus by remember { mutableStateOf<String?>(null) }
    var resetConfirmPending by remember { mutableStateOf(false) }
    var resetStatusMessage by remember { mutableStateOf<String?>(null) }
    var resetGeneration by remember { mutableIntStateOf(0) }
    var cacheEntryCount by remember(lyricsRepo) { mutableIntStateOf(lyricsRepo.cachedCount()) }

    fun persistSettings(
        nextParams: NcsParams = params,
        nextMode: DisplayMode = displayMode,
        nextBlur: Float = inactiveBlurDp,
        nextPreset: PresetId = selectedPreset,
        nextFontScale: Float = lyricFontScale,
        nextScrim: Float = scrimOpacity,
        nextStyle: LyricsStyle = lyricsStyle,
        nextCustomPresets: List<NamedPreset> = customPresets,
        nextOverlayEdges: OverlayEdges = overlayEdges,
        nextAmbientTint: Boolean = ambientTintEnabled,
        nextAmbientSync: Boolean = ambientSyncVisualizer,
        nextBackgroundMode: BackgroundMode = backgroundMode,
        nextDynamicShaderStyle: DynamicShaderStyle = dynamicShaderStyle,
        nextBackgroundImagePath: String = backgroundImagePath,
        nextBackgroundColor: List<Float> = backgroundColor,
        nextColorTheme: ColorThemeMode = colorTheme,
        nextAodEnabled: Boolean = aodEnabled,
        nextAodTimeoutSeconds: Int = aodTimeoutSeconds,
        nextAodMouseAction: AodMouseAction = aodMouseAction,
    ) {
        onAppSettingsChanged(
            AppSettings(
                params = nextParams.copy(colorTheme = nextColorTheme.themeId),
                displayModeName = nextMode.name,
                inactiveBlurDp = nextBlur,
                selectedPresetName = nextPreset.name,
                lyricFontScale = nextFontScale,
                scrimOpacity = nextScrim,
                lyricsStyleName = nextStyle.name,
                customPresets = nextCustomPresets,
                overlayEdgeTop = nextOverlayEdges.top,
                overlayEdgeBottom = nextOverlayEdges.bottom,
                overlayEdgeLeft = nextOverlayEdges.left,
                overlayEdgeRight = nextOverlayEdges.right,
                ambientTintEnabled = nextAmbientTint,
                ambientSyncVisualizer = nextAmbientSync,
                backgroundModeName = nextBackgroundMode.name,
                dynamicShaderStyleName = nextDynamicShaderStyle.name,
                backgroundImagePath = nextBackgroundImagePath,
                backgroundColor = nextBackgroundColor,
                colorThemeName = nextColorTheme.name,
                aodEnabled = nextAodEnabled,
                aodTimeoutSeconds = nextAodTimeoutSeconds,
                aodMouseActionName = nextAodMouseAction.name,
            ),
        )
    }

    LaunchedEffect(pickedBackgroundImageNonce) {
        if (pickedBackgroundImageNonce > 0 && !pickedBackgroundImagePath.isNullOrBlank()) {
            backgroundImagePath = pickedBackgroundImagePath
            backgroundMode = BackgroundMode.IMAGE
            onBackgroundModeChanged(BackgroundMode.IMAGE)
            persistSettings(
                nextBackgroundMode = BackgroundMode.IMAGE,
                nextBackgroundImagePath = pickedBackgroundImagePath,
            )
        }
    }

    val isDynamicBg = backgroundMode == BackgroundMode.DYNAMIC_SHADER
    LaunchedEffect(isDynamicBg) {
        if (!isDynamicBg) return@LaunchedEffect
        while (true) {
            dynamicPhase = (dynamicPhase + 0.012f) % 6.2831855f
            delay(50L)
        }
    }

    val isGoogleTheme = colorTheme == ColorThemeMode.GOOGLE
    LaunchedEffect(isGoogleTheme) {
        if (!isGoogleTheme) {
            googlePhase = 0f
            return@LaunchedEffect
        }
        while (true) {
            googlePhase = (googlePhase + 0.008f) % 1f
            delay(50L)
        }
    }

    // Auto-hiding HUD (top-right settings icon + bottom compact playback controls).
    var hudVisible by remember { mutableStateOf(false) }
    var hudTouchNonce by remember { mutableIntStateOf(0) }
    var hudScrubbing by remember { mutableStateOf(false) }

    var lyricsResult by remember { mutableStateOf<LyricsResult?>(null) }
    var lyricsStatus by remember { mutableStateOf("Play a song to load synced lyrics") }
    var nowMs by remember { mutableLongStateOf(monotonicTimeMs()) }
    var syncOffsetMs by remember { mutableLongStateOf(0L) }

    fun updateParams(
        next: NcsParams,
        nextPreset: PresetId = selectedPreset,
        nextColorTheme: ColorThemeMode = colorTheme,
        nextAmbientSync: Boolean = ambientSyncVisualizer,
    ) {
        resetConfirmPending = false
        resetStatusMessage = null
        params = next.copy(colorTheme = nextColorTheme.themeId)
        colorTheme = nextColorTheme
        ambientSyncVisualizer = nextAmbientSync
        onParamsChanged(params)
        persistSettings(
            nextParams = params,
            nextPreset = nextPreset,
            nextColorTheme = nextColorTheme,
            nextAmbientSync = nextAmbientSync,
        )
    }

    fun resetAllSettings() {
        val defaults = AppSettings()
        val defaultParams = defaults.params
        val defaultMode = DisplayMode.LYRICS_AND_VISUALIZER
        val defaultPreset = PresetId.FLUID_EDGE
        val defaultBgMode = BackgroundMode.SHADER
        val defaultDynStyle = DynamicShaderStyle.COLORED_BLEND
        val defaultTheme = ColorThemeMode.CUSTOM
        val defaultEdges = OverlayEdges()
        selectedPreset = defaultPreset
        params = defaultParams
        displayMode = defaultMode
        activeVizSection = VisualizerSection.PRESETS
        inactiveBlurDp = defaults.inactiveBlurDp
        lyricFontScale = defaults.lyricFontScale
        scrimOpacity = defaults.scrimOpacity
        lyricsStyle = LyricsStyle.LIQUID_CRYSTAL
        overlayEdges = defaultEdges
        ambientTintEnabled = defaults.ambientTintEnabled
        ambientSyncVisualizer = defaults.ambientSyncVisualizer
        backgroundMode = defaultBgMode
        dynamicShaderStyle = defaultDynStyle
        backgroundImagePath = defaults.backgroundImagePath
        backgroundColor = defaults.backgroundColor
        colorTheme = defaultTheme
        aodEnabled = defaults.aodEnabled
        aodTimeoutSeconds = defaults.aodTimeoutSeconds
        aodMouseAction = AodMouseAction.EXIT
        syncOffsetMs = 0L
        newPresetName = ""
        presetJsonText = ""
        presetJsonExpanded = false
        presetJsonStatus = null
        resetConfirmPending = false
        resetStatusMessage = "✓ All settings reset to defaults."
        resetGeneration += 1
        onStopOverlay?.invoke()
        onAodSettingsChanged(defaults.aodEnabled, defaults.aodTimeoutSeconds, AodMouseAction.EXIT)
        onDisplayModeChanged(defaultMode)
        onBackgroundModeChanged(defaultBgMode)
        onOverlayEdgesChanged(defaultEdges)
        onParamsChanged(defaultParams)
        persistSettings(
            nextParams = defaultParams,
            nextMode = defaultMode,
            nextBlur = defaults.inactiveBlurDp,
            nextPreset = defaultPreset,
            nextFontScale = defaults.lyricFontScale,
            nextScrim = defaults.scrimOpacity,
            nextStyle = LyricsStyle.LIQUID_CRYSTAL,
            nextOverlayEdges = defaultEdges,
            nextAmbientTint = defaults.ambientTintEnabled,
            nextAmbientSync = defaults.ambientSyncVisualizer,
            nextBackgroundMode = defaultBgMode,
            nextDynamicShaderStyle = defaultDynStyle,
            nextBackgroundImagePath = defaults.backgroundImagePath,
            nextBackgroundColor = defaults.backgroundColor,
            nextColorTheme = defaultTheme,
            nextAodEnabled = defaults.aodEnabled,
            nextAodTimeoutSeconds = defaults.aodTimeoutSeconds,
            nextAodMouseAction = AodMouseAction.EXIT,
        )
    }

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
            settingsOpen = false
            hudVisible = false
            hudScrubbing = false
        }
    }

    // Auto-hide the settings icon & playback controls HUD after 3.5s of inactivity.
    // Pause auto-hide while the user is actively scrubbing the progress slider.
    LaunchedEffect(hudTouchNonce, settingsOpen, hudScrubbing) {
        if (settingsOpen) {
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
        val cached = lyricsRepo.getCached(current)
        if (cached != null) {
            lyricsResult = cached
            cacheEntryCount = lyricsRepo.cachedCount()
            lyricsStatus = when {
                cached.isInstrumental -> "Instrumental • ${cached.source} • cached"
                cached.isWordSynced -> "Word-by-word sync • ${cached.source} • cached"
                cached.isSynced -> "Line sync (word-interpolated) • ${cached.source} • cached"
                else -> "Unsynced lyrics • ${cached.source} • cached"
            }
            return@LaunchedEffect
        }
        lyricsStatus = "Fetching lyrics for ${current.title}..."
        val fetched = lyricsRepo.fetchLyrics(current)
        lyricsResult = fetched
        cacheEntryCount = lyricsRepo.cachedCount()
        val cacheSuffix = if (fetched?.fromCache == true) " • cached" else ""
        lyricsStatus = when {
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
        isGoogleTheme -> googleColorAt(googlePhase)
        ambientTintEnabled && ambientColors != null -> Color(ambientColors.primarySrgb)
        else -> customAccentColor
    }
    val targetSecondaryWashColor = when {
        isGoogleTheme -> googleColorAt(googlePhase + 0.35f)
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
            isGoogleTheme -> googleColorAt(googlePhase)
            ambientColors != null -> Color(ambientColors.topSrgb)
            else -> accentColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artBottomColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(googlePhase + 0.50f)
            ambientColors != null -> Color(ambientColors.bottomSrgb)
            else -> secondaryWashColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artLeftColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(googlePhase + 0.25f)
            ambientColors != null -> Color(ambientColors.leftSrgb)
            else -> secondaryWashColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val artRightColor by animateColorAsState(
        targetValue = when {
            isGoogleTheme -> googleColorAt(googlePhase + 0.75f)
            ambientColors != null -> Color(ambientColors.rightSrgb)
            else -> accentColor
        },
        animationSpec = tween(durationMillis = if (isGoogleTheme) 120 else 850),
    )
    val ambientWashActive = isGoogleTheme || (ambientTintEnabled && ambientColors != null)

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

    val showVisualizer = displayMode != DisplayMode.LYRICS_ONLY && backgroundMode == BackgroundMode.SHADER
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
                                            googleColorAt(googlePhase).copy(alpha = 0.24f),
                                            googleColorAt(googlePhase + 0.25f).copy(alpha = 0.16f),
                                            Color(0xFF040812),
                                            googleColorAt(googlePhase + 0.55f).copy(alpha = 0.20f),
                                            googleColorAt(googlePhase + 0.78f).copy(alpha = 0.18f),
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
                        val driftX = cos(dynamicPhase) * w * 0.08f
                        val driftY = sin(dynamicPhase * 0.85f) * h * 0.08f

                        val topC = if (useSongArt) artTopColor else if (isGoogleTheme) googleColorAt(googlePhase) else accentColor
                        val botC = if (useSongArt) artBottomColor else if (isGoogleTheme) googleColorAt(googlePhase + 0.5f) else secondaryWashColor
                        val leftC = if (useSongArt) artLeftColor else if (isGoogleTheme) googleColorAt(googlePhase + 0.25f) else lerp(accentColor, Color(0xFF38BDF8), 0.45f)
                        val rightC = if (useSongArt) artRightColor else if (isGoogleTheme) googleColorAt(googlePhase + 0.75f) else lerp(secondaryWashColor, solidBgColor, 0.35f)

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

            // Ambient tint wash (album-art tint or Google rainbow wash) over background.
            if (isGoogleTheme && backgroundMode != BackgroundMode.DYNAMIC_SHADER && !(backgroundMode == BackgroundMode.SHADER && showVisualizer && visualizerSlot != null)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(googleRainbowBrush(googlePhase, alpha = if (backgroundMode == BackgroundMode.IMAGE) 0.16f else 0.20f)),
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
                    lyricsResult = lyricsResult,
                    lyricsStatus = lyricsStatus,
                    activeLineIdx = activeLineIdx,
                    livePosMs = livePosMs,
                    inactiveBlurDp = inactiveBlurDp,
                    fontScale = lyricFontScale,
                    lyricsStyle = lyricsStyle,
                    accentColor = accentColor,
                    isGoogleTheme = isGoogleTheme,
                    googlePhase = googlePhase,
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

            // 4. Dynamically Appearing Top-Right Settings Icon
            AnimatedVisibility(
                visible = hudVisible && !settingsOpen,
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
                                Modifier.border(1.5.dp, googleRainbowBrush(googlePhase, 0.85f), CircleShape)
                            } else {
                                Modifier.border(1.dp, accentColor.copy(alpha = 0.6f), CircleShape)
                            },
                        )
                        .clickable {
                            hudVisible = false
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

            // 4b. Auto-Hiding Compact Playback Controls HUD
            AnimatedVisibility(
                visible = hudVisible && !settingsOpen && trackState != null && mediaBridge != null,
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
                        googlePhase = googlePhase,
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
                                if (!scrubbing && hudVisible && !settingsOpen) {
                                    revealHud()
                                }
                            }
                        },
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
                            .then(
                                if (isGoogleTheme) {
                                    Modifier.border(1.5.dp, googleRainbowBrush(googlePhase, 0.65f), RoundedCornerShape(24.dp))
                                } else {
                                    Modifier.border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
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
                                        text = resetStatusMessage ?: listOfNotNull(platformDisplayName(), nativeStatus).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (resetStatusMessage != null) Color(0xFF34D399) else Color(0xFF94A3B8),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { resetConfirmPending = !resetConfirmPending },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) { Text("Reset", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = {
                                            resetConfirmPending = false
                                            settingsOpen = false
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) { Text("Close", fontSize = 12.sp) }
                                }
                            }

                            if (resetConfirmPending) {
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
                                                onClick = { resetConfirmPending = false },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text("Cancel", fontSize = 11.sp) }
                                            Button(
                                                onClick = ::resetAllSettings,
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text("Confirm Reset", fontSize = 11.sp) }
                                        }
                                    }
                                }
                            }

                            // Categorized Tab Bar
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SettingsTab.entries.forEach { tab ->
                                    val selected = tab == activeTab
                                    if (selected) {
                                        Button(
                                            onClick = { activeTab = tab },
                                            colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        ) { Text(tab.label, maxLines = 1, fontSize = 12.sp) }
                                    } else {
                                        OutlinedButton(
                                            onClick = { activeTab = tab },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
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
                                key(resetGeneration) {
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
                                                            onDisplayModeChanged(mode)
                                                            persistSettings(nextMode = mode)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) { Text(mode.label) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            displayMode = mode
                                                            onDisplayModeChanged(mode)
                                                            persistSettings(nextMode = mode)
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
                                                val selected = bgMode == backgroundMode
                                                if (selected) {
                                                    Button(
                                                        onClick = {
                                                            backgroundMode = bgMode
                                                            onBackgroundModeChanged(bgMode)
                                                            persistSettings(nextBackgroundMode = bgMode)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(bgMode.label, maxLines = 1, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            backgroundMode = bgMode
                                                            onBackgroundModeChanged(bgMode)
                                                            persistSettings(nextBackgroundMode = bgMode)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(bgMode.label, maxLines = 1, fontSize = 11.sp) }
                                                }
                                            }
                                        }

                                        if (backgroundMode == BackgroundMode.DYNAMIC_SHADER) {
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
                                                    val selected = styleOpt == dynamicShaderStyle
                                                    if (selected) {
                                                        Button(
                                                            onClick = {
                                                                dynamicShaderStyle = styleOpt
                                                                persistSettings(nextDynamicShaderStyle = styleOpt)
                                                            },
                                                            colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                                            modifier = Modifier.weight(1f),
                                                        ) { Text(styleOpt.label, maxLines = 1, fontSize = 11.sp) }
                                                    } else {
                                                        OutlinedButton(
                                                            onClick = {
                                                                dynamicShaderStyle = styleOpt
                                                                persistSettings(nextDynamicShaderStyle = styleOpt)
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                                            modifier = Modifier.weight(1f),
                                                        ) { Text(styleOpt.label, maxLines = 1, fontSize = 11.sp) }
                                                    }
                                                }
                                            }
                                            Text(
                                                text = if (dynamicShaderStyle == DynamicShaderStyle.SYNC_SONG_ART) {
                                                    "Blends top, bottom, left, and right screen glow from matching regions of the song's album art."
                                                } else {
                                                    "Smoothly blends theme accent colors across the screen with zero wgpu overhead."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF94A3B8),
                                            )
                                        }

                                        if (backgroundMode == BackgroundMode.IMAGE) {
                                            val fileLabel = backgroundImagePath.substringAfterLast('/').substringAfterLast('\\')
                                                .ifBlank { "No image / GIF selected" }
                                            Text(
                                                text = "Selected: $fileLabel",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFF94A3B8),
                                            )
                                            OutlinedTextField(
                                                value = backgroundImagePath,
                                                onValueChange = { nextPath ->
                                                    backgroundImagePath = nextPath
                                                    persistSettings(nextBackgroundImagePath = nextPath)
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
                                                        backgroundImagePath = ""
                                                        persistSettings(nextBackgroundImagePath = "")
                                                    },
                                                    enabled = backgroundImagePath.isNotBlank(),
                                                ) { Text("Clear") }
                                            }
                                        }

                                        if (backgroundMode == BackgroundMode.SOLID_COLOR) {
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
                                                                backgroundColor = rgb
                                                                persistSettings(nextBackgroundColor = rgb)
                                                            },
                                                    )
                                                }
                                            }
                                            val bgR = backgroundColor.getOrElse(0) { 0.02f }.coerceIn(0f, 1f)
                                            val bgG = backgroundColor.getOrElse(1) { 0.03f }.coerceIn(0f, 1f)
                                            val bgB = backgroundColor.getOrElse(2) { 0.06f }.coerceIn(0f, 1f)
                                            ParamSlider("Bg Red", bgR, 0f..1f) { r ->
                                                val next = listOf(r, bgG, bgB)
                                                backgroundColor = next
                                                persistSettings(nextBackgroundColor = next)
                                            }
                                            ParamSlider("Bg Green", bgG, 0f..1f) { g ->
                                                val next = listOf(bgR, g, bgB)
                                                backgroundColor = next
                                                persistSettings(nextBackgroundColor = next)
                                            }
                                            ParamSlider("Bg Blue", bgB, 0f..1f) { b ->
                                                val next = listOf(bgR, bgG, b)
                                                backgroundColor = next
                                                persistSettings(nextBackgroundColor = next)
                                            }
                                        }

                                        Text(
                                            text = "Color Theme & Ambient Tinting",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color(0xFFE2E8F0),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            ColorThemeMode.entries.forEach { theme ->
                                                val selected = theme == colorTheme
                                                if (selected) {
                                                    Button(
                                                        onClick = {
                                                            colorTheme = theme
                                                            params = params.copy(colorTheme = theme.themeId)
                                                            persistSettings(nextParams = params, nextColorTheme = theme)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = if (theme == ColorThemeMode.GOOGLE) {
                                                                googleColorAt(googlePhase)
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
                                                            colorTheme = theme
                                                            params = params.copy(colorTheme = theme.themeId)
                                                            persistSettings(nextParams = params, nextColorTheme = theme)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(theme.label, maxLines = 1, fontSize = 12.sp) }
                                                }
                                            }
                                        }
                                        if (isGoogleTheme) {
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
                                            if (ambientTintEnabled) {
                                                Button(
                                                    onClick = {
                                                        ambientTintEnabled = false
                                                        persistSettings(nextAmbientTint = false)
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                    modifier = Modifier.weight(1f),
                                                ) { Text("Ambient Tint: ON", maxLines = 1, fontSize = 11.sp) }
                                            } else {
                                                OutlinedButton(
                                                    onClick = {
                                                        ambientTintEnabled = true
                                                        persistSettings(nextAmbientTint = true)
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                ) { Text("Ambient Tint: OFF", maxLines = 1, fontSize = 11.sp) }
                                            }
                                            if (ambientSyncVisualizer) {
                                                Button(
                                                    onClick = {
                                                        ambientSyncVisualizer = false
                                                        persistSettings(nextAmbientSync = false)
                                                    },
                                                    enabled = ambientTintEnabled,
                                                    colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                    modifier = Modifier.weight(1f),
                                                ) { Text("Sync Visualizer: ON", maxLines = 1, fontSize = 11.sp) }
                                            } else {
                                                OutlinedButton(
                                                    onClick = {
                                                        ambientSyncVisualizer = true
                                                        persistSettings(nextAmbientSync = true)
                                                    },
                                                    enabled = ambientTintEnabled,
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
                                                        isGoogleTheme -> "Album art detected (overridden by Google Theme)"
                                                        ambientTintEnabled && ambientSyncVisualizer -> "Tinting lyrics, HUD, wash & visualizer from album art"
                                                        ambientTintEnabled -> "Tinting lyrics, HUD & background wash from album art"
                                                        else -> "Album art colors ready (ambient tinting disabled)"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF94A3B8),
                                                )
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
                                                        containerColor = if (overlayEnabled) Color(0xFFDC2626) else AuralisColors.primary,
                                                    ),
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Text(if (overlayEnabled) "Disable Background Overlay" else "Enable Background Fluid Edge Overlay")
                                                }
                                                Text("Active Overlay Edges", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    val edgeItems = listOf(
                                                        Triple("Top", overlayEdges.top) { overlayEdges.copy(top = !overlayEdges.top) },
                                                        Triple("Bottom", overlayEdges.bottom) { overlayEdges.copy(bottom = !overlayEdges.bottom) },
                                                        Triple("Left", overlayEdges.left) { overlayEdges.copy(left = !overlayEdges.left) },
                                                        Triple("Right", overlayEdges.right) { overlayEdges.copy(right = !overlayEdges.right) },
                                                    )
                                                    edgeItems.forEach { (label, active, toggle) ->
                                                        if (active) {
                                                            Button(
                                                                onClick = {
                                                                    val next = toggle()
                                                                    overlayEdges = next
                                                                    onOverlayEdgesChanged(next)
                                                                    persistSettings(nextOverlayEdges = next)
                                                                },
                                                                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                                                modifier = Modifier.weight(1f),
                                                            ) { Text(label, maxLines = 1) }
                                                        } else {
                                                            OutlinedButton(
                                                                onClick = {
                                                                    val next = toggle()
                                                                    overlayEdges = next
                                                                    onOverlayEdgesChanged(next)
                                                                    persistSettings(nextOverlayEdges = next)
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

                                        Spacer(Modifier.height(4.dp))
                                        Text("Always-On Display (AOD) & Lock Screen", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        if (aodStatus != null) {
                                            Text(aodStatus, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                                        }
                                        Button(
                                            onClick = {
                                                val next = !aodEnabled
                                                aodEnabled = next
                                                onAodSettingsChanged(next, aodTimeoutSeconds, aodMouseAction)
                                                persistSettings(nextAodEnabled = next)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (aodEnabled) Color(0xFFDC2626) else AuralisColors.primary,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(if (aodEnabled) "Disable AOD / Lock-Screen Trigger" else "Enable AOD / Lock-Screen Trigger")
                                        }
                                        Text("Idle Timeout (Auto Re-Appear)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(15, 30, 60, 120, 300).forEach { sec ->
                                                val active = aodTimeoutSeconds == sec
                                                val label = if (sec < 60) "${sec}s" else "${sec / 60}m"
                                                if (active) {
                                                    Button(
                                                        onClick = {
                                                            aodTimeoutSeconds = sec
                                                            onAodSettingsChanged(aodEnabled, sec, aodMouseAction)
                                                            persistSettings(nextAodTimeoutSeconds = sec)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(label, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            aodTimeoutSeconds = sec
                                                            onAodSettingsChanged(aodEnabled, sec, aodMouseAction)
                                                            persistSettings(nextAodTimeoutSeconds = sec)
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
                                                val active = aodMouseAction == act
                                                if (active) {
                                                    Button(
                                                        onClick = {
                                                            aodMouseAction = act
                                                            onAodSettingsChanged(aodEnabled, aodTimeoutSeconds, act)
                                                            persistSettings(nextAodMouseAction = act)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(act.label, maxLines = 1, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            aodMouseAction = act
                                                            onAodSettingsChanged(aodEnabled, aodTimeoutSeconds, act)
                                                            persistSettings(nextAodMouseAction = act)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(act.label, maxLines = 1, fontSize = 11.sp) }
                                                }
                                            }
                                        }
                                    }

                                    SettingsTab.VISUALIZER -> {
                                        val hasSphere = params.visualizerStyle != 1
                                        val hasEdge = params.visualizerStyle == 1 ||
                                            params.visualizerStyle == 2 ||
                                            params.visualizerStyle == 4
                                        val isLiteStyle = params.visualizerStyle == 1 ||
                                            params.visualizerStyle == 3 ||
                                            params.visualizerStyle == 4
                                        val styleSummary = when (params.visualizerStyle) {
                                            0 -> "Full GPU atomic particle sphere (highest visual fidelity, matches NCS GLava)."
                                            1 -> "Smooth rounded edge-only glow — sphere controls disabled, lowest GPU use."
                                            2 -> "Full GPU atomic particle sphere combined with rounded Fluid Edge glow."
                                            3 -> "Single-pass NCS-style sphere — zero compute/atomics (~4x faster, ideal for low-end devices)."
                                            else -> "Single-pass NCS-style sphere + rounded Fluid Edge glow (zero compute/atomics)."
                                        }

                                        // Sub-category bar inside Visualizer tab (disables sphere-only tabs in Edge-only mode)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            VisualizerSection.entries.forEach { sec ->
                                                val enabled = hasSphere || (sec != VisualizerSection.SPHERE_GRID && sec != VisualizerSection.MOTION_AUDIO)
                                                val selected = sec == activeVizSection
                                                if (selected && enabled) {
                                                    Button(
                                                        onClick = { activeVizSection = sec },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.secondary),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    ) { Text(sec.label, maxLines = 1, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = { activeVizSection = sec },
                                                        enabled = enabled,
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                        modifier = Modifier.alpha(if (enabled) 1f else 0.42f),
                                                    ) { Text(sec.label, maxLines = 1, fontSize = 11.sp) }
                                                }
                                            }
                                        }

                                        when (activeVizSection) {
                                            VisualizerSection.PRESETS -> {
                                                Text("Render Engine & Style", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    StyleOptions.forEach { (styleId, label) ->
                                                        val selected = params.visualizerStyle == styleId
                                                        val onPickStyle = {
                                                            updateParams(params.copy(visualizerStyle = styleId))
                                                            if (styleId == 1 && (activeVizSection == VisualizerSection.SPHERE_GRID || activeVizSection == VisualizerSection.MOTION_AUDIO)) {
                                                                activeVizSection = VisualizerSection.PRESETS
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

                                                if (hasEdge) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Text("Fluid Edge Options", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        OutlinedButton(
                                                            onClick = { updateParams(params.copy(edgeDynamic = !params.edgeDynamic)) },
                                                            modifier = Modifier.weight(1f),
                                                        ) {
                                                            Text(
                                                                if (params.edgeDynamic) "Dynamic (Rotating n-Band): ON" else "Dynamic (Rotating n-Band): OFF",
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = if (params.edgeDynamic) {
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
                                                        val active = preset == selectedPreset
                                                        val applyPreset = {
                                                            selectedPreset = preset
                                                            val presetParams = preset.toParams().copy(maxFps = params.maxFps)
                                                            updateParams(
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
                                                        value = newPresetName,
                                                        onValueChange = { newPresetName = it },
                                                        label = { Text("Preset name", fontSize = 12.sp) },
                                                        singleLine = true,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Button(
                                                        onClick = {
                                                            val trimmed = newPresetName.trim()
                                                            if (trimmed.isNotEmpty()) {
                                                                val nextList = customPresets
                                                                    .filterNot { it.name.equals(trimmed, ignoreCase = true) } +
                                                                    NamedPreset(trimmed, params)
                                                                customPresets = nextList
                                                                newPresetName = ""
                                                                persistSettings(nextCustomPresets = nextList)
                                                            }
                                                        },
                                                        enabled = newPresetName.trim().isNotEmpty(),
                                                    ) { Text("Save") }
                                                }
                                                if (customPresets.isNotEmpty()) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        customPresets.forEach { preset ->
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
                                                                        updateParams(
                                                                            preset.params,
                                                                            nextColorTheme = nextTheme,
                                                                            nextAmbientSync = false,
                                                                        )
                                                                    },
                                                                    modifier = Modifier.weight(1f),
                                                                ) { Text(preset.name, maxLines = 1, fontSize = 12.sp) }
                                                                OutlinedButton(
                                                                    onClick = {
                                                                        val nextList = customPresets.filterNot { it.name == preset.name }
                                                                        customPresets = nextList
                                                                        persistSettings(nextCustomPresets = nextList)
                                                                    },
                                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                                ) { Text("✕", fontSize = 12.sp) }
                                                            }
                                                        }
                                                    }
                                                }

                                                OutlinedButton(
                                                    onClick = { presetJsonExpanded = !presetJsonExpanded },
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Text(if (presetJsonExpanded) "Hide JSON Import / Export" else "Import / Export Preset JSON")
                                                }
                                                if (presetJsonExpanded) {
                                                    OutlinedTextField(
                                                        value = presetJsonText,
                                                        onValueChange = { presetJsonText = it },
                                                        label = { Text("NcsParams JSON", fontSize = 12.sp) },
                                                        minLines = 3,
                                                        maxLines = 6,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(
                                                            onClick = {
                                                                presetJsonText = presetJson.encodeToString(params)
                                                                presetJsonStatus = "Exported current preset JSON."
                                                            },
                                                            modifier = Modifier.weight(1f),
                                                        ) { Text("Export Current") }
                                                        Button(
                                                            onClick = {
                                                                if (presetJsonText.isBlank()) {
                                                                    presetJsonStatus = "Paste NcsParams JSON first."
                                                                } else {
                                                                    val parsed = runCatching {
                                                                        presetJson.decodeFromString<NcsParams>(presetJsonText)
                                                                    }.getOrNull()
                                                                    if (parsed != null) {
                                                                        val safe = parsed.sanitized()
                                                                        val nextTheme = if (safe.colorTheme == ColorThemeMode.GOOGLE.themeId) {
                                                                            ColorThemeMode.GOOGLE
                                                                        } else {
                                                                            ColorThemeMode.CUSTOM
                                                                        }
                                                                        updateParams(
                                                                            safe,
                                                                            nextColorTheme = nextTheme,
                                                                            nextAmbientSync = false,
                                                                        )
                                                                        presetJsonStatus = if (safe == parsed) {
                                                                            "Imported and applied preset JSON."
                                                                        } else {
                                                                            "Imported preset JSON (clamped invalid values for safety)."
                                                                        }
                                                                    } else {
                                                                        presetJsonStatus = "Invalid JSON — check format and try again."
                                                                    }
                                                                }
                                                            },
                                                            modifier = Modifier.weight(1f),
                                                        ) { Text("Import JSON") }
                                                    }
                                                    if (presetJsonStatus != null) {
                                                        Text(
                                                            text = presetJsonStatus.orEmpty(),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = Color(0xFF94A3B8),
                                                        )
                                                    }
                                                }
                                            }

                                            VisualizerSection.COLOR_GLOW -> {
                                                Text("Core Color", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                if (isGoogleTheme) {
                                                    Text(
                                                        text = "Google Theme active — picking a swatch or RGB slider switches back to Custom.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF94A3B8),
                                                    )
                                                } else if (ambientTintEnabled && ambientSyncVisualizer && ambientColors != null) {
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
                                                                    updateParams(
                                                                        params.copy(color = rgb, glowColor = glow),
                                                                        nextColorTheme = ColorThemeMode.CUSTOM,
                                                                        nextAmbientSync = false,
                                                                    )
                                                                },
                                                        )
                                                    }
                                                }
                                                val curR = params.color.getOrElse(0) { 0.012f }.coerceIn(0f, 1f)
                                                val curG = params.color.getOrElse(1) { 0.36f }.coerceIn(0f, 1f)
                                                val curB = params.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
                                                ParamSlider("Core Red", curR, 0f..1f) { r ->
                                                    val next = listOf(r, curG, curB)
                                                    updateParams(params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }
                                                ParamSlider("Core Green", curG, 0f..1f) { g ->
                                                    val next = listOf(curR, g, curB)
                                                    updateParams(params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }
                                                ParamSlider("Core Blue", curB, 0f..1f) { b ->
                                                    val next = listOf(curR, curG, b)
                                                    updateParams(params.copy(color = next), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text("Glow Color", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                    OutlinedButton(
                                                        onClick = {
                                                            updateParams(
                                                                params.copy(glowColor = listOf(curR, curG, curB).map { (it * 0.78f).coerceIn(0f, 1f) }),
                                                                nextColorTheme = ColorThemeMode.CUSTOM,
                                                                nextAmbientSync = false,
                                                            )
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    ) { Text("Match Core", fontSize = 11.sp) }
                                                }
                                                val gR = params.glowColor.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
                                                val gG = params.glowColor.getOrElse(1) { 0.26f }.coerceIn(0f, 1f)
                                                val gB = params.glowColor.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
                                                ParamSlider("Glow Red", gR, 0f..1f) { r ->
                                                    updateParams(params.copy(glowColor = listOf(r, gG, gB)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }
                                                ParamSlider("Glow Green", gG, 0f..1f) { g ->
                                                    updateParams(params.copy(glowColor = listOf(gR, g, gB)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }
                                                ParamSlider("Glow Blue", gB, 0f..1f) { b ->
                                                    updateParams(params.copy(glowColor = listOf(gR, gG, b)), nextColorTheme = ColorThemeMode.CUSTOM, nextAmbientSync = false)
                                                }

                                                Text("Blending & Glow", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                ParamSlider("Opacity", params.opacity, 0.01f..0.99f) {
                                                    updateParams(params.copy(opacity = it))
                                                }
                                                LabeledSlider(
                                                    label = "Opacity Multiplier: ${((params.opacityMultiplier * 100).roundToInt()) / 100.0}",
                                                    value = params.opacityMultiplier,
                                                    range = 0.0f..3.0f,
                                                    onChange = { updateParams(params.copy(opacityMultiplier = it)) },
                                                )
                                                ParamSlider("Overlap Strength", params.colorIntensityAddStrength, 0.0f..2.0f) {
                                                    updateParams(params.copy(colorIntensityAddStrength = it))
                                                }
                                                ParamSlider("Glow Intensity", params.glowIntensity, 0.0f..4.0f) {
                                                    updateParams(params.copy(glowIntensity = it))
                                                }
                                                LabeledSlider(
                                                    label = "Glow Size X: ${(params.glowSizeRatio * 1000).roundToInt() / 10.0}%",
                                                    value = params.glowSizeRatio,
                                                    range = 0.0f..0.15f,
                                                    onChange = { updateParams(params.copy(glowSizeRatio = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Glow Size Y (0=Match X): ${(params.glowSizeYRatio * 1000).roundToInt() / 10.0}%",
                                                    value = params.glowSizeYRatio,
                                                    range = 0.0f..0.15f,
                                                    onChange = { updateParams(params.copy(glowSizeYRatio = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Glow Light Strength: ${((params.glowLightStrength * 100).roundToInt()) / 100.0}",
                                                    value = params.glowLightStrength,
                                                    range = 0.0f..2.0f,
                                                    onChange = { updateParams(params.copy(glowLightStrength = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Glow Power / Offset: ${((params.glowBrightnessOffset * 100).roundToInt()) / 100.0}",
                                                    value = params.glowBrightnessOffset,
                                                    range = 0.0f..2.0f,
                                                    onChange = { updateParams(params.copy(glowBrightnessOffset = it)) },
                                                )
                                                ParamSlider("Glow Mix Alpha", params.glowMixAlpha, 0.0f..1.0f) {
                                                    updateParams(params.copy(glowMixAlpha = it))
                                                }
                                                if (!isLiteStyle) {
                                                    LabeledSlider(
                                                        label = "Glow Color Influence: ${((params.glowColorInfluence * 100).roundToInt()) / 100.0}",
                                                        value = params.glowColorInfluence,
                                                        range = 0.0f..1.0f,
                                                        onChange = { updateParams(params.copy(glowColorInfluence = it)) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Glow Directions (Full): ${params.glowDirections.roundToInt()}",
                                                        value = params.glowDirections,
                                                        range = 4f..32f,
                                                        onChange = { updateParams(params.copy(glowDirections = it.roundToInt().toFloat())) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Glow Quality (Full): ${params.glowQuality.roundToInt()}",
                                                        value = params.glowQuality,
                                                        range = 1f..10f,
                                                        onChange = { updateParams(params.copy(glowQuality = it.roundToInt().toFloat())) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Glow Passes (Full): ${params.glowPasses}",
                                                        value = params.glowPasses.toFloat(),
                                                        range = 1f..3f,
                                                        onChange = { updateParams(params.copy(glowPasses = it.roundToInt())) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Glow Offset Angle: ${params.glowOffsetAngle.roundToInt()}°",
                                                        value = params.glowOffsetAngle,
                                                        range = 0f..360f,
                                                        onChange = { updateParams(params.copy(glowOffsetAngle = it)) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Glow Max Angle: ${params.glowMaxAngle.roundToInt()}°",
                                                        value = params.glowMaxAngle,
                                                        range = 15f..360f,
                                                        onChange = { updateParams(params.copy(glowMaxAngle = it)) },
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
                                                            updateParams(params.copy(edgeDynamic = !params.edgeDynamic))
                                                        }) {
                                                            Text(if (params.edgeDynamic) "Dynamic Edge: ON" else "Dynamic Edge: OFF", fontSize = 11.sp)
                                                        }
                                                    }
                                                    if (hasSphere) {
                                                        OutlinedButton(onClick = {
                                                            updateParams(params.copy(glowBlendMode = if (params.glowBlendMode == 0) 1 else 0))
                                                        }) {
                                                            Text(if (params.glowBlendMode == 0) "Glow: Additive" else "Glow: Overlay", fontSize = 11.sp)
                                                        }
                                                        OutlinedButton(onClick = {
                                                            updateParams(params.copy(glowMode = if (params.glowMode == 0) 1 else 0))
                                                        }) {
                                                            Text(if (params.glowMode == 0) "Tone: GLava" else "Tone: WayVes", fontSize = 11.sp)
                                                        }
                                                        OutlinedButton(onClick = {
                                                            updateParams(params.copy(glowOnTop = !params.glowOnTop))
                                                        }) {
                                                            Text(if (params.glowOnTop) "Glow On Top: ON" else "Glow On Top: OFF", fontSize = 11.sp)
                                                        }
                                                        OutlinedButton(onClick = {
                                                            updateParams(params.copy(colorBlendSubtract = !params.colorBlendSubtract))
                                                        }) {
                                                            Text(if (params.colorBlendSubtract) "Overlap: GLava (-cAS)" else "Overlap: WayVes", fontSize = 11.sp)
                                                        }
                                                        OutlinedButton(onClick = {
                                                            updateParams(params.copy(colorTracking = !params.colorTracking))
                                                        }) {
                                                            Text(if (params.colorTracking) "ColorTrack: ON" else "ColorTrack: OFF", fontSize = 11.sp)
                                                        }
                                                    }
                                                }
                                            }

                                            VisualizerSection.SPHERE_GRID -> {
                                                Text("Base Form & Grid", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                if (params.visualizerStyle == 1) {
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
                                                        val active = params.gridType == id
                                                        if (active) {
                                                            Button(
                                                                onClick = { updateParams(params.copy(gridType = id)) },
                                                                colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                            ) { Text(label, fontSize = 11.sp) }
                                                        } else {
                                                            OutlinedButton(
                                                                onClick = { updateParams(params.copy(gridType = id)) },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                            ) { Text(label, fontSize = 11.sp) }
                                                        }
                                                    }
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(outerClampEnabled = !params.outerClampEnabled))
                                                    }) {
                                                        Text(if (params.outerClampEnabled) "Outer Clamp: ON" else "Outer Clamp: OFF", fontSize = 11.sp)
                                                    }
                                                }
                                                if (!isLiteStyle) {
                                                    ParamSlider("Particle Density (Full)", params.particleDensity, 0.15f..2.2f) {
                                                        updateParams(params.copy(particleDensity = it))
                                                    }
                                                    LabeledSlider(
                                                        label = "Z Grid Layers (Full): ${params.gridZLayers}",
                                                        value = params.gridZLayers.toFloat(),
                                                        range = 1f..8f,
                                                        onChange = { updateParams(params.copy(gridZLayers = it.roundToInt())) },
                                                    )
                                                    LabeledSlider(
                                                        label = "Z Span: ${((params.gridZSize * 100).roundToInt()) / 100.0}",
                                                        value = params.gridZSize,
                                                        range = 0.05f..2.0f,
                                                        onChange = { updateParams(params.copy(gridZSize = it)) },
                                                    )
                                                }
                                                val fsX = params.formScale.getOrElse(0) { 2.0f }
                                                val fsY = params.formScale.getOrElse(1) { 2.0f }
                                                val fsZ = params.formScale.getOrElse(2) { 2.0f }
                                                LabeledSlider(
                                                    label = "Form Scale X: ${((fsX * 100).roundToInt()) / 100.0}",
                                                    value = fsX,
                                                    range = 0.5f..4.5f,
                                                    onChange = { updateParams(params.copy(formScale = listOf(it, fsY, fsZ))) },
                                                )
                                                LabeledSlider(
                                                    label = "Form Scale Y: ${((fsY * 100).roundToInt()) / 100.0}",
                                                    value = fsY,
                                                    range = 0.5f..4.5f,
                                                    onChange = { updateParams(params.copy(formScale = listOf(fsX, it, fsZ))) },
                                                )
                                                LabeledSlider(
                                                    label = "Form Scale Z: ${((fsZ * 100).roundToInt()) / 100.0}",
                                                    value = fsZ,
                                                    range = 0.5f..4.5f,
                                                    onChange = { updateParams(params.copy(formScale = listOf(fsX, fsY, it))) },
                                                )
                                                LabeledSlider(
                                                    label = "Particle Size: ${(params.particleSize * 10).roundToInt() / 10.0}",
                                                    value = params.particleSize,
                                                    range = 0.5f..8.0f,
                                                    onChange = { updateParams(params.copy(particleSize = it)) },
                                                )
                                                ParamSlider("Particle Feather", params.particleFeather, 0.0f..2.0f) {
                                                    updateParams(params.copy(particleFeather = it))
                                                }

                                                Text("Sphere Boundary", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                ParamSlider("Sphere Radius", params.sphereRadiusRatio, 0.0f..1.25f) {
                                                    updateParams(params.copy(sphereRadiusRatio = it))
                                                }
                                                ParamSlider("Sphere Feather", params.sphereFeather, 0.0f..1.0f) {
                                                    updateParams(params.copy(sphereFeather = it))
                                                }
                                                LabeledSlider(
                                                    label = "Sphere Strength: ${((params.sphereStrength * 100).roundToInt()) / 100.0}",
                                                    value = params.sphereStrength,
                                                    range = -1.5f..2.5f,
                                                    onChange = { updateParams(params.copy(sphereStrength = it)) },
                                                )
                                                val scX = params.sphereCenter.getOrElse(0) { 0f }
                                                val scY = params.sphereCenter.getOrElse(1) { 0f }
                                                val scZ = params.sphereCenter.getOrElse(2) { 0f }
                                                LabeledSlider("Sphere Center X: ${((scX * 100).roundToInt()) / 100.0}", scX, -0.8f..0.8f) {
                                                    updateParams(params.copy(sphereCenter = listOf(it, scY, scZ)))
                                                }
                                                LabeledSlider("Sphere Center Y: ${((scY * 100).roundToInt()) / 100.0}", scY, -0.8f..0.8f) {
                                                    updateParams(params.copy(sphereCenter = listOf(scX, it, scZ)))
                                                }
                                                LabeledSlider("Sphere Center Z: ${((scZ * 100).roundToInt()) / 100.0}", scZ, -0.8f..0.8f) {
                                                    updateParams(params.copy(sphereCenter = listOf(scX, scY, it)))
                                                }
                                                val ssX = params.sphereScale.getOrElse(0) { 1f }
                                                val ssY = params.sphereScale.getOrElse(1) { 1f }
                                                val ssZ = params.sphereScale.getOrElse(2) { 1f }
                                                LabeledSlider("Sphere Scale X: ${((ssX * 100).roundToInt()) / 100.0}", ssX, -1.0f..2.0f) {
                                                    updateParams(params.copy(sphereScale = listOf(it, ssY, ssZ)))
                                                }
                                                LabeledSlider("Sphere Scale Y: ${((ssY * 100).roundToInt()) / 100.0}", ssY, -1.0f..2.0f) {
                                                    updateParams(params.copy(sphereScale = listOf(ssX, it, ssZ)))
                                                }
                                                LabeledSlider("Sphere Scale Z: ${((ssZ * 100).roundToInt()) / 100.0}", ssZ, -1.0f..2.0f) {
                                                    updateParams(params.copy(sphereScale = listOf(ssX, ssY, it)))
                                                }
                                                LabeledSlider(
                                                    label = "Edge Anti-Alias: ${(params.antiAlias * 10).roundToInt() / 10.0}",
                                                    value = params.antiAlias,
                                                    range = 0.5f..16.0f,
                                                    onChange = { updateParams(params.copy(antiAlias = it)) },
                                                )

                                                Text("3D Rotation & Pivot", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                LabeledSlider(
                                                    label = "Spin Speed: ${((params.rotationSpeed * 100).roundToInt()) / 100.0}",
                                                    value = params.rotationSpeed,
                                                    range = -1.5f..1.5f,
                                                    onChange = { updateParams(params.copy(rotationSpeed = it)) },
                                                )
                                                val rX = params.rotationAngles.getOrElse(0) { 0f }
                                                val rY = params.rotationAngles.getOrElse(1) { 0f }
                                                val rZ = params.rotationAngles.getOrElse(2) { 0f }
                                                LabeledSlider("Rotate X: ${rX.roundToInt()}°", rX, -180f..180f) {
                                                    updateParams(params.copy(rotationAngles = listOf(it, rY, rZ)))
                                                }
                                                LabeledSlider("Rotate Y: ${rY.roundToInt()}°", rY, -180f..180f) {
                                                    updateParams(params.copy(rotationAngles = listOf(rX, it, rZ)))
                                                }
                                                LabeledSlider("Rotate Z: ${rZ.roundToInt()}°", rZ, -180f..180f) {
                                                    updateParams(params.copy(rotationAngles = listOf(rX, rY, it)))
                                                }
                                                val rcX = params.rotationCenter.getOrElse(0) { 0f }
                                                val rcY = params.rotationCenter.getOrElse(1) { 0f }
                                                val rcZ = params.rotationCenter.getOrElse(2) { 0f }
                                                LabeledSlider("Pivot X: ${((rcX * 100).roundToInt()) / 100.0}", rcX, -0.8f..0.8f) {
                                                    updateParams(params.copy(rotationCenter = listOf(it, rcY, rcZ)))
                                                }
                                                LabeledSlider("Pivot Y: ${((rcY * 100).roundToInt()) / 100.0}", rcY, -0.8f..0.8f) {
                                                    updateParams(params.copy(rotationCenter = listOf(rcX, it, rcZ)))
                                                }
                                                LabeledSlider("Pivot Z: ${((rcZ * 100).roundToInt()) / 100.0}", rcZ, -0.8f..0.8f) {
                                                    updateParams(params.copy(rotationCenter = listOf(rcX, rcY, it)))
                                                }
                                            }

                                            VisualizerSection.MOTION_AUDIO -> {
                                                Text("Fractal Field (WayVes & GLava)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(radialDisplacement = !params.radialDisplacement))
                                                    }) {
                                                        Text(if (params.radialDisplacement) "Radial Disp: ON" else "Radial Disp: OFF", fontSize = 11.sp)
                                                    }
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(noiseType = if (params.noiseType == 0) 1 else 0))
                                                    }) {
                                                        Text(if (params.noiseType == 0) "Noise: Normal" else "Noise: Abs Ridged", fontSize = 11.sp)
                                                    }
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(noiseLoop = !params.noiseLoop))
                                                    }) {
                                                        Text(if (params.noiseLoop) "Periodic Loop: ON" else "Periodic Loop: OFF", fontSize = 11.sp)
                                                    }
                                                }
                                                LabeledSlider(
                                                    label = "Complexity (Octaves / Layers): ${params.complexity}",
                                                    value = params.complexity.toFloat(),
                                                    range = 1f..6f,
                                                    onChange = { updateParams(params.copy(complexity = it.roundToInt())) },
                                                )
                                                LabeledSlider(
                                                    label = "Fractal Scale: ${(params.fScale * 100).roundToInt() / 100.0}",
                                                    value = params.fScale,
                                                    range = 0.2f..18.0f,
                                                    onChange = { updateParams(params.copy(fScale = it)) },
                                                )
                                                ParamSlider("Octave Detail", params.octaveMultiplier, 0.01f..0.90f) {
                                                    updateParams(params.copy(octaveMultiplier = it))
                                                }
                                                LabeledSlider(
                                                    label = "Octave Scale: ${(params.octaveScale * 100).roundToInt() / 100.0}",
                                                    value = params.octaveScale,
                                                    range = 0.4f..2.8f,
                                                    onChange = { updateParams(params.copy(octaveScale = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Noise Gamma: ${(params.gamma * 100).roundToInt() / 100.0}",
                                                    value = params.gamma,
                                                    range = 0.2f..3.0f,
                                                    onChange = { updateParams(params.copy(gamma = it)) },
                                                )
                                                ParamSlider("Noise Multiplier", params.noiseMultiplier, 0.0f..3.0f) {
                                                    updateParams(params.copy(noiseMultiplier = it))
                                                }
                                                LabeledSlider(
                                                    label = "Constant Noise Floor: ${((params.constantNoiseMultiplier * 100).roundToInt()) / 100.0}",
                                                    value = params.constantNoiseMultiplier,
                                                    range = 0.0f..1.0f,
                                                    onChange = { updateParams(params.copy(constantNoiseMultiplier = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Noise Offset: ${((params.offset * 100).roundToInt()) / 100.0}",
                                                    value = params.offset,
                                                    range = -2.0f..2.0f,
                                                    onChange = { updateParams(params.copy(offset = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Min Clamp: ${((params.minVal * 10).roundToInt()) / 10.0}",
                                                    value = params.minVal,
                                                    range = -8.0f..0.0f,
                                                    onChange = { updateParams(params.copy(minVal = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Max Clamp: ${((params.maxVal * 10).roundToInt()) / 10.0}",
                                                    value = params.maxVal,
                                                    range = 0.0f..8.0f,
                                                    onChange = { updateParams(params.copy(maxVal = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Affect Opacity: ${((params.affectOpacity * 100).roundToInt()) / 100.0}",
                                                    value = params.affectOpacity,
                                                    range = -1.5f..1.5f,
                                                    onChange = { updateParams(params.copy(affectOpacity = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Affect Size: ${((params.affectSize * 100).roundToInt()) / 100.0}",
                                                    value = params.affectSize,
                                                    range = -3.0f..3.0f,
                                                    onChange = { updateParams(params.copy(affectSize = it)) },
                                                )
                                                if (params.noiseLoop) {
                                                    LabeledSlider(
                                                        label = "Loop Frames: ${params.noiseLoopFrames}",
                                                        value = params.noiseLoopFrames.toFloat(),
                                                        range = 60f..600f,
                                                        onChange = { updateParams(params.copy(noiseLoopFrames = it.roundToInt())) },
                                                    )
                                                }

                                                val fdX = params.fractalDimensions.getOrElse(0) { 1f }
                                                val fdY = params.fractalDimensions.getOrElse(1) { 1f }
                                                val fdZ = params.fractalDimensions.getOrElse(2) { 1f }
                                                val fdW = params.fractalDimensions.getOrElse(3) { 1f }
                                                Text("Fractal Dimensions (X / Y / Z / W)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                LabeledSlider("Dim X: ${((fdX * 100).roundToInt()) / 100.0}", fdX, 0.2f..4.0f) {
                                                    updateParams(params.copy(fractalDimensions = listOf(it, fdY, fdZ, fdW)))
                                                }
                                                LabeledSlider("Dim Y: ${((fdY * 100).roundToInt()) / 100.0}", fdY, 0.2f..4.0f) {
                                                    updateParams(params.copy(fractalDimensions = listOf(fdX, it, fdZ, fdW)))
                                                }
                                                LabeledSlider("Dim Z: ${((fdZ * 100).roundToInt()) / 100.0}", fdZ, 0.2f..4.0f) {
                                                    updateParams(params.copy(fractalDimensions = listOf(fdX, fdY, it, fdW)))
                                                }
                                                LabeledSlider("Dim W: ${((fdW * 100).roundToInt()) / 100.0}", fdW, 0.2f..4.0f) {
                                                    updateParams(params.copy(fractalDimensions = listOf(fdX, fdY, fdZ, it)))
                                                }

                                                Text("Displacement (X / Y / Z)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                val dX = params.displace.getOrElse(0) { 0.32f }
                                                val dY = params.displace.getOrElse(1) { 0.28f }
                                                val dZ = params.displace.getOrElse(2) { 0.34f }
                                                LabeledSlider("Displace X: ${((dX * 100).roundToInt()) / 100.0}", dX, -1.2f..1.2f) {
                                                    updateParams(params.copy(displace = listOf(it, dY, dZ)))
                                                }
                                                LabeledSlider("Displace Y: ${((dY * 100).roundToInt()) / 100.0}", dY, -1.2f..1.2f) {
                                                    updateParams(params.copy(displace = listOf(dX, it, dZ)))
                                                }
                                                LabeledSlider("Displace Z: ${((dZ * 100).roundToInt()) / 100.0}", dZ, -1.2f..1.2f) {
                                                    updateParams(params.copy(displace = listOf(dX, dY, it)))
                                                }

                                                Text("Flow (X / Y / Z / Evolution)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                val fX = params.flow.getOrElse(0) { 0.0f }
                                                val fY = params.flow.getOrElse(1) { 0.18f }
                                                val fZ = params.flow.getOrElse(2) { 0.0f }
                                                val fW = params.flow.getOrElse(3) { 0.12f }
                                                LabeledSlider("Flow X: ${((fX * 100).roundToInt()) / 100.0}", fX, -1.5f..1.5f) {
                                                    updateParams(params.copy(flow = listOf(it, fY, fZ, fW)))
                                                }
                                                LabeledSlider("Flow Y: ${((fY * 100).roundToInt()) / 100.0}", fY, -1.5f..1.5f) {
                                                    updateParams(params.copy(flow = listOf(fX, it, fZ, fW)))
                                                }
                                                LabeledSlider("Flow Z: ${((fZ * 100).roundToInt()) / 100.0}", fZ, -1.5f..1.5f) {
                                                    updateParams(params.copy(flow = listOf(fX, fY, it, fW)))
                                                }
                                                LabeledSlider("Flow Evolution: ${((fW * 100).roundToInt()) / 100.0}", fW, -1.5f..1.5f) {
                                                    updateParams(params.copy(flow = listOf(fX, fY, fZ, it)))
                                                }
                                            }

                                            VisualizerSection.AUDIO_DSP -> {
                                                Text("Shader Audio Reactivity", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                ParamSlider("Bass Radius Pulse", params.radiusAudioMultiplier, 0.0f..0.8f) {
                                                    updateParams(params.copy(radiusAudioMultiplier = it))
                                                }
                                                ParamSlider("Fractal Audio Mix", params.fractalAudioMixing, 0.0f..1.0f) {
                                                    updateParams(params.copy(fractalAudioMixing = it))
                                                }
                                                LabeledSlider(
                                                    label = "Audio Reaction Multiplier: ${((params.fractalAudioMultiplier * 10).roundToInt()) / 10.0}",
                                                    value = params.fractalAudioMultiplier,
                                                    range = 0.0f..12.0f,
                                                    onChange = { updateParams(params.copy(fractalAudioMultiplier = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Audio Exponent: ${((params.audioExponent * 100).roundToInt()) / 100.0}",
                                                    value = params.audioExponent,
                                                    range = 0.5f..2.5f,
                                                    onChange = { updateParams(params.copy(audioExponent = it)) },
                                                )

                                                Text("WayVes Audio DSP Pipeline", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                LabeledSlider(
                                                    label = "Gravity Drop Step: ${((params.audioGravity * 10).roundToInt()) / 10.0}",
                                                    value = params.audioGravity,
                                                    range = 0.5f..16.0f,
                                                    onChange = { updateParams(params.copy(audioGravity = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "Average Frames: ${params.audioAverageFrames}",
                                                    value = params.audioAverageFrames.toFloat(),
                                                    range = 1f..16f,
                                                    onChange = { updateParams(params.copy(audioAverageFrames = it.roundToInt())) },
                                                )
                                                ParamSlider("Smooth Factor", params.audioSmoothFactor, 0.0f..1.0f) {
                                                    updateParams(params.copy(audioSmoothFactor = it))
                                                }
                                                LabeledSlider(
                                                    label = "Adjacent Bins: ${params.audioAdjacentSamples}",
                                                    value = params.audioAdjacentSamples.toFloat(),
                                                    range = 0f..8f,
                                                    onChange = { updateParams(params.copy(audioAdjacentSamples = it.roundToInt())) },
                                                )
                                                LabeledSlider(
                                                    label = "FFT Gain Scale: ${((params.audioFftScale * 100).roundToInt()) / 100.0}",
                                                    value = params.audioFftScale,
                                                    range = 0.25f..3.0f,
                                                    onChange = { updateParams(params.copy(audioFftScale = it)) },
                                                )
                                                LabeledSlider(
                                                    label = "FFT Bass Cutoff: ${(params.audioFftCutoff * 100).roundToInt()}%",
                                                    value = params.audioFftCutoff,
                                                    range = 0.0f..0.40f,
                                                    onChange = { updateParams(params.copy(audioFftCutoff = it)) },
                                                )
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(audioSampleMode = (params.audioSampleMode + 1) % 3))
                                                    }) {
                                                        val lbl = when (params.audioSampleMode) {
                                                            1 -> "Mode: Peak"
                                                            2 -> "Mode: Hybrid"
                                                            else -> "Mode: Average"
                                                        }
                                                        Text(lbl, fontSize = 11.sp)
                                                    }
                                                    OutlinedButton(onClick = {
                                                        updateParams(params.copy(audioRoundFormula = (params.audioRoundFormula + 1) % 3))
                                                    }) {
                                                        val lbl = when (params.audioRoundFormula) {
                                                            1 -> "Curve: Sinusoidal"
                                                            2 -> "Curve: Linear"
                                                            else -> "Curve: Circular"
                                                        }
                                                        Text(lbl, fontSize = 11.sp)
                                                    }
                                                }
                                                if (params.audioSampleMode == 2) {
                                                    ParamSlider("Hybrid Weight (Avg vs Peak)", params.audioHybridWeight, 0.0f..1.0f) {
                                                        updateParams(params.copy(audioHybridWeight = it))
                                                    }
                                                }

                                                Text("9-Point Frequency Sampling (WayVes)", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                                Text(
                                                    text = "Point 0 drives bass sphere pulse; Points 1–8 feed the sorted fractal audio response. Each point has its own step width (Δ).",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF94A3B8),
                                                )
                                                val pts = List(9) { i -> params.audioSamplePoints.getOrElse(i) { (i + 1) * 0.1f } }
                                                val diffs = List(9) { i -> params.audioSampleDiffs.getOrElse(i) { 0.05f } }
                                                pts.forEachIndexed { i, v ->
                                                    val role = if (i == 0) "Bass" else "F$i"
                                                    LabeledSlider(
                                                        label = "Point $i ($role): ${((v * 100).roundToInt()) / 100.0}",
                                                        value = v,
                                                        range = 0.0f..1.0f,
                                                        onChange = { next ->
                                                            val updated = pts.toMutableList().apply { set(i, next) }
                                                            updateParams(params.copy(audioSamplePoints = updated))
                                                        },
                                                    )
                                                    LabeledSlider(
                                                        label = "  Δ$i ($role Width): ${((diffs[i] * 100).roundToInt()) / 100.0}",
                                                        value = diffs[i],
                                                        range = 0.0f..0.25f,
                                                        onChange = { next ->
                                                            val updated = diffs.toMutableList().apply { set(i, next) }
                                                            updateParams(params.copy(audioSampleDiffs = updated))
                                                        },
                                                    )
                                                }
                                                LabeledSlider(
                                                    label = "Set All Δ Widths: ${((diffs[0] * 100).roundToInt()) / 100.0}",
                                                    value = diffs[0],
                                                    range = 0.0f..0.25f,
                                                    onChange = { next ->
                                                        updateParams(params.copy(audioSampleDiffs = List(9) { next }))
                                                    },
                                                )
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
                                            text = "Tip: Tap any lyric line or individual word on the main screen to seek playback to that moment. Tap empty space for playback controls.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF94A3B8),
                                        )
                                        Text("Lyrics Style", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LyricsStyle.entries.forEach { style ->
                                                val selected = style == lyricsStyle
                                                if (selected) {
                                                    Button(
                                                        onClick = {
                                                            lyricsStyle = style
                                                            persistSettings(nextStyle = style)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = AuralisColors.primary),
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) { Text(style.label, maxLines = 1, fontSize = 11.sp) }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            lyricsStyle = style
                                                            persistSettings(nextStyle = style)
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
                                                    val next = !ambientTintEnabled
                                                    ambientTintEnabled = next
                                                    persistSettings(nextAmbientTint = next)
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    if (ambientTintEnabled) "Ambient Tint: ON" else "Ambient Tint: OFF",
                                                    maxLines = 1,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val next = !ambientSyncVisualizer
                                                    ambientSyncVisualizer = next
                                                    persistSettings(nextAmbientSync = next)
                                                },
                                                enabled = ambientTintEnabled,
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    if (ambientSyncVisualizer) "Sync Viz: ON" else "Sync Viz: OFF",
                                                    maxLines = 1,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                        LabeledSlider(
                                            label = "Font Size: ${(lyricFontScale * 100).roundToInt()}%",
                                            value = lyricFontScale,
                                            range = 0.75f..1.45f,
                                            onChange = {
                                                lyricFontScale = it
                                                persistSettings(nextFontScale = it)
                                            },
                                        )
                                        LabeledSlider(
                                            label = "Background Scrim: ${(scrimOpacity * 100).roundToInt()}%",
                                            value = scrimOpacity,
                                            range = 0.0f..0.75f,
                                            onChange = {
                                                scrimOpacity = it
                                                persistSettings(nextScrim = it)
                                            },
                                        )
                                        LabeledSlider(
                                            label = "Inactive Lines Blur: ${(inactiveBlurDp * 10).roundToInt() / 10.0} dp",
                                            value = inactiveBlurDp,
                                            range = 0f..14f,
                                            onChange = {
                                                inactiveBlurDp = it
                                                persistSettings(nextBlur = it)
                                            },
                                        )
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Lyrics Cache: $cacheEntryCount saved",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color(0xFF94A3B8),
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    lyricsRepo.clearCache()
                                                    cacheEntryCount = 0
                                                },
                                            ) { Text("Clear Cache") }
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

                                    SettingsTab.ABOUT -> {
                                        val styleLabel = StyleOptions.firstOrNull { it.first == params.visualizerStyle }?.second ?: "Custom"
                                        Text("About Auralis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                        Text(
                                            text = "Version: $appVersion\nPlatform: ${platformDisplayName()}",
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
                                                    text = nativeStatus ?: "GPU status unavailable",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF38BDF8),
                                                )
                                                Text(
                                                    text = "Visualizer Style: $styleLabel • Max FPS: ${if (params.maxFps == 0) "Uncapped" else params.maxFps}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF94A3B8),
                                                )
                                                Text(
                                                    text = "Background: ${backgroundMode.label}" +
                                                        if (backgroundMode == BackgroundMode.DYNAMIC_SHADER) " (${dynamicShaderStyle.label})" else "",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF94A3B8),
                                                )
                                                Text(
                                                    text = "Color Theme: ${colorTheme.label} • Overlay: ${if (overlayEnabled) "Active" else "Off"}",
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
                                        Text("Licenses & Credits", style = MaterialTheme.typography.titleSmall, color = Color(0xFFE2E8F0))
                                        Text(
                                            text = "GPL-3.0 (LICENSE & THIRD_PARTY_NOTICES.md)\n" +
                                                "• WayVes & NCS_Spectrum_GLava (GPL-3.0 shader math & presets)\n" +
                                                "• webgl-noise by Stefan Gustavson (MIT periodic 4D Perlin noise)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8),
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
    LabeledSlider(
        label = "$label: ${(value * 100).roundToInt()}%",
        value = value,
        range = range,
        onChange = onChange,
    )
}

@Composable
private fun LabeledSlider(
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
private fun AuralisSlider(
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
