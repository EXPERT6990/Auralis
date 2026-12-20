package dev.auralis.android

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import dev.auralis.android.media.AndroidMediaSessionBridge
import dev.auralis.core.model.NcsParams
import dev.auralis.ui.AuralisApp

class MainActivity : ComponentActivity() {
    private var hasNotificationAccess by mutableStateOf(false)
    private var nativeHandle: Long = 0L
    private var latestParams: NcsParams = NcsParams.fluidEdge()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidMediaSessionBridge.attachContext(applicationContext)
        refreshAccessAndStart()

        val coreVersion = NativeVisualizerBridge.coreVersion()
        val nativeLabel = if (coreVersion != null) {
            "Native wgpu core v$coreVersion"
        } else {
            "Native core not loaded"
        }

        setContent {
            AuralisApp(
                initialParams = latestParams,
                mediaBridge = AndroidMediaSessionBridge,
                nativeStatus = nativeLabel,
                bannerMessage = if (!hasNotificationAccess) {
                    "Grant Notification Access for live song sync"
                } else {
                    null
                },
                bannerActionLabel = "Enable",
                onBannerAction = ::openNotificationAccessSettings,
                onParamsChanged = { next ->
                    latestParams = next
                    NativeVisualizerBridge.updateParams(nativeHandle, next)
                },
                visualizerSlot = { modifier ->
                    AndroidView(
                        modifier = modifier,
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        stopNativeSurface()
                                        val handle = NativeVisualizerBridge.startSurface(
                                            holder.surface,
                                            width.coerceAtLeast(1),
                                            height.coerceAtLeast(1),
                                        )
                                        nativeHandle = handle
                                        if (handle != 0L) {
                                            NativeVisualizerBridge.updateParams(handle, latestParams)
                                        }
                                    }

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int,
                                    ) {
                                        NativeVisualizerBridge.resizeSurface(nativeHandle, width, height)
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        stopNativeSurface()
                                    }
                                })
                            }
                        },
                    )
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAccessAndStart()
    }

    override fun onDestroy() {
        stopNativeSurface()
        AndroidMediaSessionBridge.stop()
        super.onDestroy()
    }

    private fun stopNativeSurface() {
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) {
            NativeVisualizerBridge.stopSurface(handle)
        }
    }

    private fun refreshAccessAndStart() {
        hasNotificationAccess = AndroidMediaSessionBridge.hasAccess(this)
        if (hasNotificationAccess) {
            AndroidMediaSessionBridge.start()
        }
    }

    private fun openNotificationAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        startActivity(intent)
    }
}
