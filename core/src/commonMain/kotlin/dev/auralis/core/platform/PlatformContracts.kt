package dev.auralis.core.platform

import dev.auralis.core.color.AmbientColors
import dev.auralis.core.model.TrackInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val EmptyAmbientColorsFlow: StateFlow<AmbientColors?> = MutableStateFlow<AmbientColors?>(null).asStateFlow()

/**
 * OS-agnostic media metadata bridge.
 *
 * Planned implementations:
 * - Android: `MediaSessionManager` / `NotificationListenerService`
 * - Linux: MPRIS over D-Bus
 * - Windows: SMTC (GlobalSystemMediaTransportControls)
 */
interface MediaSessionBridge {
    val currentTrack: StateFlow<TrackInfo?>
    val ambientColors: StateFlow<AmbientColors?>
        get() = EmptyAmbientColorsFlow
    fun start()
    fun stop()
    fun seekTo(positionMs: Long) {}
    fun playPause() {}
    fun skipNext() {}
    fun skipPrevious() {}
}

/**
 * OS-agnostic audio loopback source feeding the Rust `visualizer-core` FFT stage.
 *
 * Planned implementations:
 * - Android: `AudioPlaybackCapture` / `Visualizer`
 * - Linux: PipeWire / PulseAudio monitor
 * - Windows: WASAPI loopback
 */
interface AudioCaptureBridge {
    val isCapturing: StateFlow<Boolean>
    fun start()
    fun stop()
}

/**
 * OS-agnostic overlay / window mode controller.
 *
 * Planned implementations:
 * - Android: Overlay window, AOD, lock-screen modes
 * - Linux: Wayland layer-shell / X11 transparent click-through
 * - Windows: Layered `WS_EX_TRANSPARENT` window
 */
interface OverlayController {
    fun setOverlayEnabled(enabled: Boolean)
    fun setClickThrough(enabled: Boolean)
}
