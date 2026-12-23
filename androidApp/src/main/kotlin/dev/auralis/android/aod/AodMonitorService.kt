package dev.auralis.android.aod

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground service that listens for `ACTION_SCREEN_OFF` (screen off / lock)
 * and launches [CustomAodActivity] with the user's exact configured Auralis screen.
 */
class AodMonitorService : Service() {
    private var receiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && isRunning) {
                val launch = Intent(this@AodMonitorService, CustomAodActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                }
                val _ignored = runCatching { startActivity(launch) }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        startForegroundNotification()
        registerScreenOffReceiver()
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Auralis Always-On Display",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Auralis AOD Armed")
            .setContentText("Custom fullscreen AOD will open when the screen turns off or locks")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerScreenOffReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenOffReceiver, filter)
        }
        receiverRegistered = true
    }

    override fun onDestroy() {
        isRunning = false
        if (receiverRegistered) {
            val _ignored = runCatching { unregisterReceiver(screenOffReceiver) }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "dev.auralis.android.ACTION_START_AOD"
        const val ACTION_STOP = "dev.auralis.android.ACTION_STOP_AOD"
        private const val CHANNEL_ID = "auralis_aod_monitor"
        private const val NOTIFICATION_ID = 4003

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
