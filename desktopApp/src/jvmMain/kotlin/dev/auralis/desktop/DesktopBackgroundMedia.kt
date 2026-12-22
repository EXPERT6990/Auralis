package dev.auralis.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.imageio.ImageIO

/**
 * Renders a local static image or animated GIF on Desktop using Skia (already bundled
 * with Compose Multiplatform — zero new dependencies).
 */
@Composable
fun DesktopBackgroundImage(
    path: String,
    modifier: Modifier = Modifier,
) {
    var currentBitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(path) {
        val cleanPath = path.trim()
        if (cleanPath.isEmpty()) {
            currentBitmap = null
            return@LaunchedEffect
        }
        val file = File(cleanPath)
        if (!file.isFile) {
            currentBitmap = null
            return@LaunchedEffect
        }

        val bytes = withContext(Dispatchers.IO) {
            runCatching { file.readBytes() }.getOrNull()
        } ?: run {
            currentBitmap = null
            return@LaunchedEffect
        }

        val data = withContext(Dispatchers.IO) {
            runCatching { Data.makeFromBytes(bytes) }.getOrNull()
        }
        val codec = if (data != null) {
            withContext(Dispatchers.IO) {
                runCatching { Codec.makeFromData(data) }.getOrNull()
            }
        } else {
            null
        }

        if (codec != null) {
            val w = codec.imageInfo.width
            val h = codec.imageInfo.height
            val validDims = w in 1..8_192 && h in 1..8_192 && w.toLong() * h.toLong() <= 16_777_216L
            val targetBitmap = if (validDims) Bitmap() else null
            try {
                if (validDims && targetBitmap != null) {
                    val frameCount = codec.frameCount
                    val info = ImageInfo(
                        width = w,
                        height = h,
                        colorType = ColorType.N32,
                        alphaType = ColorAlphaType.PREMUL,
                    )
                    targetBitmap.allocPixels(info)

                    if (frameCount <= 1) {
                        val bmp = withContext(Dispatchers.IO) {
                            runCatching {
                                codec.readPixels(targetBitmap, 0)
                                snapshotImmutableBitmap(targetBitmap, info)
                            }.getOrNull()
                        }
                        currentBitmap = bmp
                    } else {
                        val frameInfos = codec.framesInfo
                        var frameIdx = 0
                        var priorFrame = -1
                        while (isActive) {
                            val req = frameInfos.getOrNull(frameIdx)?.requiredFrame ?: -1
                            val usePrior = if (req >= 0 && req == priorFrame) priorFrame else -1
                            val bmp = withContext(Dispatchers.Default) {
                                runCatching {
                                    codec.readPixels(targetBitmap, frameIdx, usePrior)
                                    snapshotImmutableBitmap(targetBitmap, info)
                                }.getOrNull()
                            }
                            if (bmp != null) {
                                currentBitmap = bmp
                                priorFrame = frameIdx
                            } else {
                                priorFrame = -1
                            }
                            val rawDuration = frameInfos.getOrNull(frameIdx)?.duration ?: 100
                            val delayMs = if (rawDuration <= 0) 100L else rawDuration.toLong().coerceIn(20L, 5_000L)
                            delay(delayMs)
                            frameIdx = (frameIdx + 1) % frameCount
                        }
                    }
                } else {
                    currentBitmap = null
                }
            } finally {
                val _b = runCatching { targetBitmap?.close() }
                val _c = runCatching { codec.close() }
                val _d = runCatching { data?.close() }
            }
        } else {
            val _d = runCatching { data?.close() }
            val fallback = withContext(Dispatchers.IO) {
                runCatching {
                    val img = ImageIO.read(file) ?: return@runCatching null
                    val w = img.width
                    val h = img.height
                    if (w <= 0 || h <= 0) return@runCatching null
                    val argb = img.getRGB(0, 0, w, h, null, 0, w)
                    val rgba = ByteArray(w * h * 4)
                    for (i in argb.indices) {
                        val px = argb[i]
                        val off = i * 4
                        rgba[off] = ((px ushr 16) and 0xFF).toByte()
                        rgba[off + 1] = ((px ushr 8) and 0xFF).toByte()
                        rgba[off + 2] = (px and 0xFF).toByte()
                        rgba[off + 3] = ((px ushr 24) and 0xFF).toByte()
                    }
                    val imgInfo = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
                    val image = Image.makeRaster(imgInfo, rgba, w * 4)
                    try {
                        image.toComposeImageBitmap()
                    } finally {
                        image.close()
                    }
                }.getOrNull()
            }
            currentBitmap = fallback
        }
    }

    val bmp = currentBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "Background Media",
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier = modifier.fillMaxSize().background(Color(0xFF040812)))
    }
}

/**
 * Copies pixels out of a reusable decode scratch [Bitmap] into an independent raster
 * [ImageBitmap] so subsequent animated GIF frame decodes never race with Compose rendering.
 */
internal fun snapshotImmutableBitmap(scratch: Bitmap, info: ImageInfo): ImageBitmap? {
    val rowBytes = info.minRowBytes
    val pixels = scratch.readPixels(info, rowBytes, 0, 0) ?: return null
    val image = Image.makeRaster(info, pixels, rowBytes)
    return try {
        image.toComposeImageBitmap()
    } finally {
        image.close()
    }
}

/**
 * Opens a native AWT file chooser for images and animated GIFs.
 * Returns the chosen absolute path, or `null` if cancelled or unavailable.
 */
fun pickBackgroundImageFile(): String? = runCatching {
    val dialog = FileDialog(null as Frame?, "Select Background Image or GIF", FileDialog.LOAD)
    dialog.setFilenameFilter { _, name ->
        val lower = name.lowercase()
        lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".gif") ||
            lower.endsWith(".webp") ||
            lower.endsWith(".bmp")
    }
    dialog.isVisible = true
    val dir = dialog.directory
    val file = dialog.file
    if (dir != null && file != null) File(dir, file).absolutePath else null
}.getOrNull()
