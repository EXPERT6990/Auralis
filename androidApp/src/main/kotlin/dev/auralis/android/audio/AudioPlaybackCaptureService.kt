package dev.auralis.android.audio

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.auralis.android.NativeVisualizerBridge
import dev.auralis.android.overlay.FluidEdgeOverlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Captures internal Android playback audio (Android 10+ / API 29+) via `AudioPlaybackCapture`
 * and streams mono PCM directly to Rust's `FftAnalyzer` over JNI.
 *
 * Strictly captures playback (`USAGE_MEDIA`, `USAGE_GAME`, `USAGE_UNKNOWN`) — never the microphone.
 */
class AudioPlaybackCaptureService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            lastStatus = "AudioPlaybackCapture requires Android 10+"
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            lastStatus = "MediaProjection denied"
            stopSelf()
            return START_NOT_STICKY
        }

        mediaProjection = projection
        isRunning = true
        lastStatus = "Internal playback capture active (no mic)"
        startAudioRecordLoop(projection)
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecordLoop(projection: MediaProjection) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        captureJob?.cancel()
        captureJob = serviceScope.launch {
            val sampleRate = 44_100
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(2048)

            val record = runCatching {
                AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
            }.getOrNull()

            if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
                lastStatus = "AudioPlaybackCapture failed to initialize"
                isRunning = false
                stopSelf()
                return@launch
            }

            audioRecord = record
            val pcmBuffer = ShortArray(512)
            val silence = ShortArray(512)

            val _start = runCatching { record.startRecording() }
            while (isActive) {
                val read = record.read(pcmBuffer, 0, pcmBuffer.size)
                if (read > 0) {
                    var peak = 0
                    for (i in 0 until read) {
                        val v = kotlin.math.abs(pcmBuffer[i].toInt())
                        if (v > peak) peak = v
                    }
                    val normEnergy = if (peak < 16) 0f else (peak / 18_000f).coerceIn(0f, 1f)
                    FluidEdgeOverlayState.updateEnergy(normEnergy)

                    val handle = NativeVisualizerBridge.activeHandle
                    if (handle != 0L && NativeVisualizerBridge.isPlaybackActive) {
                        if (peak < 16) {
                            NativeVisualizerBridge.pushPcm(handle, silence, read)
                        } else {
                            NativeVisualizerBridge.pushPcm(handle, pcmBuffer, read)
                        }
                    }
                }
            }
        }
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Internal Audio Visualizer",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Auralis")
            .setContentText("Syncing visualizer with internal playback audio")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()

        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
    }

    override fun onDestroy() {
        captureJob?.cancel()
        val _stopRec = runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        val _stopProj = runCatching { mediaProjection?.stop() }
        mediaProjection = null
        isRunning = false
        lastStatus = "Internal playback capture stopped"
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "dev.auralis.android.ACTION_STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val CHANNEL_ID = "auralis_audio_capture"
        private const val NOTIFICATION_ID = 4001

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var lastStatus: String = "Tap Enable Internal Audio Capture (never uses mic)."
    }
}
