package dev.auralis.android.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.MediaSessionBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    private val _currentTrack = MutableStateFlow<TrackInfo?>(null)
    override val currentTrack: StateFlow<TrackInfo?> = _currentTrack.asStateFlow()

    private var appContext: Context? = null
    private var manager: MediaSessionManager? = null
    private var activeController: MediaController? = null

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
        manager = mgr
        val component = ComponentName(ctx, AuralisNotificationListenerService::class.java)
        val _ignored = runCatching {
            mgr.removeOnActiveSessionsChangedListener(sessionsListener)
            mgr.addOnActiveSessionsChangedListener(sessionsListener, component)
            attachBest(mgr.getActiveSessions(component))
        }
    }

    override fun stop() {
        val _ignored = runCatching {
            activeController?.unregisterCallback(controllerCallback)
            manager?.removeOnActiveSessionsChangedListener(sessionsListener)
        }
        activeController = null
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
    }
}
