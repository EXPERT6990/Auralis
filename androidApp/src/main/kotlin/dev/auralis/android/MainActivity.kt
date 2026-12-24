package dev.auralis.android

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import dev.auralis.android.aod.AodMonitorService
import dev.auralis.android.audio.AudioPlaybackCaptureService
import dev.auralis.android.media.AndroidMediaSessionBridge
import dev.auralis.android.overlay.FluidEdgeOverlayService
import dev.auralis.android.overlay.FluidEdgeOverlayState
import dev.auralis.core.model.AodMouseAction
import dev.auralis.core.model.BackgroundMode
import dev.auralis.core.model.ColorThemeMode
import dev.auralis.core.model.DynamicShaderStyle
import dev.auralis.core.model.LyricsStyle
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.OverlayEdges
import dev.auralis.core.model.PresetId
import dev.auralis.ui.AuralisApp
import dev.auralis.ui.DisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var hasNotificationAccess by mutableStateOf(false)
    private var captureRunning by mutableStateOf(false)
    private var overlayRunning by mutableStateOf(false)
    private var gpuStatus by mutableStateOf("Initializing GPU...")
    private var audioStatusText by mutableStateOf(AudioPlaybackCaptureService.lastStatus)
    private var nativeHandle: Long = 0L
    private var activeTextureView: TextureView? = null
    private var activeSurface: Surface? = null
    private var latestParams: NcsParams = NcsParams.fluidEdge()
    private var latestOverlayEdges: OverlayEdges = OverlayEdges()
    private var latestIsPlaying: Boolean = false
    private var latestDisplayMode by mutableStateOf(DisplayMode.LYRICS_AND_VISUALIZER)
    private var latestBackgroundMode by mutableStateOf(BackgroundMode.SHADER)
    private var pickedBgPath by mutableStateOf<String?>(null)
    private var pickedBgNonce by mutableIntStateOf(0)

    private val pickBackgroundLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val copied = withContext(Dispatchers.IO) {
                    copyPickedBackgroundMedia(applicationContext, uri)
                }
                if (copied != null) {
                    pickedBgPath = copied
                    pickedBgNonce += 1
                }
            }
        }
    }

    private val requestAudioCapturePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchMediaProjectionPrompt()
        } else {
            audioStatusText = "Permission denied (Android requires RECORD_AUDIO flag for internal playback capture)."
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, AudioPlaybackCaptureService::class.java).apply {
                putExtra(AudioPlaybackCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(AudioPlaybackCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            captureRunning = true
            audioStatusText = "Starting internal playback capture (no mic)..."
        } else {
            audioStatusText = "Playback capture cancelled."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        val savedSettings = AndroidSettingsStore.load(this)
        val savedDisplayMode = DisplayMode.entries.firstOrNull { it.name == savedSettings.displayModeName }
            ?: DisplayMode.LYRICS_AND_VISUALIZER
        latestDisplayMode = savedDisplayMode
        val savedBackgroundMode = BackgroundMode.fromName(savedSettings.backgroundModeName)
        val savedDynamicShaderStyle = DynamicShaderStyle.fromName(savedSettings.dynamicShaderStyleName)
        latestBackgroundMode = savedBackgroundMode
        val savedColorTheme = ColorThemeMode.fromName(savedSettings.colorThemeName)
        latestParams = savedSettings.params.copy(colorTheme = savedColorTheme.themeId)
        val savedPreset = PresetId.entries.firstOrNull { it.name == savedSettings.selectedPresetName }
            ?: PresetId.FLUID_EDGE
        val savedLyricsStyle = LyricsStyle.fromName(savedSettings.lyricsStyleName)
        val savedAodMouseAction = AodMouseAction.fromName(savedSettings.aodMouseActionName)
        val savedOverlayEdges = savedSettings.overlayEdges()
        syncAodService(savedSettings.aodEnabled)
        latestOverlayEdges = savedOverlayEdges
        FluidEdgeOverlayState.updateColor(
            latestParams.color,
            latestParams.glowIntensity,
            googleTheme = latestParams.colorTheme == ColorThemeMode.GOOGLE.themeId,
        )
        FluidEdgeOverlayState.updateEdges(
            savedOverlayEdges.top,
            savedOverlayEdges.bottom,
            savedOverlayEdges.left,
            savedOverlayEdges.right,
        )
        val lyricsCacheStore = AndroidLyricsCacheStore(applicationContext)

        AndroidMediaSessionBridge.attachContext(applicationContext)
        refreshState()

        val coreVersion = NativeVisualizerBridge.coreVersion()
        val versionPrefix = if (coreVersion != null) "wgpu v$coreVersion" else "Native core missing"

        setContent {
            // Poll native GPU backend status & capture status lightly so Settings always reflects truth.
            LaunchedEffect(Unit) {
                while (true) {
                    captureRunning = AudioPlaybackCaptureService.isRunning
                    overlayRunning = FluidEdgeOverlayState.isRunning
                    audioStatusText = AudioPlaybackCaptureService.lastStatus
                    if (nativeHandle != 0L) {
                        gpuStatus = NativeVisualizerBridge.rendererStatus(nativeHandle)
                    }
                    delay(750L)
                }
            }

            AuralisApp(
                initialParams = latestParams,
                initialDisplayMode = savedDisplayMode,
                initialInactiveBlurDp = savedSettings.inactiveBlurDp,
                initialPreset = savedPreset,
                initialLyricFontScale = savedSettings.lyricFontScale,
                initialScrimOpacity = savedSettings.scrimOpacity,
                initialLyricsStyle = savedLyricsStyle,
                initialCustomPresets = savedSettings.customPresets,
                initialOverlayEdges = savedOverlayEdges,
                initialAmbientTintEnabled = savedSettings.ambientTintEnabled,
                initialAmbientSyncVisualizer = savedSettings.ambientSyncVisualizer,
                initialBackgroundMode = savedBackgroundMode,
                initialDynamicShaderStyle = savedDynamicShaderStyle,
                initialBackgroundImagePath = savedSettings.backgroundImagePath,
                initialBackgroundColor = savedSettings.backgroundColor,
                initialColorTheme = savedColorTheme,
                initialAodEnabled = savedSettings.aodEnabled,
                initialAodTimeoutSeconds = savedSettings.aodTimeoutSeconds,
                initialAodMouseAction = savedAodMouseAction,
                aodStatus = if (savedSettings.aodEnabled || AodMonitorService.isRunning) {
                    "Armed: opens fullscreen Auralis AOD automatically when screen turns off or locks."
                } else {
                    "Launches fullscreen Custom AOD automatically when the screen locks."
                },
                onAodSettingsChanged = { enabled, _, _ ->
                    syncAodService(enabled)
                },
                pickedBackgroundImagePath = pickedBgPath,
                pickedBackgroundImageNonce = pickedBgNonce,
                mediaBridge = AndroidMediaSessionBridge,
                lyricsCacheStore = lyricsCacheStore,
                nativeStatus = "$versionPrefix • ${
                    when {
                        latestDisplayMode == DisplayMode.LYRICS_ONLY -> "GPU paused (Lyrics Only)"
                        latestBackgroundMode != BackgroundMode.SHADER -> "GPU paused (${latestBackgroundMode.label})"
                        else -> gpuStatus
                    }
                }",
                bannerMessage = if (!hasNotificationAccess) {
                    "Grant Notification Access for live song sync"
                } else {
                    null
                },
                bannerActionLabel = "Enable",
                onBannerAction = ::openNotificationAccessSettings,
                audioStatus = "$audioStatusText\nInternal playback only — microphone is never used.",
                audioActionLabel = if (captureRunning) "Stop Audio Capture" else "Enable Internal Audio Capture",
                onAudioAction = {
                    if (AudioPlaybackCaptureService.isRunning) {
                        stopAudioCapture()
                    } else {
                        beginAudioCaptureFlow()
                    }
                },
                onPlayingChanged = { playing ->
                    latestIsPlaying = playing
                    FluidEdgeOverlayState.isPlaying = playing
                    NativeVisualizerBridge.setPlaying(nativeHandle, playing)
                },
                onDisplayModeChanged = { mode ->
                    latestDisplayMode = mode
                    syncNativeSurfaceState()
                },
                onBackgroundModeChanged = { mode ->
                    latestBackgroundMode = mode
                    syncNativeSurfaceState()
                },
                onPickBackgroundImage = {
                    pickBackgroundLauncher.launch(arrayOf("image/*"))
                },
                backgroundImageSlot = { path, modifier ->
                    AndroidBackgroundMedia(path = path, modifier = modifier)
                },
                overlayEnabled = overlayRunning,
                overlayStatus = if (!Settings.canDrawOverlays(this)) {
                    "Requires Display over other apps permission."
                } else if (overlayRunning) {
                    "Running over other apps (click-through)."
                } else {
                    "Shows Fluid Edge glow even when Auralis is closed."
                },
                onToggleOverlay = ::toggleFluidEdgeOverlay,
                onStopOverlay = {
                    if (FluidEdgeOverlayState.isRunning) {
                        val stopIntent = Intent(this, FluidEdgeOverlayService::class.java).apply {
                            action = FluidEdgeOverlayService.ACTION_STOP
                        }
                        startService(stopIntent)
                    }
                    overlayRunning = false
                },
                onOverlayEdgesChanged = { edges ->
                    latestOverlayEdges = edges
                    FluidEdgeOverlayState.updateEdges(edges.top, edges.bottom, edges.left, edges.right)
                },
                onParamsChanged = { next ->
                    val transparencyChanged = next.transparentBackground != latestParams.transparentBackground
                    latestParams = next
                    FluidEdgeOverlayState.updateColor(
                        next.color,
                        next.glowIntensity,
                        googleTheme = next.colorTheme == ColorThemeMode.GOOGLE.themeId,
                    )
                    NativeVisualizerBridge.updateParams(nativeHandle, next)
                    if (transparencyChanged) {
                        syncNativeSurfaceState()
                    }
                },
                onAppSettingsChanged = { settings ->
                    AndroidSettingsStore.save(this, settings)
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
                                        if (nativeHandle == 0L && shouldRunNativeSurface()) {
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
        refreshState()
    }

    override fun onDestroy() {
        stopNativeSurface()
        AndroidMediaSessionBridge.stop()
        super.onDestroy()
    }

    private fun beginAudioCaptureFlow() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchMediaProjectionPrompt()
        } else {
            requestAudioCapturePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun launchMediaProjectionPrompt() {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun stopAudioCapture() {
        val stopIntent = Intent(this, AudioPlaybackCaptureService::class.java).apply {
            action = AudioPlaybackCaptureService.ACTION_STOP
        }
        startService(stopIntent)
        captureRunning = false
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun shouldRunNativeSurface(): Boolean =
        latestDisplayMode != DisplayMode.LYRICS_ONLY &&
            (latestBackgroundMode == BackgroundMode.SHADER || latestParams.transparentBackground)

    private fun syncNativeSurfaceState() {
        if (!shouldRunNativeSurface()) {
            stopNativeSurface()
            gpuStatus = if (latestDisplayMode == DisplayMode.LYRICS_ONLY) {
                "GPU paused (Lyrics Only)"
            } else {
                "GPU paused (${latestBackgroundMode.label})"
            }
        } else if (nativeHandle == 0L) {
            gpuStatus = "Initializing GPU..."
            val view = activeTextureView
            val st = view?.surfaceTexture
            if (view != null && st != null) {
                startNativeSurface(st, view.width, view.height)
            }
        }
    }

    private fun startNativeSurface(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (!shouldRunNativeSurface()) return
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
            gpuStatus = NativeVisualizerBridge.rendererStatus(handle)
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

    private fun refreshState() {
        hasNotificationAccess = AndroidMediaSessionBridge.hasAccess(this)
        if (hasNotificationAccess) {
            AndroidMediaSessionBridge.start()
        }
        captureRunning = AudioPlaybackCaptureService.isRunning
        overlayRunning = FluidEdgeOverlayState.isRunning
        FluidEdgeOverlayState.updateColor(
            latestParams.color,
            latestParams.glowIntensity,
            googleTheme = latestParams.colorTheme == ColorThemeMode.GOOGLE.themeId,
        )
        FluidEdgeOverlayState.updateEdges(
            latestOverlayEdges.top,
            latestOverlayEdges.bottom,
            latestOverlayEdges.left,
            latestOverlayEdges.right,
        )
    }

    private fun toggleFluidEdgeOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
            return
        }
        if (FluidEdgeOverlayState.isRunning) {
            val stopIntent = Intent(this, FluidEdgeOverlayService::class.java).apply {
                action = FluidEdgeOverlayService.ACTION_STOP
            }
            startService(stopIntent)
            overlayRunning = false
        } else {
            FluidEdgeOverlayState.updateColor(
                latestParams.color,
                latestParams.glowIntensity,
                googleTheme = latestParams.colorTheme == ColorThemeMode.GOOGLE.themeId,
            )
            FluidEdgeOverlayState.updateEdges(
                latestOverlayEdges.top,
                latestOverlayEdges.bottom,
                latestOverlayEdges.left,
                latestOverlayEdges.right,
            )
            FluidEdgeOverlayState.isPlaying = latestIsPlaying
            ContextCompat.startForegroundService(this, Intent(this, FluidEdgeOverlayService::class.java))
            overlayRunning = true
        }
    }

    private fun openNotificationAccessSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun syncAodService(enabled: Boolean) {
        if (enabled) {
            if (!AodMonitorService.isRunning) {
                val startIntent = Intent(this, AodMonitorService::class.java).apply {
                    action = AodMonitorService.ACTION_START
                }
                ContextCompat.startForegroundService(this, startIntent)
            }
        } else if (AodMonitorService.isRunning) {
            val stopServiceIntent = Intent(this, AodMonitorService::class.java).apply {
                action = AodMonitorService.ACTION_STOP
            }
            startService(stopServiceIntent)
        }
    }
}
