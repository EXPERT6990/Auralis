# Auralis — Project Status & Backlog

Update this file at the end of every meaningful milestone so future sessions never re-do finished work or guess what's wired.

## Completed & Verified

- **Exact GLava + WayVes NCS visualizer & licensing (`visualizer-core/`, `core/`, `composeApp/`):**
  - Added `LICENSE` (GNU GPL v3.0) and `THIRD_PARTY_NOTICES.md` with full attribution for WayVes (`GPL-3.0-only`), `NCS_Spectrum_GLava` (`GPL-3.0`), and Stefan Gustavson's `webgl-noise` (`MIT`), and updated `visualizer-core/Cargo.toml` license to `GPL-3.0-only`.
  - **Exact 3-pass atomic `shaders/ncs.wgsl` + `pipelines/ncs.rs`**:
    - Exact 4D periodic Perlin noise (`pnoise(vec4, vec4)` from `webgl-noise` MIT, `mod289` fix, safe `rep == 0` guard) with swizzled 4D coords/flows (`xyzw`, `yzxw`, `zxyw`), flat 2D sheet (`grid_type = 0`), WayVes parametric sphere (`grid_type = 1`), and polar rings (`grid_type = 2`).
    - Multi-layer Z grid (`grid_z_layers` 1..8, `grid_z_size`), `form_scale` (default `[2, 2, 2]` matching GLava/WayVes `/ 2`), static Euler 3D rotation (`rotation_angles` + `rotation_center`), `sphere_strength` / `sphere_center` / `sphere_scale`, optional `outer_clamp_enabled`, `opacity_multiplier`, `color_blend_subtract` (GLava `-cAS` vs WayVes), `noise_type` (normal vs abs ridged), `constant_noise_multiplier`, `affect_opacity`, `affect_size`, periodic `noise_loop` / `noise_loop_frames`, and `fractal_dimensions`.
    - Lazily allocated real atomic RGBA `color_buf` for `color_tracking` (only 16-byte dummy buffer when off).
    - Separate `fs_resolve` → `resolve_tex` pass + multi-pass `fs_glow` (`glow_passes` 1..3 ping-pong `resolve_tex <-> ping_tex`) supporting `glow_size_ratio` / `glow_size_y_ratio`, `glow_offset_angle`, `glow_max_angle`, `glow_color_influence`, `glow_on_top`, `glow_blend_mode`, `glow_mix_alpha`, and selectable GLava (`0.92 + 0.92 / sqrt(len)`) / WayVes (`glowLightVal`) tone curves.
  - **WayVes host Audio DSP (`audio.rs`)**: configurable `gravity_step`, `average_frames` (1..16 ring buffer), `smooth_factor`, `adjacent_sample_nums`, `sample_mode` (Average/Peak/Hybrid), `round_formula` (Circular/Sinusoidal/Linear), `sample_hybrid_weight`, `fft_scale`, `fft_cutoff`, plus shader `audio_exponent` & 9-point `audio_sample_points` / `audio_sample_diffs` wired live into `OffscreenRenderer`, `AndroidSurfaceRenderer`, and `auralis-preview`.
  - **10 built-in presets** mirrored 1:1 in Rust & Kotlin: `Fluid Edge` (default), `Classic Blue (GLava)`, `WayVes Default`, `WayVes Pink Mic`, `WayVes Shell`, `GLava Purple`, `GLava Crimson`, `Android Neon`, `Ultra Sphere`, and `NCS Lite` (`low_end_ncs`).
  - **Full Settings UI (`AuralisApp.kt`)**: 5 categorized Visualizer sub-tabs (`Style`, `Color & Glow`, `Form & Sphere`, `Fractal & Flow`, `Audio DSP`) exposing every uniform & Audio DSP knob, authentic full preset application, and a **two-tap Reset Settings button** (`Reset` → `Confirm Reset`) in the Settings header.
  - **GPU & unit verification**: `cargo test` (9/9 passed), `:core:jvmTest` (passed), `:desktopApp:compileKotlinJvm` & `:desktopApp:jvmTest` (passed), `:androidApp:assembleDebug` (passed), both Desktop & Android `arm64-v8a` `.so` rebuilt, plus real AMD RADV Vulkan offscreen renders across all 10 presets and targeted regression checks (dynamic `Box<dyn VisualizerPipeline>::prepare_for_params` Lite↔Full+`color_tracking` switching, `noise_loop` evolution & periodicity with `f_scale * flow * loop_frames / dims < 1`, unified `glow_blend_mode` `0`=Additive/`1`=Overlay + `glow_on_top` + zero offset/strength honoring across GLava/WayVes/Lite, `affect_size` hiding particles, green palette `color_tracking` fidelity, and `audio_sample_points[0]`/`diffs[0]` driving live bass sphere pulse).
  - **Review fixes applied**: moved `prepare_for_params` into `impl VisualizerPipeline for NcsPipeline`, fixed `noise_loop` zero-freeze (`sign(0)`), unified `glow_blend_mode` (`0`=Additive, `1`=Overlay) across `ncs.wgsl`, `ncs_lite.wgsl`, Rust/Kotlin presets & UI, honored `glow_on_top` & `0.0` light/offset in GLava mode, fixed WayVes `glow_mix_alpha * 0.5` alpha blend, wired `audio_sample_points[0]`/`diffs[0]` via `compute_wayves_audio_ex` and added independent per-point `Δ0..Δ8` sliders in `AuralisApp.kt`, removed hardcoded purple bias from non-Google `color_tracking`, scaled WayVes `sphereCoords` using `z_size`, allowed `affect_size` to hide particles, added `Cancel` button & JSON state clearing to Reset Settings, and updated `preview.rs` `KeyG` to cycle all 3 grid types.
- **Git repository initialized** — `main` branch pushed to `origin` (`0f629d7 INIT`, `13480ea Alpha 0.0.1`, `2af1332 Notch fix`, `45a6d11 Optimized + New features`).
- **Core architecture & agent docs** — KMP + Compose Multiplatform + Rust/`wgpu` layout mirroring SimpMusic (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `.cursorrules`, `docs/ARCHITECTURE.md`, `docs/STATUS.md`).
- **Rust `wgpu` engine (`visualizer-core/`):**
  - **Hybrid `NcsPipeline` (`pipelines/ncs.rs`)**:
    - Full atomic **`shaders/ncs.wgsl`**: exact 3-pass atomic compute → resolve → multi-pass glow pipeline with 4D periodic Perlin `pnoise(vec4, vec4)`, real lazy RGBA `color_tracking`, full GLava & WayVes uniform parity, and rounded Fluid Edge compositing.
    - Ultra-low-cost **`shaders/ncs_lite.wgsl`**: single-pass fragment-only NCS-style sphere with **zero compute shaders, zero atomics, zero `depth_buf` allocation, and one 624-byte uniform buffer** (incl. 64 FFT bins). Features a razor-sharp luminous rim, crystal-dark hollow interior, C²-smooth sweeping dotted crescent curtains, `fwidth`-anti-aliased `dot_mesh` (moiré-free from 320×320 to high-DPI), smooth 3-tap wrapped angular spectrum lookup, synced `NcsParams` controls, and Google Theme rainbow support.
    - Lazy GPU resource allocation for Full Atomic mode (plus automatic VRAM reclamation freeing `depth_buf` & pipelines when switching back to Lite/Edge), strict capability checking (`adapter_supports_full_atomic` verifying `DownlevelFlags::COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE` + `max_storage_buffers_in_fragment_stage >= 2`), and shared `recommended_limits(adapter)` fallback (`downlevel_webgl2_defaults`) across Android, Offscreen, and Desktop Preview hosts.
    - Aspect-uniform rounded-rectangle SDF (`rounded_edge_dist` scaled by `half_min`) for Fluid Edge in both shaders — identical border thickness on all 4 edges with circular corners across 16:9 desktop, 1:1 square, and tall portrait phones, plus soft highlight rolloff eliminating clipped flat rims.
  - Presets (`Fluid Edge` default, `Classic Blue` tuned to `OUTPUTS/NCS_GLAVA.png`, `Ultra Sphere`, and new `NCS Lite` / `low_end_ncs`) with `snake_case` JSON save/load & hot-reload (`--preset <path>`).
  - Live `max_fps` frame pacing (default `60`, selectable `30 / 60 / 90 / 120 / 144` or `0` uncapped), live `visualizer_style` switching (`0` = NCS Sphere, `1` = Fluid Edge, `2` = Sphere + Fluid Edge, `3` = NCS Lite, `4` = NCS Lite + Fluid Edge), and live `color_theme` (`0` = Custom, `1` = Google Theme dynamic rainbow via `flags[2]`).
  - Desktop C ABI includes `auralis_offscreen_get_energy` for syncing the transparent Fluid Edge overlay.
  - Linux audio loopback (`parec -d @DEFAULT_MONITOR@`) + `rustfft` 2048-pt Hann FFT (64 log-spaced bins + bass/mid/treble/energy), graceful fallback to demo pulse.
  - Android `ANativeWindow` surface renderer (`android_surface.rs`) + 9 exported JNI entry points (`ffi.rs`); release `.so` rebuilt for both Desktop and `arm64-v8a` Android.
  - Unit tests passing (`6/6`), plus offscreen visual verification of Full Atomic (beat/idle), Fluid Edge, NCS Lite (beat/idle), and NCS Lite + Google Theme + Edge against `OUTPUTS/NCS_GLAVA.png` and `OUTPUTS/Screencast_20261220_161205.webm`.
- **Kotlin Multiplatform domain (`core/`):**
  - Zero-dependency `AlbumArtColorExtractor` (`core/.../color/AlbumArtColorExtractor.kt`) extracting vibrant primary/secondary sRGB + linear-space palettes AND 4 spatial edge colors (`topSrgb`, `bottomSrgb`, `leftSrgb`, `rightSrgb`) from raw ARGB pixel arrays (with grayscale fallback and GIF magic-header helper).
  - `NcsParams` / `PresetId` mirrored with exact `snake_case` `@SerialName` keys (including `color_theme`, `edge_dynamic`) + `sanitized()` bounds/array-length validation for imported JSON (verified by `VisualizerParamsTest`).
  - `AppSettings` extended (backward-compatible defaults) with `lyric_font_scale`, `scrim_opacity`, `lyrics_style`, `custom_presets`, per-edge overlay toggles (`OverlayEdges`), `ambient_tint_enabled`, `ambient_sync_visualizer`, `background_mode` (`BackgroundMode`: `SHADER`, `IMAGE`, `SOLID_COLOR`, `DYNAMIC_SHADER`), `dynamic_shader_style` (`DynamicShaderStyle`: `COLORED_BLEND`, `SYNC_SONG_ART`), `background_image_path`, `background_color` (sRGB RGB), and `color_theme` (`ColorThemeMode`: `CUSTOM`, `GOOGLE`).
  - Word-by-word models (`LyricSyncType`, `LyricWord`, `LyricLine`, `TrackInfo` with `interpolatedPositionMs`).
  - `TtmlParser` (Apple/BetterLyrics TTML word-by-word), `LrcParser` (Standard + Enhanced LRC + interpolated words).
  - `LyricsCacheStore` / `LyricsCacheKeys` (OS-agnostic cache contract + FNV-1a deterministic filenames) and `LrclibLyricsRepository` (BetterLyrics → SimpMusic → LRCLIB parallel fetch + in-memory & optional on-disk cache with `clearCache()` and transient `fromCache` indicator; `cachedCount()` reports disk count when backed by a disk cache).
  - `MediaSessionBridge` extended with default no-op `playPause()`, `skipNext()`, `skipPrevious()`, and default empty `ambientColors: StateFlow<AmbientColors?>`.
  - OS-agnostic `httpGetText()` & `monotonicTimeMs()` actuals (JVM + Android).
  - Unit tests passing (`:core:jvmTest`: 18/18 across `AlbumArtColorExtractorTest`, `LrcParserTest`, `LyricsCacheTest`, `LyricsCacheRepositoryTest`, `AppSettingsTest`, `VisualizerParamsTest`; `:desktopApp:jvmTest`: 3/3 across `DesktopLyricsCacheStoreTest` and `DesktopBackgroundMediaTest`).
- **Shared Compose UI (`composeApp/`):**
  - Fullscreen unified single-screen stage: live visualizer fills background with synced word-by-word lyrics floating on top (`DisplayMode`: `Lyrics + Visualizer`, `Lyrics Only`, `Visualizer Only`).
  - Auto-hiding HUD (top-right Settings icon + bottom-center compact playback controls pill with Prev / Play-Pause / Next, track progress slider, elapsed/total time): reveals on tap anywhere non-interactive or top-right `96.dp` hotspot, auto-fades after 3.5 s.
  - Categorized tabbed Settings overlay (`Display`, `Visualizer`, `Lyrics`, `Audio`, `About`) using warning-free `SliderState` sliders (`AuralisSlider`), plus a full-width inline **Reset Settings** confirmation bar (`resetGeneration` forces immediate visual reset of every slider/control and stops any active overlay).
  - **Visualizer customization (style-aware sub-tabs in Settings → Visualizer)**:
    - Disables & dims sphere-only sub-tabs (`Form & Sphere`, `Fractal & Flow`) and sphere-only blend toggles when `Fluid Edge`-only mode (`style == 1`) is active, and bounces back to `Style` if selected.
    - **Dynamic (Rotating n-Band)** Fluid Edge toggle (`edge_dynamic`): smoothly rotates 12 frequency bands asymmetrically around the perimeter so each edge segment reacts independently (or calm uniform pulse when OFF).
    - **Style**: engine/style selector (`NCS Sphere`, `Sphere + Edge`, `NCS Lite`, `Lite + Edge`, `Fluid Edge`), 10 built-in presets, custom named presets (save/load/delete), and in-app preset JSON import/export.
    - **Color & Glow / Form & Sphere / Fractal & Flow / Audio DSP**: full GLava + WayVes uniform customizability.
  - **Background Modes** (`Display` tab): **Shader**, **Image / GIF**, **Solid Color** (RGB), and **Dynamic Shader** (lightweight multi-orb gradient with **`Colored Blend`** and **`Sync with Song Art`** matching top/bottom/left/right regions of the album cover).
  - **About & Help** tab: app version (`0.2.0-beta`), platform, live GPU API & renderer status, style/background/FPS summary, shortcuts (`F11`, `Esc`, tap-to-seek, internal-only Android audio note), and GPL-3.0 / MIT credits.
  - **Confirmed working on both Desktop & Android:** **Album-Art Ambient Tinting** (incl. visualizer sync), **Image/GIF & Solid Color backgrounds**, and **Google Theme** dynamic rainbow.
  - **Lyrics customization**: selectable active-line styles (**Liquid Crystal**, **Minimal Glow**, **Classic**), **font size slider** (`75%–145%`), **background scrim opacity slider** (`0%–75%`), **inactive line blur slider** (`0..14 dp`), manual sync offset, cache count + **Clear Cache** button, and `• cached` status badge.
  - Click any lyric line OR individual word (inside `FlowRow` active line) to seek real playback via `MediaSessionBridge.seekTo()`.
  - **Auto-scrolling vertically centered active line** (`contentPadding` + `animateScrollToItem(activeLineIdx, 0)`), dimmed surrounding lines, centered Instrumental card.
- **Desktop (`desktopApp/`):**
  - **Confirmed working on Desktop:** True click-through Wayland overlay (`DesktopFluidEdgeOverlay` + `desktopApp/native/auralis-overlay.c`) built via `scripts/build-desktop-overlay.sh`, using `GDK_BACKEND=wayland`, `GSK_RENDERER=cairo`, empty input region, `GTK_LAYER_SHELL_KEYBOARD_MODE_NONE`, calm subtle idle glow when paused, live per-edge toggles (`Top` / `Bottom` / `Left` / `Right`), Google Theme animated multi-stop rainbow edges (optional 11th stdin IPC field), **`F11` fullscreen toggle** (plus `Esc` to exit fullscreen or stop the overlay), and automatic EOF shutdown when Auralis exits. On non-Wayland / unbuilt environments the toggle is cleanly disabled with an explanatory status message rather than opening a black window.
  - **AOD / Lock-Screen Triggers (`DesktopAodMonitor.kt`)**: monitors Linux D-Bus `org.freedesktop.ScreenSaver.GetActive` + global cursor motion (`MouseInfo`), automatically entering fullscreen `alwaysOnTop` AOD on screen lock or idle timeout (`15s/30s/60s/120s/300s`), exiting on any key or mouse move (configurable `Exit AOD` [default] vs `Ignore`), and automatically re-appearing when idle again.
  - **Single-screen parity with Android**: `DesktopNativeVisualizer` embeds the live Rust `wgpu` NCS sphere directly behind the lyrics via JNA (`offscreen.rs` → `ImageBitmap`) with **live aspect-matched resizing (`onSizeChanged` + `FillBounds`)** so all 4 Fluid Edge bars stay visible at every window size without cropping.
  - **Zero-dep Image / GIF background**: `DesktopBackgroundMedia.kt` uses Skia `Codec` (with `requiredFrame` disposal handling and `ImageIO` fallback) plus native AWT file dialog.
  - **GPU pause**: skips `renderFrame()` when `(displayMode == LYRICS_ONLY || backgroundMode != SHADER) && !overlayEnabled`.
  - **On-disk lyrics cache**: `DesktopLyricsCacheStore` persists atomic JSON entries in `$XDG_CACHE_HOME/auralis/lyrics` (or `~/.cache/auralis/lyrics`) with `.tmp` cleanup and 200-entry oldest-mtime eviction.
  - Matching LyricsPulse window icon (`AuralisIcon.kt`).
  - `LinuxMprisMediaBridge` (`gdbus` MPRIS2, thread-safe `stateLock`, stuck-`Position` fix verified against SimpMusic + optimistic `SetPosition` seek + `PlayPause`/`Next`/`Previous` controls + `mpris:artUrl` async album-art color extraction via `AlbumArtColorExtractor`).
  - `DesktopPresetStore` persists full `AppSettings` to `~/.config/auralis/settings.json` and `preset.json` (shared with standalone `auralis-preview`).
- **Android (`androidApp/`):**
  - **Confirmed working on real device:**
    - Edge-to-edge overlay with per-edge toggles (`Top` / `Bottom` / `Left` / `Right`), immersive cutout/notch fullscreen (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` + `fitInsetsTypes = 0`).
    - Foreground/background switching, track switching, lyrics styles, and `Lyrics Only` GPU pause.
    - Internal playback audio capture via `AudioPlaybackCaptureService` (`MediaProjection` + `AudioPlaybackCaptureConfiguration`, **never the microphone**), streaming raw mono PCM directly into Rust `rustfft` via `nativePushPcm`.
  - **GPU pause**: skips/stops `NativeVisualizerBridge` surface when `displayMode == LYRICS_ONLY || backgroundMode != SHADER`, updating synchronously on mode changes with stale-view guard (`activeSurfaceView`).
  - **Zero-dep Image / GIF background**: `BackgroundMediaView.kt` copies picked `OpenDocument` media into `filesDir/background_media.<ext>` and renders static images + animated GIFs via `ImageDecoder`/`AnimatedImageDrawable` (API 28+) with `Movie`/`BitmapFactory` fallback (API 26–27).
  - **Google Theme overlay**: `FluidEdgeOverlayService` renders animated multi-stop Google rainbow edges via `LinearGradient` + `DST_IN` fade mask when `googleTheme == true`.
  - **On-disk lyrics cache**: `AndroidLyricsCacheStore` persists atomic JSON entries in `cacheDir/lyrics_cache` with `.tmp` cleanup and 200-entry oldest-mtime eviction.
  - Full `AppSettings` persistence via `AndroidSettingsStore` (`filesDir/auralis_settings.json`).
  - Adaptive launcher icon copied from LyricsPulse (`ic_launcher*`).
  - `FluidEdgeOverlayService` uses `specialUse` FGS type (required on `targetSdk 35`) and supports live persisted per-edge toggles (`Top` / `Bottom` / `Left` / `Right`).
  - `AndroidSurfaceRenderer` tries Vulkan first with automatic GLES fallback and surfaces real backend/error status (`nativeRendererStatus`) inside Settings → Display.
  - **Android AOD / Lock-Screen Triggers (`aod/AodMonitorService.kt`, `aod/CustomAodActivity.kt`)**: `specialUse` foreground service listens for `Intent.ACTION_SCREEN_OFF` and launches fullscreen cutout-enabled `CustomAodActivity` (`showWhenLocked` + `turnScreenOn` + `FLAG_KEEP_SCREEN_ON`) rendering the exact configured `AuralisApp` state.
  - `AndroidMediaSessionBridge` with `transportControls.seekTo()`, `play()`/`pause()`, `skipToNext()`, `skipToPrevious()`, and async album-art extraction (in-memory `Bitmap` or `content://`/`file://`/`http(s)://` URI) via `AlbumArtColorExtractor`.
  - Bundled `arm64-v8a` `libauralis_visualizer_core.so` (9 JNI symbols) + fullscreen `SurfaceView` wired via `visualizerSlot`.
  - `:androidApp:assembleDebug` builds cleanly (`androidApp/build/outputs/apk/debug/androidApp-debug.apk`).

## Completed Alpha Wrap-Up Wins
1. **Git repository active** — initialized on `main` and synced to `origin` (`Alpha 0.0.1`, `Notch fix`).
2. **Persist all UI settings on both platforms** — done (`AppSettings` persisted via `AndroidSettingsStore` and `DesktopPresetStore`).
3. **Wire live resize on Desktop's embedded visualizer** — done (`onSizeChanged` + thread-safe `requestResize` + `FillBounds`).
4. **Pause GPU rendering in `Lyrics Only` mode** — done on both Desktop (`Main.kt` skips `renderFrame()`) and Android (`MainActivity.kt` skips/stops `SurfaceView` native renderer with stale-view guard).
5. **Clear minor deprecation warnings** — `Slider` migrated to `SliderState` (`AuralisSlider`) with zero Kotlin warnings across `:core`, `:composeApp`, `:desktopApp`, and `:androidApp`.

## Not Yet Implemented (Beta Plan List)
6. ~~**On-disk lyrics cache**~~ — done (`LyricsCacheStore` + `DesktopLyricsCacheStore` + `AndroidLyricsCacheStore` + `Clear Cache` button & `• cached` badge).
7. **NCS shader & preset polish pass** — *(done offline: Full Atomic `ncs.wgsl` tuned against `OUTPUTS/NCS-Reference/`, `OUTPUTS/NCS_GLAVA.png`, and `Screencast_20261220_161205.webm`; new single-pass `ncs_lite.wgsl` + `NCS Lite` preset + smooth rounded Fluid Edge corners + categorized Visualizer settings sub-tabs; remaining: live visual QA on Android & Desktop, optional true transparent compositing).*
8. ~~**More Lyrics customization**~~ — done and **confirmed working on both platforms** (font size slider, scrim opacity slider, selectable styles **Liquid Crystal**, **Minimal Glow**, **Classic**, **Album-Art Ambient Tinting** with optional visualizer sync, **Background Modes** (`Shader`, `Image / GIF`, `Solid Color`), and **Google Theme** rainbow dynamic colors).
9. ~~**Compact playback controls HUD**~~ — done (auto-hiding bottom pill with Prev / Play-Pause / Next + progress slider wired to `LinuxMprisMediaBridge` and `AndroidMediaSessionBridge`).
10. **Windows backends** — WASAPI loopback in `visualizer-core/src/audio_capture.rs` and SMTC `MediaSessionBridge` in `desktopApp/`.
11. **AOD / Lock-screen & X11/Windows click-through overlay** — port proven Android AOD/DreamService from `LyricsPulse`, add X11 click-through on Linux (Wayland `gtk4-layer-shell` overlay is already implemented via `desktopApp/native/auralis-overlay.c`), and `WS_EX_TRANSPARENT` layered window on Windows.
12. **Edge-case hardening** — *(Android foreground/background switching, track switching, lyrics styles, `Lyrics Only` GPU pause, edge-to-edge per-edge overlay, Album-Art Ambient Tinting incl. visualizer sync, Image/GIF & Solid Color backgrounds, and Google Theme confirmed working on both platforms; Desktop Wayland fullscreen overlay + `F11`/`Esc` confirmed working)*; remaining: live device QA of polished `NCS Sphere` & low-end `NCS Lite` modes (plus automatic Lite fallback check on older GLES devices), rotation testing while `AudioPlaybackCaptureService` runs, and rapid switching across Spotify / YouTube Music / SimpMusic.

### Long-Term / v1.0+
13. **Music-reactive Navier-Stokes `FluidPipeline`** (`visualizer-core/src/pipelines/fluid.rs`).
14. **Packaging & CI** — signed Android release APK/AAB (+ optional `armeabi-v7a` / `x86_64`), Linux AppImage/DEB, Windows MSI/EXE, and GitHub Actions checks.

## Known Minor Warnings / Notes

- `core/build.gradle.kts`: AGP note that `commonTest` runs on JVM (not Android host tests yet).
- `desktopApp/build.gradle.kts`: `compose.desktop.currentOs` is deprecated in CMP `1.13.0` (replace with explicit Compose artifacts once verified on a live desktop run).
- Note: `SliderState` in CMP `1.13.0` uses parameter name `trackRange` (not `valueRange`).
