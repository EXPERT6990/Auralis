package dev.auralis.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.auralis.core.model.PresetId
import dev.auralis.ui.AuralisApp
import dev.auralis.ui.DisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.sin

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

    var currentParams by remember { mutableStateOf(savedSettings.params) }
    var isPlaying by remember { mutableStateOf(false) }
    var overlayEnabled by remember { mutableStateOf(false) }
    var liveEnergy by remember { mutableFloatStateOf(0f) }

    val embeddedVisualizer = remember {
        DesktopNativeVisualizer.tryCreate(width = 960, height = 640)
    }
    var frameBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    DisposableEffect(Unit) {
        mediaBridge?.start()
        embeddedVisualizer?.updateParams(savedSettings.params)
        onDispose {
            mediaBridge?.stop()
            embeddedVisualizer?.close()
        }
    }

    LaunchedEffect(embeddedVisualizer) {
        val viz = embeddedVisualizer ?: return@LaunchedEffect
        while (isActive) {
            val startNs = System.nanoTime()
            val (bmp, energy) = withContext(Dispatchers.Default) {
                viz.renderFrame() to viz.getEnergy()
            }
            if (bmp != null) {
                frameBitmap = bmp
            }
            liveEnergy = energy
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

    Window(
        onCloseRequest = ::exitApplication,
        title = "Auralis",
        icon = windowIcon,
        state = rememberWindowState(width = 960.dp, height = 640.dp),
    ) {
        AuralisApp(
            initialParams = savedSettings.params,
            initialDisplayMode = savedDisplayMode,
            initialInactiveBlurDp = savedSettings.inactiveBlurDp,
            initialPreset = savedPreset,
            mediaBridge = mediaBridge,
            nativeStatus = if (embeddedVisualizer != null) {
                "Embedded wgpu core active"
            } else {
                "Native core missing — run cargo build --release --lib"
            },
            audioStatus = if (isLinux) {
                "Capturing live PipeWire/PulseAudio output (@DEFAULT_MONITOR@) — calm when paused."
            } else {
                "Windows WASAPI loopback planned."
            },
            overlayEnabled = overlayEnabled,
            overlayStatus = if (overlayEnabled) {
                "Transparent always-on-top Fluid Edge overlay active."
            } else {
                "Shows transparent Fluid Edge glow on desktop screen perimeter."
            },
            onToggleOverlay = { overlayEnabled = !overlayEnabled },
            onPlayingChanged = { playing ->
                isPlaying = playing
                embeddedVisualizer?.setPlaying(playing)
            },
            onParamsChanged = { next ->
                currentParams = next
                embeddedVisualizer?.updateParams(next)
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

    // Transparent always-on-top desktop Fluid Edge overlay (parity with Android overlay service).
    if (overlayEnabled) {
        Window(
            onCloseRequest = { overlayEnabled = false },
            title = "Auralis Fluid Edge Overlay",
            transparent = true,
            undecorated = true,
            alwaysOnTop = true,
            focusable = false,
            resizable = false,
            state = rememberWindowState(placement = WindowPlacement.Fullscreen),
        ) {
            var animTime by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(Unit) {
                while (isActive) {
                    animTime += 0.032f
                    delay(16L)
                }
            }

            val r = currentParams.color.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
            val g = currentParams.color.getOrElse(1) { 0.28f }.coerceIn(0f, 1f)
            val b = currentParams.color.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
            val e = if (isPlaying) (liveEnergy + (sin(animTime * 2.1f) * 0.5f + 0.5f) * 0.2f * liveEnergy) else 0f
            val alpha = ((0.22f + e * 0.55f) * currentParams.glowIntensity.coerceIn(0.2f, 1.6f)).coerceIn(0f, 0.85f)
            val edgeCol = Color(r, g, b, alpha)
            val clearCol = Color(r, g, b, 0f)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val thickness = minOf(w, h) * (0.045f + e * 0.08f)

                drawRect(
                    brush = Brush.verticalGradient(listOf(edgeCol, clearCol), startY = 0f, endY = thickness),
                    topLeft = Offset.Zero,
                    size = Size(w, thickness),
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(clearCol, edgeCol), startY = h - thickness, endY = h),
                    topLeft = Offset(0f, h - thickness),
                    size = Size(w, thickness),
                )
                drawRect(
                    brush = Brush.horizontalGradient(listOf(edgeCol, clearCol), startX = 0f, endX = thickness),
                    topLeft = Offset.Zero,
                    size = Size(thickness, h),
                )
                drawRect(
                    brush = Brush.horizontalGradient(listOf(clearCol, edgeCol), startX = w - thickness, endX = w),
                    topLeft = Offset(w - thickness, 0f),
                    size = Size(thickness, h),
                )
            }
        }
    }
}
