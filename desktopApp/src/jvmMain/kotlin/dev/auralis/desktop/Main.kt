package dev.auralis.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.auralis.core.model.NcsParams
import dev.auralis.ui.AuralisApp

fun main() = application {
    val isLinux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    val mediaBridge = remember { if (isLinux) LinuxMprisMediaBridge() else null }
    val visualizerHost = remember { DesktopVisualizerHost() }
    val initialParams = remember { DesktopPresetStore.load() ?: NcsParams.fluidEdge() }
    var visualizerRunning by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        mediaBridge?.start()
        onDispose {
            mediaBridge?.stop()
            visualizerHost.stop()
        }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Auralis",
        state = rememberWindowState(width = 960.dp, height = 720.dp),
    ) {
        AuralisApp(
            initialParams = initialParams,
            mediaBridge = mediaBridge,
            visualizerRunning = visualizerRunning,
            onParamsChanged = { DesktopPresetStore.save(it) },
            onToggleVisualizer = { currentParams ->
                if (visualizerHost.isRunning()) {
                    visualizerHost.stop()
                    visualizerRunning = false
                } else {
                    visualizerRunning = visualizerHost.start(currentParams)
                }
            },
        )
    }
}
