package dev.auralis.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import dev.auralis.core.model.NcsParams
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.io.File

private interface AuralisCoreNative : Library {
    fun auralis_offscreen_create(width: Int, height: Int): Pointer?
    fun auralis_offscreen_resize(handle: Pointer, width: Int, height: Int)
    fun auralis_offscreen_update_params_json(handle: Pointer, json: String)
    fun auralis_offscreen_set_playing(handle: Pointer, isPlaying: Boolean)
    fun auralis_offscreen_render_rgba(handle: Pointer, outPtr: ByteArray, outLen: Long): Int
    fun auralis_offscreen_get_energy(handle: Pointer): Float
    fun auralis_offscreen_destroy(handle: Pointer)
}

/**
 * Loads `libauralis_visualizer_core.so` (or `.dll`/`.dylib`) via JNA and renders the
 * live `wgpu` NCS visualizer into a Compose `ImageBitmap` for single-screen embedding.
 */
class DesktopNativeVisualizer private constructor(
    private val native: AuralisCoreNative,
    private val handle: Pointer,
    width: Int,
    height: Int,
) {
    private val json = Json { encodeDefaults = true }
    private var curWidth = width
    private var curHeight = height
    private var rgbaBytes = ByteArray(width * height * 4)

    fun resize(width: Int, height: Int) {
        val w = width.coerceIn(64, 1280)
        val h = height.coerceIn(64, 720)
        if (w == curWidth && h == curHeight) return
        curWidth = w
        curHeight = h
        rgbaBytes = ByteArray(w * h * 4)
        native.auralis_offscreen_resize(handle, w, h)
    }

    fun updateParams(params: NcsParams) {
        native.auralis_offscreen_update_params_json(handle, json.encodeToString(params))
    }

    fun setPlaying(isPlaying: Boolean) {
        native.auralis_offscreen_set_playing(handle, isPlaying)
    }

    fun renderFrame(): ImageBitmap? {
        val ok = native.auralis_offscreen_render_rgba(handle, rgbaBytes, rgbaBytes.size.toLong())
        if (ok == 0) return null
        val info = ImageInfo(curWidth, curHeight, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        val image = Image.makeRaster(info, rgbaBytes, curWidth * 4)
        return image.toComposeImageBitmap()
    }

    fun getEnergy(): Float = native.auralis_offscreen_get_energy(handle)

    fun close() {
        native.auralis_offscreen_destroy(handle)
    }

    companion object {
        fun tryCreate(width: Int, height: Int): DesktopNativeVisualizer? {
            val libFile = findLibraryFile() ?: return null
            return runCatching {
                val lib = Native.load(libFile.absolutePath, AuralisCoreNative::class.java)
                val w = width.coerceIn(64, 1280)
                val h = height.coerceIn(64, 720)
                val handle = lib.auralis_offscreen_create(w, h) ?: return null
                DesktopNativeVisualizer(lib, handle, w, h)
            }.getOrNull()
        }

        private fun findLibraryFile(): File? {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val name = when {
                os.contains("win") -> "auralis_visualizer_core.dll"
                os.contains("mac") -> "libauralis_visualizer_core.dylib"
                else -> "libauralis_visualizer_core.so"
            }
            val candidates = listOf(
                File("visualizer-core/target/release/$name"),
                File("visualizer-core/target/debug/$name"),
                File("../visualizer-core/target/release/$name"),
                File("../visualizer-core/target/debug/$name"),
            )
            return candidates.firstOrNull { it.isFile }
        }
    }
}
