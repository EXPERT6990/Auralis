# Auralis — Architecture & Contracts

Last verified against the live codebase. Keep this file synchronized whenever files, JSON keys, or JNI exports change.

## Module & File Map

```text
Auralis/
├── LICENSE                          # GNU GPL v3.0 (required for adapted WayVes / GLava shader code)
├── THIRD_PARTY_NOTICES.md           # WayVes (GPL-3.0-only), GLava (GPL-3.0), webgl-noise (MIT) notices
├── AGENTS.md                        # Canonical rules for all coding agents
├── CLAUDE.md                        # Pointer -> AGENTS.md
├── GEMINI.md                        # Pointer -> AGENTS.md
├── .github/copilot-instructions.md  # Pointer -> AGENTS.md
├── .cursorrules                     # Pointer -> AGENTS.md
├── README.md                        # User quick-start
├── docs/
│   ├── ARCHITECTURE.md              # This file
│   └── STATUS.md                    # Living progress & backlog
├── scripts/
│   ├── build-android-core.sh        # Builds arm64-v8a release libauralis_visualizer_core.so into jniLibs/
│   └── build-desktop-overlay.sh     # Builds native Linux Wayland gtk4-layer-shell overlay helper
├── visualizer-core/                 # Rust + wgpu 31 + WGSL engine
│   ├── Cargo.toml                   # Features: default = ["preview"] (winit optional)
│   └── src/
│       ├── lib.rs                   # Crate exports
│       ├── params.rs                # NcsParams, NcsUniforms, PresetId, JSON save/load, max_fps
│       ├── audio.rs                 # AudioFrame, AudioProcessor, FftAnalyzer (rustfft), demo_audio_frame
│       ├── audio_capture.rs         # Linux PipeWire/PulseAudio monitor via `parec -d @DEFAULT_MONITOR@`
│       ├── pipeline.rs              # VisualizerPipeline trait
│       ├── pipelines/
│       │   ├── mod.rs               # VisualizerRouter switching NcsPipeline (0..=4) <-> PrismRingPipeline (5..=6) <-> FluidPipeline (7..=8)
│       │   ├── ncs.rs               # NcsPipeline (clear + atomic scatter + resolve/glow, plus Lite fallback)
│       │   ├── prism.rs             # Dedicated PrismRingPipeline (iridescent orbital halo, zero compute/atomics)
│       │   └── fluid.rs             # Music-reactive Eulerian Navier-Stokes FluidPipeline (ping-pong Rgba16Float fragment passes)
│       ├── shaders/
│       │   ├── ncs.wgsl             # Exact 3-pass atomic WGSL (4D periodic Perlin pnoise, real color tracking, multi-pass GLava/WayVes glow)
│       │   ├── ncs_lite.wgsl        # Ultra-low-cost single-pass WGSL NCS sphere (zero compute/atomics, 624B uniform)
│       │   ├── prism_ring.wgsl      # Dedicated holographic orbital ring shader (DiscordStyle inspiration, no logo)
│       │   └── fluid.wgsl           # Pure fragment-pass Navier-Stokes fluid simulation (splat/curl/vorticity/pressure/advect/composite)
│       ├── renderer.rs              # Desktop winit/wgpu renderer (`cfg(feature = "preview")`)
│       ├── offscreen.rs             # Headless offscreen wgpu renderer -> RGBA bytes (Desktop JNA embed)
│       ├── android_surface.rs       # Android ANativeWindow wgpu render thread (`cfg(target_os = "android")`)
│       ├── ffi.rs                   # C ABI + Android JNI entry points
│       └── bin/preview.rs           # Standalone preview binary with hot-reload & Max FPS pacing
├── core/                            # KMP domain library (no UI, no OS leaks)
│   ├── build.gradle.kts             # kotlin-multiplatform + android-kmp-library + serialization
│   └── src/
│       ├── commonMain/kotlin/dev/auralis/core/
│       │   ├── color/AlbumArtColorExtractor.kt # Zero-dep ARGB -> primary/secondary sRGB + linear palette extractor
│       │   ├── model/VisualizerParams.kt    # Mirrors params.rs (snake_case @SerialName, incl. color_theme)
│       │   ├── model/AppSettings.kt         # Persisted params + BackgroundMode + ColorThemeMode + ambient tinting + lyrics/presets/edges
│       │   ├── model/TrackInfo.kt           # LyricSyncType, LyricWord, LyricLine, TrackInfo
│       │   ├── lyrics/LrcParser.kt          # Standard + Enhanced LRC + word interpolation
│       │   ├── lyrics/TtmlParser.kt         # Apple/BetterLyrics TTML word-by-word parser
│       │   ├── lyrics/LyricsCacheStore.kt   # OS-agnostic persistent lyrics cache contract & FNV-1a key helper
│       │   ├── lyrics/LrclibLyricsRepository.kt # BetterLyrics -> SimpMusic -> LRCLIB + memory/disk cache
│       │   └── platform/
│       │       ├── PlatformContracts.kt     # MediaSessionBridge (+ playPause/skip/ambientColors), AudioCaptureBridge, OverlayController
│       │       └── HttpClient.kt            # expect httpGetText() & monotonicTimeMs()
│       ├── jvmMain/.../HttpClient.jvm.kt
│       ├── androidMain/.../HttpClient.android.kt
│       ├── commonTest/kotlin/dev/auralis/core/
│       │   ├── color/AlbumArtColorExtractorTest.kt
│       │   ├── lyrics/LrcParserTest.kt
│       │   ├── lyrics/LyricsCacheTest.kt
│       │   ├── model/AppSettingsTest.kt
│       │   └── model/VisualizerParamsTest.kt
│       └── jvmTest/kotlin/dev/auralis/core/
│           └── lyrics/LyricsCacheRepositoryTest.kt
├── composeApp/                      # Shared Compose Multiplatform UI (OS-agnostic)
│   └── src/
│       ├── commonMain/kotlin/dev/auralis/ui/
│       │   ├── AuralisApp.kt            # Root fullscreen stage, lyrics overlay, playback HUD, sliders
│       │   ├── AuralisSettingsState.kt  # @Stable state holder keeping Compose lambda sizes small (prevents ART VerifyError)
│       │   ├── AuralisSettingsPanel.kt  # SettingsOverlayPanel + Display, Lyrics, Audio, About tabs
│       │   ├── VisualizerSettingsTab.kt # Style-aware Visualizer sub-tabs (Style, Color & Glow, Form & Sphere, Fractal & Flow, Audio DSP)
│       │   └── PlatformInfo.kt          # expect platformDisplayName()
│       ├── jvmMain/.../PlatformInfo.jvm.kt
│       └── androidMain/.../PlatformInfo.android.kt
├── desktopApp/                      # JVM Desktop host (Linux / Windows)
│   ├── native/
│   │   └── auralis-overlay.c        # GTK4 + gtk4-layer-shell transparent click-through Fluid Edge overlay (+ Google Theme)
│   └── src/jvmMain/kotlin/dev/auralis/desktop/
│       ├── Main.kt                  # Single-screen embedded visualizerSlot, backgroundImageSlot, MPRIS bridge, GPU pause
│       ├── DesktopBackgroundMedia.kt # Zero-dep Skia Codec image + animated GIF background renderer & file dialog
│       ├── DesktopNativeVisualizer.kt # JNA wrapper around auralis_offscreen_* -> ImageBitmap
│       ├── DesktopFluidEdgeOverlay.kt # Controls native Wayland click-through overlay (per-edge + theme stdin IPC)
│       ├── DesktopAodMonitor.kt     # Linux D-Bus ScreenSaver lock + global MouseInfo idle AOD trigger
│       ├── DesktopLyricsCacheStore.kt # On-disk JSON lyrics cache (`~/.cache/auralis/lyrics/`)
│       ├── LinuxMprisMediaBridge.kt # MPRIS2 via `gdbus` + stuck-Position fix + artUrl -> ambientColors + transport controls
│       └── DesktopVisualizerHost.kt # DesktopPresetStore + standalone `auralis-preview` helper
│   └── src/jvmTest/kotlin/dev/auralis/desktop/
│       └── DesktopLyricsCacheStoreTest.kt # Filesystem atomic write, corrupt-delete, eviction, clear tests
└── androidApp/                      # Thin Android host (no direct Compose material3/foundation deps)
    └── src/main/
        ├── AndroidManifest.xml      # INTERNET + AuralisNotificationListenerService
        ├── res/values/strings.xml
        ├── jniLibs/arm64-v8a/libauralis_visualizer_core.so  # Generated by scripts/build-android-core.sh
        └── kotlin/dev/auralis/android/
            ├── MainActivity.kt      # Immersive fullscreen (above notch), OpenDocument media picker, translucent TextureView + GPU pause
            ├── BackgroundMediaView.kt # Zero-dep ImageDecoder/AnimatedImageDrawable (API 28+) & Movie fallback GIF renderer
            ├── AndroidSettingsStore.kt # Persists AppSettings to filesDir/auralis_settings.json
            ├── AndroidLyricsCacheStore.kt # On-disk JSON lyrics cache (cacheDir/lyrics_cache)
            ├── NativeVisualizerBridge.kt
            ├── audio/AudioPlaybackCaptureService.kt # Internal playback PCM -> Rust rustfft (no mic)
            ├── aod/AodMonitorService.kt           # ACTION_SCREEN_OFF FGS launching CustomAodActivity
            ├── aod/CustomAodActivity.kt           # Fullscreen lock-screen AOD hosting exact AuralisApp state
            ├── overlay/FluidEdgeOverlayService.kt   # Click-through Fluid Edge background overlay (+ Google Theme)
            └── media/AndroidMediaSessionBridge.kt   # seekTo + playPause/skip + album-art -> ambientColors
```

## Cross-Language Contracts

### 1. Preset JSON (`~/.config/auralis/preset.json`)
Shared between Rust (`NcsParams` in `visualizer-core/src/params.rs`) and Kotlin (`NcsParams` in `core/.../VisualizerParams.kt`).
- Keys are **`snake_case`** (`particle_density`, `sphere_radius_ratio`, `glow_intensity`, `radial_displacement`, `max_fps`, etc.).
- `max_fps` defaults to `60` (`0` = uncapped) with `#[serde(default = "default_max_fps")]`.
- `visualizer_style` defaults to `2` (`0` = NCS Sphere, `1` = Fluid Edge, `2` = Sphere + Fluid Edge, `3` = NCS Lite single-pass low-end, `4` = NCS Lite + Fluid Edge, `5` = Prism Ring iridescent orbital halo, `6` = Prism + Fluid Edge, `7` = Fluid Sim Navier-Stokes, `8` = Fluid Sim + Fluid Edge) with `#[serde(default = "default_visualizer_style")]`. Fresh Android installs default to `NCS Lite` (`PresetId.LOW_END_NCS`, style `3`).
- `PresetId` variants (12 total): `fluid_edge` (default), `classic_blue` (`Classic Blue (GLava)`), `wayves_default` (`WayVes Default`), `wayves_mic` (`WayVes Pink Mic`), `wayves_shell` (`WayVes Shell`), `glava_purple` (`GLava Purple`), `glava_crimson` (`GLava Crimson`), `android_style` (`Android Neon`), `ultra_sphere` (`Ultra Sphere`), `low_end_ncs` (`NCS Lite`), `prism_ring` (`Prism Ring`), `fluid_sim` (`Fluid Sim`).
- `transparent_background` defaults to `false` (`#[serde(default)]`, `flags.w & 32u` in `ncs.wgsl`/`ncs_lite.wgsl`, `counts.w & 2u` in `prism_ring.wgsl`, `flags.w & 2u` in `fluid.wgsl`). Emits premultiplied RGBA so custom `Image/GIF`, `Dynamic Shader`, or `Solid Color` backgrounds render directly beneath the live visualizer (Skia `ColorAlphaType.PREMUL` on Desktop, translucent `TextureView` on Android).
- Full GLava + WayVes uniform parity (`#[serde(default)]` backward-compatible): `grid_type` (`0`=Rect Sheet, `1`=Spherical Grid, `2`=Polar Rings), `grid_z_layers`, `grid_z_size`, `form_scale`, `rotation_angles`, `rotation_center`, `sphere_strength`, `sphere_center`, `sphere_scale`, `outer_clamp_enabled`, `opacity_multiplier`, `color_blend_subtract`, `color_tracking` (real atomic RGBA buffer lazily allocated), `glow_size_y_ratio`, `glow_offset_angle`, `glow_max_angle`, `glow_color_influence`, `glow_on_top`, `glow_passes` (`1..3`), `glow_blend_mode` (`0`=Additive, `1`=Overlay across GLava, WayVes, and Lite shaders), `glow_mode` (`0`=GLava `dist + dist/pow(len, p)`, `1`=WayVes `glowLightVal`), `audio_exponent`, `audio_sample_points[9]`, `audio_sample_diffs[9]` (Point 0/Δ0 drives bass radius pulse; Points 1–8/Δ1–8 feed the 8-band sorted fractal response), `noise_type` (`0`=normal, `1`=abs ridged), `constant_noise_multiplier`, `affect_opacity`, `affect_size`, `noise_loop`, `noise_loop_frames`, `fractal_dimensions[4]`, plus WayVes host Audio DSP settings (`audio_gravity`, `audio_average_frames`, `audio_smooth_factor`, `audio_adjacent_samples`, `audio_sample_mode`, `audio_round_formula`, `audio_hybrid_weight`, `audio_fft_scale`, `audio_fft_cutoff`).
- `NcsUniforms` is 368 bytes (16-byte aligned; `NcsLiteUniforms` is 624 bytes). `NcsUniforms.bass` carries `audio_radius` from `audio_sample_points[0]`/`diffs[0]` and `NcsUniforms.displace[3]` carries the CPU-computed 8-band sorted fractal audio response (`compute_wayves_audio_ex`).
- `color_theme` defaults to `0` (`0` = Custom / Default, `1` = Google Theme dynamic rainbow) with `#[serde(default)]` and maps to `NcsUniforms.flags[2]`.
- `edge_dynamic` defaults to `true` (`flags.w & 16u` in both `ncs.wgsl` and `ncs_lite.wgsl`), smoothly rotating an asymmetric 12-band FFT wave around the Fluid Edge perimeter (`false` = uniform pulse).
- `color` and `glow_color` are **linear-space RGB** `[f32; 3]`.
- Spatial values (`sphere_radius_ratio`, `glow_size_ratio`, `displace`) are ratios of `min(viewport.x, viewport.y) * 0.5`.
- On Desktop, Compose writes `preset.json` and `auralis-preview --preset <path>` hot-reloads on mtime change (~250 ms).

### 1b. App Settings JSON (`settings.json` / `auralis_settings.json`)
Extends `NcsParams` with backward-compatible defaults across Android and Desktop:
- `ambient_tint_enabled` (default `true`) and `ambient_sync_visualizer` (default `false`).
- `background_mode` (`"SHADER"`, `"IMAGE"`, `"SOLID_COLOR"`, `"DYNAMIC_SHADER"`, default `"SHADER"`), `dynamic_shader_style` (`"COLORED_BLEND"`, `"SYNC_SONG_ART"`, default `"COLORED_BLEND"`), `background_image_path` (default `""`), and `background_color` (sRGB `[r, g, b]`, default `[0.02, 0.03, 0.06]`).
- `color_theme` (`"CUSTOM"`, `"GOOGLE"`, default `"CUSTOM"`).
- Desktop Wayland overlay stdin IPC: `state <r> <g> <b> <glow> <energy> <playing> <top> <bottom> <left> <right> [theme]` (optional 11th `theme`: `0` = custom, `1` = Google rainbow; non-finite floats rejected).

### 2. Android JNI Exports (`visualizer-core/src/ffi.rs` ↔ `NativeVisualizerBridge.kt`)
All 9 symbols exported from `libauralis_visualizer_core.so`:
1. `Java_dev_auralis_android_NativeVisualizerBridge_nativeCoreVersion() -> jstring`
2. `Java_dev_auralis_android_NativeVisualizerBridge_nativeStartSurface(surface, width, height) -> jlong`
3. `Java_dev_auralis_android_NativeVisualizerBridge_nativeResizeSurface(handle, width, height)`
4. `Java_dev_auralis_android_NativeVisualizerBridge_nativeUpdateParamsJson(handle, json)`
5. `Java_dev_auralis_android_NativeVisualizerBridge_nativeUpdateAudio(handle, spectrum, bass, mid, treble, energy)`
6. `Java_dev_auralis_android_NativeVisualizerBridge_nativePushPcm(handle, pcm, count)`
7. `Java_dev_auralis_android_NativeVisualizerBridge_nativeSetPlaying(handle, isPlaying)`
8. `Java_dev_auralis_android_NativeVisualizerBridge_nativeRendererStatus(handle) -> jstring`
9. `Java_dev_auralis_android_NativeVisualizerBridge_nativeStopSurface(handle)`

Lifecycle invariant: `AndroidSurfaceRenderer` tries Vulkan first and falls back to GLES automatically, uses shared `adapter_supports_full_atomic()` / `recommended_limits()` (`DownlevelFlags::COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE` + `max_storage_buffers_per_shader_stage >= 3` + `max_storage_buffers_in_fragment_stage >= 3`, falling back to `downlevel_webgl2_defaults()` on low-end adapters), automatically falls back to `ncs_lite.wgsl` (reporting `" (Lite fallback)"` via `nativeRendererStatus`), reclaims full atomic `depth_buf`/`color_buf` & intermediate glow textures when switching back to Lite/Edge, and drops `wgpu::Surface`, `Device`, `Queue`, and `NcsPipeline` **before** calling `ANativeWindow_release`. When `is_playing == false` or no fresh audio arrives within 0.8 s, it feeds `AudioFrame::default()` (zeros) so Android never beats while paused.

### 2b. Desktop C ABI Exports (`visualizer-core/src/ffi.rs` ↔ `DesktopNativeVisualizer.kt`)
8 non-Android symbols exported from `libauralis_visualizer_core.so` (`.dll` / `.dylib`):
1. `auralis_offscreen_create(width, height) -> *mut OffscreenRenderer`
2. `auralis_offscreen_resize(handle, width, height)`
3. `auralis_offscreen_update_params_json(handle, json_ptr)`
4. `auralis_offscreen_set_playing(handle, is_playing)`
5. `auralis_offscreen_set_demo_audio(handle, enabled)`
6. `auralis_offscreen_render_rgba(handle, out_ptr, out_len) -> i32`
7. `auralis_offscreen_get_energy(handle) -> f32`
8. `auralis_offscreen_destroy(handle)`

### 3. Lyrics Provider Chain (`LrclibLyricsRepository.kt`)
Queries all 3 in parallel and picks the highest-resolution sync available:
1. **BetterLyrics** (`https://lyrics-api.boidu.dev/getLyrics`) → TTML word-by-word (`LyricSyncType.WORD`)
2. **SimpMusic Lyrics API** (`https://api-lyrics.simpmusic.org/v1/search`) → `richSyncLyrics` / `syncedLyrics`
3. **LRCLIB** (`https://lrclib.net/api/get` & `/api/search`) → line-synced LRC (even word interpolation) or plain/instrumental

## Solved Platform Quirks (do not regress)

- **SimpMusic Linux MPRIS (`selemba1000`) always returns `Position = 0`:** `LinuxMprisMediaBridge` detects stuck `Position = 0` while `isPlaying == true` and keeps a local monotonic elapsed anchor instead of resetting to `0` on every poll. Compose shows a warning hint, manual nudge (`-2s/-0.5s/0s/+0.5s/+2s`), and click-any-line-to-sync.
- **GLava resize-to-square bug:** Prevented by computing all coordinates and glow radii relative to `min(viewport.x, viewport.y) * 0.5`.
- **Uncapped 2000+ FPS preview spin:** Fixed with `max_fps` (default `60`) paced via `ControlFlow::WaitUntil` on desktop and `thread::sleep` on Android.
- **Android `compileSdk` requirement:** `androidx.core:core-ktx:1.19.1` requires `compileSdk 37.2` (not `35`). `minSdk` stays `26` and `targetSdk` stays `35`.
- **Android 14/15 (`targetSdk 35`) FGS type requirement:** Every foreground service MUST declare `android:foregroundServiceType` in `AndroidManifest.xml` AND pass the matching `ServiceInfo.FOREGROUND_SERVICE_TYPE_*` flag to `startForeground()` (`FluidEdgeOverlayService` uses `specialUse` with `FOREGROUND_SERVICE_SPECIAL_USE`).
- **WGSL binding visibility in `pipelines/ncs.rs`:** Binding 1 (`spectrum`) is sampled by BOTH `cs_scatter` and `fs_main` (for Fluid Edge), so its `BindGroupLayoutEntry.visibility` must be `ShaderStages::COMPUTE | ShaderStages::FRAGMENT`.
- **Linux audio output switching:** `parec -d @DEFAULT_MONITOR@` automatically tracks PipeWire/PulseAudio default output (including Bluetooth headphones).
- **JVM/XWayland `GDK_BACKEND=x11` & GTK4 Vulkan layer-shell quirks:** Launching the GTK4 layer-shell helper from Compose Desktop can inherit `GDK_BACKEND=x11` (`GDK_IS_WAYLAND_DISPLAY` failure), and GTK4's default Vulkan renderer can stall on a 1×1 dummy dmabuf with `wlr-layer-shell` on Mesa/KWin. Both `DesktopFluidEdgeOverlay.kt` and `auralis-overlay.c` explicitly force `GDK_BACKEND=wayland` and `GSK_RENDERER=cairo` (plus `resizable=TRUE` and monitor-matched default size) for smooth full-output 60 fps transparent rendering.
