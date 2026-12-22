package dev.auralis.android

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.auralis.core.color.AlbumArtColorExtractor
import java.io.File
import java.io.FileInputStream
import kotlin.math.max

/**
 * Copies a user-selected document URI (image or animated GIF) into app-internal storage
 * so the background continues working across app restarts without expiring URI grants.
 */
fun copyPickedBackgroundMedia(context: Context, uri: Uri): String? = runCatching {
    val header = ByteArray(6)
    val bytesRead = context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: 0
    val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
    val ext = when {
        mime == "image/gif" || (bytesRead >= 6 && AlbumArtColorExtractor.isGifHeader(header)) -> "gif"
        mime == "image/webp" -> "webp"
        mime == "image/png" -> "png"
        mime == "image/bmp" -> "bmp"
        else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf { it.isNotBlank() } ?: "jpg"
    }

    val stamp = System.currentTimeMillis()
    val dest = File(context.filesDir, "background_media_$stamp.$ext")
    val tmp = File(context.filesDir, "background_media_$stamp.$ext.tmp")
    val copiedOk = try {
        val written = context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        } ?: 0L
        written > 0L && tmp.renameTo(dest)
    } catch (_: Throwable) {
        false
    }
    if (!copiedOk) {
        tmp.delete()
        return null
    }

    // Remove older background copies only after the new file is safely persisted.
    context.filesDir.listFiles()?.forEach { old ->
        val isBgFile = old.name.startsWith("background_media.") || old.name.startsWith("background_media_")
        if (isBgFile && old.name != dest.name) {
            old.delete()
        }
    }
    dest.absolutePath
}.getOrNull()

/**
 * Thin Android background media renderer supporting both static images and animated GIFs
 * using platform decoders only (`ImageDecoder` + `AnimatedImageDrawable` on API 28+,
 * `Movie` / `BitmapFactory` fallback on API 26–27). Zero extra dependencies.
 */
@Composable
fun AndroidBackgroundMedia(
    path: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            (drawable as? AnimatedImageDrawable)?.start()
                        }

                        override fun onViewDetachedFromWindow(v: View) {
                            (drawable as? AnimatedImageDrawable)?.stop()
                        }
                    })
                }
            } else {
                LegacyGifOrImageView(ctx)
            }
        },
        update = { view ->
            val file = path.trim().takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.isFile }
            val currentTag = view.tag as? String
            val nextTag = if (file != null) "${file.absolutePath}:${file.lastModified()}:${file.length()}" else ""
            if (currentTag == nextTag) return@AndroidView
            view.tag = nextTag

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && view is ImageView) {
                val prev = view.drawable
                if (prev is AnimatedImageDrawable) prev.stop()
                if (file == null) {
                    view.setImageDrawable(null)
                    return@AndroidView
                }
                val drawable = runCatching {
                    val source = ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        val maxDim = max(w, h)
                        if (maxDim > 1920) {
                            val scale = 1920f / maxDim
                            decoder.setTargetSize(
                                (w * scale).toInt().coerceAtLeast(1),
                                (h * scale).toInt().coerceAtLeast(1),
                            )
                        }
                    }
                }.getOrNull()
                view.setImageDrawable(drawable)
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.start()
                }
            } else if (view is LegacyGifOrImageView) {
                view.setFile(file)
            }
        },
    )
}

@Suppress("DEPRECATION")
private class LegacyGifOrImageView(context: Context) : View(context) {
    private var movie: Movie? = null
    private var bitmap: android.graphics.Bitmap? = null
    private var lastFile: File? = null
    private var movieStartMs: Long = 0L

    fun setFile(file: File?) {
        lastFile = file
        bitmap?.recycle()
        bitmap = null
        movie = null
        movieStartMs = 0L
        if (file == null || !file.isFile) {
            invalidate()
            return
        }
        val header = ByteArray(6)
        val read = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
        if (read >= 6 && AlbumArtColorExtractor.isGifHeader(header)) {
            movie = runCatching { Movie.decodeFile(file.absolutePath) }.getOrNull()
        }
        if (movie == null) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (maxDim / sample > 1920) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (bitmap == null && movie == null && lastFile != null) {
            setFile(lastFile)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val m = movie
        if (m != null && m.width() > 0 && m.height() > 0) {
            val now = SystemClock.uptimeMillis()
            if (movieStartMs == 0L) movieStartMs = now
            val dur = m.duration().let { if (it <= 0) 1_000 else it }
            m.setTime(((now - movieStartMs) % dur).toInt())
            val scale = max(w / m.width(), h / m.height())
            val dx = (w - m.width() * scale) * 0.5f
            val dy = (h - m.height() * scale) * 0.5f
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            m.draw(canvas, 0f, 0f)
            canvas.restore()
            postInvalidateOnAnimation()
            return
        }

        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
            val scale = max(w / bmp.width, h / bmp.height)
            val dx = (w - bmp.width * scale) * 0.5f
            val dy = (h - bmp.height * scale) * 0.5f
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            canvas.drawBitmap(bmp, 0f, 0f, null)
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        bitmap?.recycle()
        bitmap = null
        super.onDetachedFromWindow()
    }
}
