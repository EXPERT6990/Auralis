package dev.auralis.android

import android.view.Surface
import dev.auralis.core.model.NcsParams
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Thin Kotlin <-> Rust JNI bridge for `libauralis_visualizer_core.so`.
 */
object NativeVisualizerBridge {
    private val json = Json { encodeDefaults = true }

    private val loaded: Boolean = runCatching {
        System.loadLibrary("auralis_visualizer_core")
        true
    }.getOrDefault(false)

    val isLoaded: Boolean get() = loaded

    fun coreVersion(): String? = if (loaded) {
        runCatching { nativeCoreVersion() }.getOrNull()
    } else {
        null
    }

    fun startSurface(surface: Surface, width: Int, height: Int): Long = if (loaded) {
        runCatching { nativeStartSurface(surface, width, height) }.getOrDefault(0L)
    } else {
        0L
    }

    fun resizeSurface(handle: Long, width: Int, height: Int) {
        if (loaded && handle != 0L) {
            nativeResizeSurface(handle, width, height)
        }
    }

    fun updateParams(handle: Long, params: NcsParams) {
        if (loaded && handle != 0L) {
            val encoded = json.encodeToString(params)
            nativeUpdateParamsJson(handle, encoded)
        }
    }

    fun updateAudio(handle: Long, spectrum: FloatArray, bass: Float, mid: Float, treble: Float, energy: Float) {
        if (loaded && handle != 0L) {
            nativeUpdateAudio(handle, spectrum, bass, mid, treble, energy)
        }
    }

    fun stopSurface(handle: Long) {
        if (loaded && handle != 0L) {
            nativeStopSurface(handle)
        }
    }

    private external fun nativeCoreVersion(): String
    private external fun nativeStartSurface(surface: Surface, width: Int, height: Int): Long
    private external fun nativeResizeSurface(handle: Long, width: Int, height: Int)
    private external fun nativeUpdateParamsJson(handle: Long, json: String)
    private external fun nativeUpdateAudio(
        handle: Long,
        spectrum: FloatArray,
        bass: Float,
        mid: Float,
        treble: Float,
        energy: Float,
    )
    private external fun nativeStopSurface(handle: Long)
}
