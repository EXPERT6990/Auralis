package dev.auralis.android.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import dev.auralis.core.color.AlbumArtColorExtractor
import dev.auralis.core.color.AmbientColors
import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.MediaSessionBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Android NotificationListenerService required by `MediaSessionManager.getActiveSessions`.
 */
class AuralisNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        AndroidMediaSessionBridge.attachContext(applicationContext)
        AndroidMediaSessionBridge.start()
    }
}

/**
 * Clean Android `MediaSessionManager` bridge implementing `MediaSessionBridge`.
 */
object AndroidMediaSessionBridge : MediaSessionBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _currentTrack = MutableStateFlow<TrackInfo?>(null)
    override val currentTrack: StateFlow<TrackInfo?> = _currentTrack.asStateFlow()
    private val _ambientColors = MutableStateFlow<AmbientColors?>(null)
    override val ambientColors: StateFlow<AmbientColors?> = _ambientColors.asStateFlow()

    private var appContext: Context? = null
    private var manager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private val artGeneration = AtomicLong(0L)
    private val isListening = AtomicBoolean(false)
    @Volatile private var lastArtKey: String? = null
    private const val MAX_ART_BYTES = 8 * 1024 * 1024

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            activeController?.let(::publishFrom)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            activeController?.let(::publishFrom)
        }
    }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachBest(controllers.orEmpty())
        }

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    override fun start() {
        val ctx = appContext ?: return
        if (!hasAccess(ctx)) return
        val mgr = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        isListening.set(true)
        manager = mgr
        val component = ComponentName(ctx, AuralisNotificationListenerService::class.java)
        val _ignored = runCatching {
            mgr.removeOnActiveSessionsChangedListener(sessionsListener)
            mgr.addOnActiveSessionsChangedListener(sessionsListener, component)
            attachBest(mgr.getActiveSessions(component))
        }
    }

    override fun stop() {
        isListening.set(false)
        val _ignored = runCatching {
            activeController?.unregisterCallback(controllerCallback)
            manager?.removeOnActiveSessionsChangedListener(sessionsListener)
        }
        activeController = null
        lastArtKey = null
        artGeneration.incrementAndGet()
        _ambientColors.value = null
    }

    override fun seekTo(positionMs: Long) {
        val targetMs = positionMs.coerceAtLeast(0L)
        val controller = activeController ?: return
        val _ignored = runCatching {
            controller.transportControls.seekTo(targetMs)
        }
        _currentTrack.value = _currentTrack.value?.copy(
            positionMs = targetMs,
            updatedAtMs = SystemClock.elapsedRealtime(),
        )
    }

    override fun playPause() {
        val controller = activeController ?: return
        val _ignored = runCatching {
            if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        }
    }

    override fun skipNext() {
        val controller = activeController ?: return
        val _ignored = runCatching {
            controller.transportControls.skipToNext()
        }
    }

    override fun skipPrevious() {
        val controller = activeController ?: return
        val _ignored = runCatching {
            controller.transportControls.skipToPrevious()
        }
    }

    private fun attachBest(controllers: List<MediaController>) {
        val best = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()

        if (best?.sessionToken != activeController?.sessionToken) {
            val _u = runCatching { activeController?.unregisterCallback(controllerCallback) }
            activeController = best
            val _r = runCatching { best?.registerCallback(controllerCallback) }
        }
        if (best != null) {
            publishFrom(best)
        } else {
            _currentTrack.value = null
            lastArtKey = null
            artGeneration.incrementAndGet()
            _ambientColors.value = null
        }
    }

    private fun publishFrom(controller: MediaController) {
        val meta = controller.metadata ?: return
        val state = controller.playbackState
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        if (title.isEmpty()) return

        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val posMs = (state?.position ?: 0L).coerceAtLeast(0L)
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING

        _currentTrack.value = TrackInfo(
            title = title,
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            positionMs = posMs,
            isPlaying = isPlaying,
            updatedAtMs = SystemClock.elapsedRealtime(),
            sourceApp = controller.packageName.orEmpty(),
            hasReliablePosition = posMs > 0L || durationMs > 0L,
        )

        updateArtworkColors(meta, "${artist.trim()}|$title|${album.trim()}")
    }

    private fun updateArtworkColors(meta: MediaMetadata, trackKey: String) {
        val artUri = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        val bitmap = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val bmpKey = if (bitmap != null) {
            "${System.identityHashCode(bitmap)}:${bitmap.width}x${bitmap.height}:${bitmap.generationId}"
        } else {
            "none"
        }
        val fullKey = "$trackKey|${artUri.orEmpty()}|$bmpKey"
        if (fullKey == lastArtKey) return
        lastArtKey = fullKey
        val gen = artGeneration.incrementAndGet()

        if (bitmap == null && artUri.isNullOrBlank()) {
            _ambientColors.value = null
            return
        }

        val ctx = appContext
        scope.launch {
            val extracted = runCatching {
                val bmp = bitmap ?: artUri?.let { loadBitmapFromUri(ctx, it) }
                if (bmp != null) {
                    val result = extractColorsFromBitmap(bmp)
                    if (bmp !== bitmap) bmp.recycle()
                    result
                } else {
                    null
                }
            }.getOrNull()
            if (artGeneration.get() == gen && isListening.get()) {
                _ambientColors.value = extracted
            }
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        if (maxDim <= 0) return null
        var sample = 1
        while (maxDim / (sample * 2) >= 64) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun readBoundedBytes(stream: java.io.InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8_192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ART_BYTES) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun loadBitmapFromUri(context: Context?, rawUri: String): Bitmap? {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return null
        val uri = Uri.parse(trimmed)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val bytes = when (scheme) {
            "http", "https" -> {
                val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 6_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Auralis/0.1")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { readBoundedBytes(it) }
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            "content", "file" -> {
                if (context == null) return null
                context.contentResolver.openInputStream(uri)?.use { readBoundedBytes(it) }
            }
            else -> null
        } ?: return null
        return decodeSampledBytes(bytes)
    }

    private fun extractColorsFromBitmap(source: Bitmap): AmbientColors? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val maxDim = 64
        val scale = maxDim.toFloat() / max(source.width, source.height).coerceAtLeast(1)
        val tw = (source.width * scale).toInt().coerceIn(1, maxDim)
        val th = (source.height * scale).toInt().coerceIn(1, maxDim)
        val working = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            source
        }
        val scaled = Bitmap.createScaledBitmap(working, tw, th, true)
        return try {
            val pixels = IntArray(tw * th)
            scaled.getPixels(pixels, 0, tw, 0, 0, tw, th)
            AlbumArtColorExtractor.extract(pixels, tw, th)
        } finally {
            if (scaled !== working) scaled.recycle()
            if (working !== source) working.recycle()
        }
    }
}
