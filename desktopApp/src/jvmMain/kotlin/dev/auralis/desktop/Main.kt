package dev.auralis.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.OverlayEdges
import dev.auralis.core.model.PresetId
import dev.auralis.ui.AuralisApp
import dev.auralis.ui.DisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun main() = application {
    val isLinux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    val mediaBridge = remember { if (isLinux) LinuxMprisMediaBridge() else null }
    val savedSettings = remember { DesktopPresetStore.loadSettings() }
    val savedDisplayMode = remember {
        DisplayMode.entries.firstOrNull { it.name == savedSettings.displayModeName }
            ?: DisplayMode.LYRICS_AND_VISUALIZER
    }
    val savedPreset = remember {
        PresetId.entries.firstOrNull { it.name == savedSettings.selectedPresetName }
            ?: PresetId.FLUID_EDGE
    }
    val savedLyricsStyle = remember { LyricsStyle.fromName(savedSettings.lyricsStyleName) }
    val savedOverlayEdges = remember { savedSettings.overlayEdges() }
    val savedBackgroundMode = remember { BackgroundMode.fromName(savedSettings.backgroundModeName) }
    val savedDynamicShaderStyle = remember { DynamicShaderStyle.fromName(savedSettings.dynamicShaderStyleName) }
    val savedColorTheme = remember { ColorThemeMode.fromName(savedSettings.colorThemeName) }
    val lyricsCacheStore = remember { DesktopLyricsCacheStore() }
    val desktopOverlay = remember { DesktopFluidEdgeOverlay() }
    val overlayAvailable = remember { desktopOverlay.isAvailable() }
    val scope = rememberCoroutineScope()

    var currentParams by remember { mutableStateOf(savedSettings.params.copy(colorTheme = savedColorTheme.themeId)) }
    var currentDisplayMode by remember { mutableStateOf(savedDisplayMode) }
    var currentBackgroundMode by remember { mutableStateOf(savedBackgroundMode) }
    var overlayEdges by remember { mutableStateOf(savedOverlayEdges) }
    var isPlaying by remember { mutableStateOf(false) }
    var overlayEnabled by remember { mutableStateOf(false) }
    var liveEnergy by remember { mutableFloatStateOf(0f) }
    var pickedBgPath by remember { mutableStateOf<String?>(null) }
    var pickedBgNonce by remember { mutableIntStateOf(0) }

    val embeddedVisualizer = remember {
        DesktopNativeVisualizer.tryCreate(width = 960, height = 640)
    }
    var frameBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    fun pushOverlayState(
        params: NcsParams = currentParams,
        energy: Float = liveEnergy,
        playing: Boolean = isPlaying,
        edges: OverlayEdges = overlayEdges,
    ) {
        val r = params.color.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
        val g = params.color.getOrElse(1) { 0.28f }.coerceIn(0f, 1f)
        val b = params.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
        desktopOverlay.updateState(r, g, b, params.glowIntensity, energy, playing, edges, params.colorTheme)
    }

    DisposableEffect(Unit) {
        mediaBridge?.start()
        embeddedVisualizer?.updateParams(currentParams)
        onDispose {
            desktopOverlay.stop()
            mediaBridge?.stop()
            embeddedVisualizer?.close()
        }
    }

    LaunchedEffect(embeddedVisualizer) {
        val viz = embeddedVisualizer ?: return@LaunchedEffect
        while (isActive) {
            val gpuPaused = (currentDisplayMode == DisplayMode.LYRICS_ONLY || currentBackgroundMode != BackgroundMode.SHADER) && !overlayEnabled
            // Pause GPU rendering in Lyrics Only or non-shader background modes (unless overlay needs live energy).
            if (gpuPaused) {
                delay(120L)
                continue
            }
            val startNs = System.nanoTime()
            val (bmp, energy) = withContext(Dispatchers.Default) {
                viz.renderFrame() to viz.getEnergy()
            }
            if (bmp != null) {
                frameBitmap = bmp
            }
            liveEnergy = energy
            if (overlayEnabled) {
                if (!desktopOverlay.isRunning()) {
                    overlayEnabled = false
                } else {
                    pushOverlayState(energy = energy)
                }
            }
            val fpsCap = currentParams.maxFps
            if (fpsCap > 0) {
                val budgetMs = (1_000.0 / fpsCap.toDouble()).toLong().coerceAtLeast(1L)
                val spentMs = (System.nanoTime() - startNs) / 1_000_000L
                val remaining = budgetMs - spentMs
                if (remaining > 0L) delay(remaining)
            } else {
                delay(1L)
            }
        }
    }

    val windowIcon = remember { createAuralisWindowIcon() }
    val windowState = rememberWindowState(width = 960.dp, height = 640.dp)
    var previousPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

    fun toggleFullscreen() {
        if (windowState.placement == WindowPlacement.Fullscreen) {
            windowState.placement = previousPlacement
        } else {
            previousPlacement = windowState.placement
            windowState.placement = WindowPlacement.Fullscreen
        }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Auralis",
        icon = windowIcon,
        state = windowState,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown) {
                when (event.key) {
                    Key.F11 -> {
                        toggleFullscreen()
                        true
                    }
                    Key.Escape -> when {
                        windowState.placement == WindowPlacement.Fullscreen -> {
                            windowState.placement = previousPlacement
                            true
                        }
                        overlayEnabled -> {
                            desktopOverlay.stop()
                            overlayEnabled = false
                            true
                        }
                        else -> false
                    }
                    else -> false
                }
            } else {
                false
            }
        },
    ) {
        AuralisApp(
            initialParams = currentParams,
            initialDisplayMode = savedDisplayMode,
            initialInactiveBlurDp = savedSettings.inactiveBlurDp,
            initialPreset = savedPreset,
            initialLyricFontScale = savedSettings.lyricFontScale,
            initialScrimOpacity = savedSettings.scrimOpacity,
            initialLyricsStyle = savedLyricsStyle,
            initialCustomPresets = savedSettings.customPresets,
            initialOverlayEdges = savedOverlayEdges,
            initialAmbientTintEnabled = savedSettings.ambientTintEnabled,
            initialAmbientSyncVisualizer = savedSettings.ambientSyncVisualizer,
            initialBackgroundMode = savedBackgroundMode,
            initialDynamicShaderStyle = savedDynamicShaderStyle,
            initialBackgroundImagePath = savedSettings.backgroundImagePath,
            initialBackgroundColor = savedSettings.backgroundColor,
            initialColorTheme = savedColorTheme,
            pickedBackgroundImagePath = pickedBgPath,
            pickedBackgroundImageNonce = pickedBgNonce,
            mediaBridge = mediaBridge,
            lyricsCacheStore = lyricsCacheStore,
            nativeStatus = if (embeddedVisualizer != null) {
                when {
                    currentDisplayMode == DisplayMode.LYRICS_ONLY && !overlayEnabled -> "GPU paused (Lyrics Only)"
                    currentBackgroundMode != BackgroundMode.SHADER && !overlayEnabled -> "GPU paused (${currentBackgroundMode.label})"
                    else -> "Embedded wgpu core active"
                }
            } else {
                "Native core missing — run cargo build --release --lib"
            },
            audioStatus = if (isLinux) {
                "Capturing live PipeWire/PulseAudio output (@DEFAULT_MONITOR@) — calm when paused."
            } else {
                "Windows WASAPI loopback planned."
            },
            overlayEnabled = overlayEnabled,
            overlayStatus = when {
                !overlayAvailable -> desktopOverlay.unavailableReason()
                overlayEnabled -> "Click-through Wayland layer-shell overlay active (toggle edges below)."
                else -> "Shows true transparent click-through Fluid Edge glow on enabled screen edges."
            },
            onToggleOverlay = if (overlayAvailable) {
                {
                    if (overlayEnabled) {
                        desktopOverlay.stop()
                        overlayEnabled = false
                    } else {
                        val r = currentParams.color.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
                        val g = currentParams.color.getOrElse(1) { 0.28f }.coerceIn(0f, 1f)
                        val b = currentParams.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
                        overlayEnabled = desktopOverlay.start(
                            r = r,
                            g = g,
                            b = b,
                            glow = currentParams.glowIntensity,
                            energy = liveEnergy,
                            isPlaying = isPlaying,
                            edges = overlayEdges,
                            colorTheme = currentParams.colorTheme,
                        )
                    }
                }
            } else {
                null
            },
            onStopOverlay = {
                desktopOverlay.stop()
                overlayEnabled = false
            },
            onOverlayEdgesChanged = { nextEdges ->
                overlayEdges = nextEdges
                if (overlayEnabled) {
                    pushOverlayState(edges = nextEdges)
                }
            },
            onPlayingChanged = { playing ->
                isPlaying = playing
                embeddedVisualizer?.setPlaying(playing)
                if (overlayEnabled) {
                    pushOverlayState(playing = playing)
                }
            },
            onDisplayModeChanged = { mode ->
                currentDisplayMode = mode
            },
            onBackgroundModeChanged = { mode ->
                currentBackgroundMode = mode
            },
            onPickBackgroundImage = {
                scope.launch {
                    val path = withContext(Dispatchers.IO) { pickBackgroundImageFile() }
                    if (!path.isNullOrBlank()) {
                        pickedBgPath = path
                        pickedBgNonce += 1
                    }
                }
            },
            backgroundImageSlot = { path, modifier ->
                DesktopBackgroundImage(path = path, modifier = modifier)
            },
            onParamsChanged = { next ->
                currentParams = next
                embeddedVisualizer?.updateParams(next)
                if (overlayEnabled) {
                    pushOverlayState(params = next)
                }
            },
            onAppSettingsChanged = { settings ->
                DesktopPresetStore.saveSettings(settings)
            },
            visualizerSlot = if (embeddedVisualizer != null) {
                { modifier ->
                    Box(
                        modifier = modifier.onSizeChanged { size ->
                            embeddedVisualizer.requestResize(size.width, size.height)
                        },
                    ) {
                        val bmp = frameBitmap
                        if (bmp != null) {
                            // Aspect-matched offscreen buffer + FillBounds ensures all 4 Fluid Edge bars
                            // stay visible at every window size without cropping left/right edges.
                            Image(
                                bitmap = bmp,
                                contentDescription = "Auralis Visualizer",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            } else {
                null
            },
        )
    }
}
