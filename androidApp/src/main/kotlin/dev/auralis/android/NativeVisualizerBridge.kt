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

    @Volatile
    var activeHandle: Long = 0L

    @Volatile
    var isPlaybackActive: Boolean = false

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
        val handle = runCatching { nativeStartSurface(surface, width, height) }.getOrDefault(0L)
        activeHandle = handle
        handle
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

    fun pushPcm(handle: Long, pcm: ShortArray, count: Int) {
        if (loaded && handle != 0L && count > 0) {
            nativePushPcm(handle, pcm, count)
        }
    }

    fun setPlaying(handle: Long, isPlaying: Boolean) {
        isPlaybackActive = isPlaying
        if (loaded && handle != 0L) {
            nativeSetPlaying(handle, isPlaying)
        }
    }

    fun rendererStatus(handle: Long): String = if (loaded && handle != 0L) {
        runCatching { nativeRendererStatus(handle) }.getOrDefault("Status error")
    } else {
        "Surface inactive"
    }

    fun stopSurface(handle: Long) {
        if (activeHandle == handle) activeHandle = 0L
        if (loaded && handle != 0L) {
            nativeStopSurface(handle)
        }
    }

    private external fun nativeCoreVersion(): String
    private external fun nativeStartSurface(surface: Surface, width: Int, height: Int): Long
    private external fun nativeResizeSurface(handle: Long, width: Int, height: Int)
    private external fun nativeUpdateParamsJson(handle: Long, json: String)
    private external fun nativePushPcm(handle: Long, pcm: ShortArray, count: Int)
    private external fun nativeSetPlaying(handle: Long, isPlaying: Boolean)
    private external fun nativeRendererStatus(handle: Long): String
    private external fun nativeStopSurface(handle: Long)
}
