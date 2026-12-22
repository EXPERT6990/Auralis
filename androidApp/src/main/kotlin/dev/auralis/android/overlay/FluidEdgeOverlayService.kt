package dev.auralis.android.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import kotlin.math.sin

object FluidEdgeOverlayState {
    @Volatile var isRunning: Boolean = false
    @Volatile var isPlaying: Boolean = false
    @Volatile var energy: Float = 0f
    @Volatile var glowIntensity: Float = 1.05f
    @Volatile var colorRed: Float = 0.008f
    @Volatile var colorGreen: Float = 0.28f
    @Volatile var colorBlue: Float = 1.0f
    @Volatile var edgeTop: Boolean = true
    @Volatile var edgeBottom: Boolean = true
    @Volatile var edgeLeft: Boolean = true
    @Volatile var edgeRight: Boolean = true
    @Volatile var googleTheme: Boolean = false

    fun updateColor(rgb: List<Float>, glow: Float, googleTheme: Boolean = this.googleTheme) {
        colorRed = rgb.getOrElse(0) { 0.008f }.coerceIn(0f, 1f)
        colorGreen = rgb.getOrElse(1) { 0.28f }.coerceIn(0f, 1f)
        colorBlue = rgb.getOrElse(2) { 1.0f }.coerceIn(0f, 1f)
        glowIntensity = glow.coerceIn(0.1f, 2.5f)
        this.googleTheme = googleTheme
    }

    fun updateEdges(top: Boolean, bottom: Boolean, left: Boolean, right: Boolean) {
        edgeTop = top
        edgeBottom = bottom
        edgeLeft = left
        edgeRight = right
    }

    fun updateEnergy(raw: Float) {
        val target = if (isPlaying) raw.coerceIn(0f, 1f) else 0f
        val alpha = if (target > energy) 0.45f else 0.14f
        energy += (target - energy) * alpha
    }
}

/**
 * Click-through Android foreground overlay displaying the music-reactive Fluid Edge glow
 * around the screen perimeter with or without Auralis in the foreground.
 */
class FluidEdgeOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: FluidEdgeView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlayView == null) {
            startForegroundNotification()
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            val view = FluidEdgeView(this)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                // Draw all the way above the display cutout / notch and behind system bars.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    fitInsetsTypes = 0
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            val _ignored = runCatching { wm.addView(view, lp) }
            overlayView = view
            FluidEdgeOverlayState.isRunning = true
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "Fluid Edge Overlay", NotificationManager.IMPORTANCE_LOW)
        mgr.createNotificationChannel(ch)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Auralis")
            .setContentText("Fluid Edge overlay active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    override fun onDestroy() {
        FluidEdgeOverlayState.isRunning = false
        overlayView?.let { v ->
            val _ignored = runCatching { windowManager?.removeView(v) }
        }
        overlayView = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "dev.auralis.android.ACTION_STOP_OVERLAY"
        private const val CHANNEL_ID = "auralis_fluid_edge_overlay"
        private const val NOTIFICATION_ID = 4002
    }
}

private class FluidEdgeView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val startNs = System.nanoTime()

    private fun googleColorAt(phase: Double): Int {
        var p = phase % 1.0
        if (p < 0.0) p += 1.0
        val scaled = p * 4.0
        val i0 = scaled.toInt() % 4
        val i1 = (i0 + 1) % 4
        val t = (scaled - scaled.toInt()).toFloat()
        val s = t * t * (3f - 2f * t)
        val c0 = GOOGLE_PALETTE[i0]
        val c1 = GOOGLE_PALETTE[i1]
        val r = (Color.red(c0) + (Color.red(c1) - Color.red(c0)) * s).toInt().coerceIn(0, 255)
        val g = (Color.green(c0) + (Color.green(c1) - Color.green(c0)) * s).toInt().coerceIn(0, 255)
        val b = (Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * s).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun drawGoogleEdge(
        canvas: Canvas,
        rx: Float,
        ry: Float,
        rw: Float,
        rh: Float,
        spanX0: Float,
        spanY0: Float,
        spanX1: Float,
        spanY1: Float,
        fadeX0: Float,
        fadeY0: Float,
        fadeX1: Float,
        fadeY1: Float,
        phase: Double,
        alpha: Int,
    ) {
        val stops = 6
        val colors = IntArray(stops) { i -> googleColorAt(phase + (i.toDouble() / (stops - 1)) * 0.5) }
        val save = canvas.saveLayer(rx, ry, rx + rw, ry + rh, null)
        paint.shader = LinearGradient(spanX0, spanY0, spanX1, spanY1, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(rx, ry, rx + rw, ry + rh, paint)
        maskPaint.shader = LinearGradient(
            fadeX0,
            fadeY0,
            fadeX1,
            fadeY1,
            Color.argb(alpha, 255, 255, 255),
            Color.argb(0, 255, 255, 255),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(rx, ry, rx + rw, ry + rh, maskPaint)
        canvas.restoreToCount(save)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val t = (System.nanoTime() - startNs) / 1_000_000_000.0
        val energy = if (FluidEdgeOverlayState.isPlaying) FluidEdgeOverlayState.energy else 0f
        val pulse = (sin(t * 2.1).toFloat() * 0.5f + 0.5f) * 0.25f * energy
        val e = (energy + pulse).coerceIn(0f, 1.3f)

        val isGoogle = FluidEdgeOverlayState.googleTheme
        val alphaBase = if (isGoogle) 0.24f + e * 0.52f else 0.16f + e * 0.55f
        val alpha = (alphaBase * FluidEdgeOverlayState.glowIntensity.coerceIn(0.2f, 1.6f) * 255f)
            .toInt()
            .coerceIn(0, 220)

        val minDim = w.coerceAtMost(h)
        val thickness = minDim * (0.045f + e * 0.085f)

        if (isGoogle) {
            val phase = t * 0.14
            // Seamless perimeter rainbow: each edge sweeps 0.5 of the cycle so all 4 corners match.
            if (FluidEdgeOverlayState.edgeTop) {
                drawGoogleEdge(canvas, 0f, 0f, w, thickness, 0f, 0f, w, 0f, 0f, 0f, 0f, thickness, phase, alpha)
            }
            if (FluidEdgeOverlayState.edgeRight) {
                drawGoogleEdge(canvas, w - thickness, 0f, thickness, h, w, 0f, w, h, w, 0f, w - thickness, 0f, phase + 0.5, alpha)
            }
            if (FluidEdgeOverlayState.edgeBottom) {
                drawGoogleEdge(canvas, 0f, h - thickness, w, thickness, w, h, 0f, h, 0f, h, 0f, h - thickness, phase, alpha)
            }
            if (FluidEdgeOverlayState.edgeLeft) {
                drawGoogleEdge(canvas, 0f, 0f, thickness, h, 0f, h, 0f, 0f, 0f, 0f, thickness, 0f, phase + 0.5, alpha)
            }
        } else {
            val r = (FluidEdgeOverlayState.colorRed.coerceIn(0f, 1f) * 255f).toInt()
            val g = (FluidEdgeOverlayState.colorGreen.coerceIn(0f, 1f) * 255f).toInt()
            val b = (FluidEdgeOverlayState.colorBlue.coerceIn(0f, 1f) * 255f).toInt()
            val edgeCol = Color.argb(alpha, r, g, b)
            val clearCol = Color.argb(0, r, g, b)

            // Top
            if (FluidEdgeOverlayState.edgeTop) {
                paint.shader = LinearGradient(0f, 0f, 0f, thickness, edgeCol, clearCol, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, thickness, paint)
            }

            // Bottom
            if (FluidEdgeOverlayState.edgeBottom) {
                paint.shader = LinearGradient(0f, h, 0f, h - thickness, edgeCol, clearCol, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, h - thickness, w, h, paint)
            }

            // Left
            if (FluidEdgeOverlayState.edgeLeft) {
                paint.shader = LinearGradient(0f, 0f, thickness, 0f, edgeCol, clearCol, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, thickness, h, paint)
            }

            // Right
            if (FluidEdgeOverlayState.edgeRight) {
                paint.shader = LinearGradient(w, 0f, w - thickness, 0f, edgeCol, clearCol, Shader.TileMode.CLAMP)
                canvas.drawRect(w - thickness, 0f, w, h, paint)
            }
        }

        postInvalidateOnAnimation()
    }

    companion object {
        private val GOOGLE_PALETTE = intArrayOf(
            Color.rgb(66, 133, 244),  // #4285F4 Blue
            Color.rgb(234, 67, 53),   // #EA4335 Red
            Color.rgb(251, 188, 5),   // #FBBC05 Yellow
            Color.rgb(52, 168, 83),   // #34A853 Green
        )
    }
}
