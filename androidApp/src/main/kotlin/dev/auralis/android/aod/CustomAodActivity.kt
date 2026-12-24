package dev.auralis.android.aod

import android.os.Build
import android.os.Bundle
import android.graphics.SurfaceTexture
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.auralis.android.AndroidBackgroundMedia
import dev.auralis.android.AndroidLyricsCacheStore
import dev.auralis.android.AndroidSettingsStore
import dev.auralis.android.NativeVisualizerBridge
import dev.auralis.android.media.AndroidMediaSessionBridge
import dev.auralis.core.model.AodMouseAction
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.PresetId
import dev.auralis.ui.AuralisApp
import dev.auralis.ui.DisplayMode

/**
 * Fullscreen lock-screen / Always-On Display host launched automatically by [AodMonitorService]
 * when the screen turns off or locks. Renders the exact configured [AuralisApp] state.
 */
class CustomAodActivity : ComponentActivity() {
    private var nativeHandle: Long = 0L
    private var activeTextureView: TextureView? = null
    private var activeSurface: Surface? = null
    private var latestParams: NcsParams = NcsParams.fluidEdge()
    private var latestDisplayMode: DisplayMode = DisplayMode.LYRICS_AND_VISUALIZER
    private var latestBackgroundMode: BackgroundMode = BackgroundMode.SHADER
    private var latestIsPlaying: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableImmersiveFullscreen()

        val savedSettings = AndroidSettingsStore.load(this)
        val savedDisplayMode = DisplayMode.entries.firstOrNull { it.name == savedSettings.displayModeName }
            ?: DisplayMode.LYRICS_AND_VISUALIZER
        val savedBgMode = BackgroundMode.fromName(savedSettings.backgroundModeName)
        val savedDynStyle = DynamicShaderStyle.fromName(savedSettings.dynamicShaderStyleName)
        val savedTheme = ColorThemeMode.fromName(savedSettings.colorThemeName)
        val savedPreset = PresetId.entries.firstOrNull { it.name == savedSettings.selectedPresetName }
            ?: PresetId.FLUID_EDGE
        val savedLyricsStyle = LyricsStyle.fromName(savedSettings.lyricsStyleName)
        val savedAodMouseAction = AodMouseAction.fromName(savedSettings.aodMouseActionName)
        val lyricsCacheStore = AndroidLyricsCacheStore(applicationContext)

        latestDisplayMode = savedDisplayMode
        latestBackgroundMode = savedBgMode
        latestParams = savedSettings.params.copy(colorTheme = savedTheme.themeId)

        AndroidMediaSessionBridge.attachContext(applicationContext)
        if (AndroidMediaSessionBridge.hasAccess(this)) {
            AndroidMediaSessionBridge.start()
        }

        setContent {
            AuralisApp(
                initialParams = latestParams,
                initialDisplayMode = savedDisplayMode,
                initialInactiveBlurDp = savedSettings.inactiveBlurDp,
                initialPreset = savedPreset,
                initialLyricFontScale = savedSettings.lyricFontScale,
                initialScrimOpacity = savedSettings.scrimOpacity,
                initialLyricsStyle = savedLyricsStyle,
                initialCustomPresets = savedSettings.customPresets,
                initialOverlayEdges = savedSettings.overlayEdges(),
                initialAmbientTintEnabled = savedSettings.ambientTintEnabled,
                initialAmbientSyncVisualizer = savedSettings.ambientSyncVisualizer,
                initialBackgroundMode = savedBgMode,
                initialDynamicShaderStyle = savedDynStyle,
                initialBackgroundImagePath = savedSettings.backgroundImagePath,
                initialBackgroundColor = savedSettings.backgroundColor,
                initialColorTheme = savedTheme,
                initialAodEnabled = savedSettings.aodEnabled,
                initialAodTimeoutSeconds = savedSettings.aodTimeoutSeconds,
                initialAodMouseAction = savedAodMouseAction,
                aodActive = true,
                onExitAod = { finish() },
                mediaBridge = AndroidMediaSessionBridge,
                lyricsCacheStore = lyricsCacheStore,
                onPlayingChanged = { playing ->
                    latestIsPlaying = playing
                    NativeVisualizerBridge.setPlaying(nativeHandle, playing)
                },
                onParamsChanged = { next ->
                    latestParams = next
                    NativeVisualizerBridge.updateParams(nativeHandle, next)
                },
                backgroundImageSlot = { path, modifier ->
                    AndroidBackgroundMedia(path = path, modifier = modifier)
                },
                visualizerSlot = { modifier ->
                    AndroidView(
                        modifier = modifier,
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                isOpaque = false
                                activeTextureView = this
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(
                                        surfaceTexture: SurfaceTexture,
                                        width: Int,
                                        height: Int,
                                    ) {
                                        activeTextureView = this@apply
                                        startNativeSurface(surfaceTexture, width, height)
                                    }

                                    override fun onSurfaceTextureSizeChanged(
                                        surfaceTexture: SurfaceTexture,
                                        width: Int,
                                        height: Int,
                                    ) {
                                        if (nativeHandle == 0L && shouldRenderGpu()) {
                                            activeTextureView = this@apply
                                            startNativeSurface(surfaceTexture, width, height)
                                        } else {
                                            NativeVisualizerBridge.resizeSurface(nativeHandle, width, height)
                                        }
                                    }

                                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                        if (activeTextureView === this@apply) {
                                            activeTextureView = null
                                            stopNativeSurface()
                                        }
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                                }
                            }
                        },
                    )
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        finish()
        return true
    }

    override fun onDestroy() {
        stopNativeSurface()
        super.onDestroy()
    }

    private fun shouldRenderGpu(): Boolean =
        latestDisplayMode != DisplayMode.LYRICS_ONLY &&
            (latestBackgroundMode == BackgroundMode.SHADER || latestParams.transparentBackground)

    private fun startNativeSurface(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (!shouldRenderGpu()) return
        stopNativeSurface()
        val surface = Surface(surfaceTexture)
        if (!surface.isValid) {
            surface.release()
            return
        }
        val handle = NativeVisualizerBridge.startSurface(
            surface,
            width.coerceAtLeast(2),
            height.coerceAtLeast(2),
        )
        if (handle != 0L) {
            activeSurface = surface
            nativeHandle = handle
            NativeVisualizerBridge.updateParams(handle, latestParams)
            NativeVisualizerBridge.setPlaying(handle, latestIsPlaying)
        } else {
            surface.release()
        }
    }

    private fun stopNativeSurface() {
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) {
            NativeVisualizerBridge.stopSurface(handle)
        }
        val surface = activeSurface
        activeSurface = null
        surface?.release()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
