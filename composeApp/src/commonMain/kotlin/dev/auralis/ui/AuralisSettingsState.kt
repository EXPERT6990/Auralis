package dev.auralis.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import dev.auralis.core.color.AmbientColors
import dev.auralis.core.lyrics.LrclibLyricsRepository
import dev.auralis.core.lyrics.LyricsResult
import dev.auralis.core.model.AodMouseAction
import dev.auralis.core.model.AppSettings
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NamedPreset
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.OverlayEdges
import dev.auralis.core.model.PresetId
import dev.auralis.core.model.TrackInfo
import kotlinx.serialization.json.Json

/**
 * Shared state holder for [AuralisApp] and its modular Settings tabs.
 *
 * Grouping reactive state into a single `@Stable` holder keeps Compose lambda
 * parameter counts tiny so D8/ART release compilation never hits `VerifyError`
 * register-pair limits.
 */
@Stable
internal class AuralisSettingsState(
    initialParams: NcsParams,
    initialDisplayMode: DisplayMode,
    initialInactiveBlurDp: Float,
    initialPreset: PresetId,
    initialLyricFontScale: Float,
    initialScrimOpacity: Float,
    initialLyricsStyle: LyricsStyle,
    initialCustomPresets: List<NamedPreset>,
    initialOverlayEdges: OverlayEdges,
    initialAmbientTintEnabled: Boolean,
    initialAmbientSyncVisualizer: Boolean,
    initialBackgroundMode: BackgroundMode,
    initialDynamicShaderStyle: DynamicShaderStyle,
    initialBackgroundImagePath: String,
    initialBackgroundColor: List<Float>,
    initialColorTheme: ColorThemeMode,
    initialAodEnabled: Boolean,
    initialAodTimeoutSeconds: Int,
    initialAodMouseAction: AodMouseAction,
    val lyricsRepo: LrclibLyricsRepository,
    val presetJson: Json,
) {
    var selectedPreset by mutableStateOf(initialPreset)
    var params by mutableStateOf(initialParams)
    var displayMode by mutableStateOf(initialDisplayMode)
    var settingsOpen by mutableStateOf(false)
    var activeTab by mutableStateOf(SettingsTab.DISPLAY)
    var activeVizSection by mutableStateOf(VisualizerSection.PRESETS)
    var inactiveBlurDp by mutableStateOf(initialInactiveBlurDp)
    var lyricFontScale by mutableStateOf(initialLyricFontScale.coerceIn(0.75f, 1.45f))
    var scrimOpacity by mutableStateOf(initialScrimOpacity.coerceIn(0.0f, 0.75f))
    var lyricsStyle by mutableStateOf(initialLyricsStyle)
    var customPresets by mutableStateOf(initialCustomPresets)
    var overlayEdges by mutableStateOf(initialOverlayEdges)
    var ambientTintEnabled by mutableStateOf(initialAmbientTintEnabled)
    var ambientSyncVisualizer by mutableStateOf(initialAmbientSyncVisualizer)
    var backgroundMode by mutableStateOf(initialBackgroundMode)
    var dynamicShaderStyle by mutableStateOf(initialDynamicShaderStyle)
    var backgroundImagePath by mutableStateOf(initialBackgroundImagePath)
    var backgroundColor by mutableStateOf(cleanRgbList(initialBackgroundColor, listOf(0.02f, 0.03f, 0.06f)))
    var colorTheme by mutableStateOf(initialColorTheme)
    var aodEnabled by mutableStateOf(initialAodEnabled)
    var aodTimeoutSeconds by mutableIntStateOf(initialAodTimeoutSeconds.coerceIn(10, 600))
    var aodMouseAction by mutableStateOf(initialAodMouseAction)
    var googlePhase by mutableFloatStateOf(0f)
    var dynamicPhase by mutableFloatStateOf(0f)
    var newPresetName by mutableStateOf("")
    var presetJsonText by mutableStateOf("")
    var presetJsonExpanded by mutableStateOf(false)
    var presetJsonStatus by mutableStateOf<String?>(null)
    var resetConfirmPending by mutableStateOf(false)
    var resetStatusMessage by mutableStateOf<String?>(null)
    var resetGeneration by mutableIntStateOf(0)
    var cacheEntryCount by mutableIntStateOf(lyricsRepo.cachedCount())

    var lyricsResult by mutableStateOf<LyricsResult?>(null)
    var lyricsStatus by mutableStateOf("Play a song to load synced lyrics")
    var nowMs by mutableLongStateOf(0L)
    var syncOffsetMs by mutableLongStateOf(0L)

    // Latest host-supplied snapshots (updated synchronously each composition).
    var appVersion: String = "0.2.0-beta"
    var visualizerRunning: Boolean = false
    var nativeStatus: String? = null
    var bannerMessage: String? = null
    var bannerActionLabel: String? = null
    var onBannerAction: (() -> Unit)? = null
    var audioStatus: String? = null
    var audioActionLabel: String? = null
    var onAudioAction: (() -> Unit)? = null
    var overlayEnabled: Boolean = false
    var overlayStatus: String? = null
    var onToggleOverlay: (() -> Unit)? = null
    var onStopOverlay: (() -> Unit)? = null
    var onOverlayEdgesChanged: (OverlayEdges) -> Unit = {}
    var onDisplayModeChanged: (DisplayMode) -> Unit = {}
    var onBackgroundModeChanged: (BackgroundMode) -> Unit = {}
    var onPickBackgroundImage: (() -> Unit)? = null
    var onToggleVisualizer: ((NcsParams) -> Unit)? = null
    var onParamsChanged: (NcsParams) -> Unit = {}
    var onAppSettingsChanged: (AppSettings) -> Unit = {}
    var aodStatus: String? = null
    var onAodSettingsChanged: (enabled: Boolean, timeoutSeconds: Int, mouseAction: AodMouseAction) -> Unit = { _, _, _ -> }

    var trackState: TrackInfo? = null
    var ambientColors: AmbientColors? = null
    var accentColor: Color = Color(0xFF0D94FA)
    var livePosMs: Long = 0L

    val isGoogleTheme: Boolean get() = colorTheme == ColorThemeMode.GOOGLE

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
}
