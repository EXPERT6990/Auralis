# Auralis — Project Status & Backlog

Update this file at the end of every meaningful milestone so future sessions never re-do finished work or guess what's wired.

## Completed & Verified

- **Git repository initialized** — `main` branch pushed to `origin` (`0f629d7 INIT`, `13480ea Alpha 0.0.1`, `2af1332 Notch fix`, `45a6d11 Optimized + New features`).
- **Core architecture & agent docs** — KMP + Compose Multiplatform + Rust/`wgpu` layout mirroring SimpMusic (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `.cursorrules`, `docs/ARCHITECTURE.md`, `docs/STATUS.md`).
- **Rust `wgpu` engine (`visualizer-core/`):**
  - **Hybrid `NcsPipeline` (`pipelines/ncs.rs`)**:
    - Full atomic **`shaders/ncs.wgsl`**: C² quintic 3D Perlin FBM with per-axis rotated flow & swizzled axes (mirroring `OUTPUTS/NCS-Reference/NCS_GLava/ncs/1.frag`), audio-modulated 3D dome depth (avoiding idle double-ring artifact while billowing on beats), golden-ratio per-ring stagger in Polar mode (eliminating rim comb-tooth moiré), tight outer bubble clamp, GLava 8-band sorted fractal audio computed once per frame on CPU (`compute_glava_fractal_audio` → `displace[3]`), GLava-calibrated overlap depth resolve (`2.frag`), wired `glow_mix_alpha`, tight exponential multi-direction glow, and soft highlight rolloff.
    - Ultra-low-cost **`shaders/ncs_lite.wgsl`**: single-pass fragment-only NCS-style sphere with **zero compute shaders, zero atomics, zero `depth_buf` allocation, and one 512-byte uniform buffer** (incl. 64 FFT bins). Features a razor-sharp luminous rim, crystal-dark hollow interior, C²-smooth sweeping dotted crescent curtains, `fwidth`-anti-aliased `dot_mesh` (moiré-free from 320×320 to high-DPI), smooth 3-tap wrapped angular spectrum lookup, all `NcsParams` controls wired (`displace.x/y/z`, `flow.x/y/z/w`, `octave_multiplier`, `octave_scale`, `f_scale`, `gamma`, `min_val`, `max_val`, `offset`, `noise_multiplier`, `anti_alias`, `glow_mix_alpha`), and Google Theme rainbow support. Measured **~3–4× faster** (`0.28 ms` vs `0.87 ms` at 512×512) than Full Atomic mode on desktop, with even greater savings on mobile/integrated GPUs.
    - Lazy GPU resource allocation for Full Atomic mode (plus automatic VRAM reclamation freeing `depth_buf` & pipelines when switching back to Lite/Edge), strict capability checking (`adapter_supports_full_atomic` verifying `DownlevelFlags::COMPUTE_SHADERS | FRAGMENT_WRITABLE_STORAGE` + `max_storage_buffers_in_fragment_stage >= 2`), and shared `recommended_limits(adapter)` fallback (`downlevel_webgl2_defaults`) across Android, Offscreen, and Desktop Preview hosts.
    - Aspect-uniform rounded-rectangle SDF (`rounded_edge_dist` scaled by `half_min`) for Fluid Edge in both shaders — identical border thickness on all 4 edges with circular corners across 16:9 desktop, 1:1 square, and tall portrait phones, plus soft highlight rolloff eliminating clipped flat rims.
  - Presets (`Fluid Edge` default, `Classic Blue` tuned to `OUTPUTS/NCS_GLAVA.png`, `Ultra Sphere`, and new `NCS Lite` / `low_end_ncs`) with `snake_case` JSON save/load & hot-reload (`--preset <path>`).
  - Live `max_fps` frame pacing (default `60`, selectable `30 / 60 / 90 / 120 / 144` or `0` uncapped), live `visualizer_style` switching (`0` = NCS Sphere, `1` = Fluid Edge, `2` = Sphere + Fluid Edge, `3` = NCS Lite, `4` = NCS Lite + Fluid Edge), and live `color_theme` (`0` = Custom, `1` = Google Theme dynamic rainbow via `flags[2]`).
  - Desktop C ABI includes `auralis_offscreen_get_energy` for syncing the transparent Fluid Edge overlay.
  - Linux audio loopback (`parec -d @DEFAULT_MONITOR@`) + `rustfft` 2048-pt Hann FFT (64 log-spaced bins + bass/mid/treble/energy), graceful fallback to demo pulse.
  - Android `ANativeWindow` surface renderer (`android_surface.rs`) + 9 exported JNI entry points (`ffi.rs`); release `.so` rebuilt for both Desktop and `arm64-v8a` Android.
  - Unit tests passing (`6/6`), plus offscreen visual verification of Full Atomic (beat/idle), Fluid Edge, NCS Lite (beat/idle), and NCS Lite + Google Theme + Edge against `OUTPUTS/NCS_GLAVA.png` and `OUTPUTS/Screencast_20261220_161205.webm`.
- **Kotlin Multiplatform domain (`core/`):**
  - Zero-dependency `AlbumArtColorExtractor` (`core/.../color/AlbumArtColorExtractor.kt`) extracting vibrant primary/secondary sRGB + linear-space palettes from raw ARGB pixel arrays (with grayscale fallback and GIF magic-header helper).
  - `NcsParams` / `PresetId` mirrored with exact `snake_case` `@SerialName` keys (including `color_theme`) + `sanitized()` bounds/array-length validation for imported JSON (verified by `VisualizerParamsTest`).
  - `AppSettings` extended (backward-compatible defaults) with `lyric_font_scale`, `scrim_opacity`, `lyrics_style`, `custom_presets`, per-edge overlay toggles (`OverlayEdges`), `ambient_tint_enabled`, `ambient_sync_visualizer`, `background_mode` (`BackgroundMode`: `SHADER`, `IMAGE`, `SOLID_COLOR`), `background_image_path`, `background_color` (sRGB RGB), and `color_theme` (`ColorThemeMode`: `CUSTOM`, `GOOGLE`).
  - Word-by-word models (`LyricSyncType`, `LyricWord`, `LyricLine`, `TrackInfo` with `interpolatedPositionMs`).
  - `TtmlParser` (Apple/BetterLyrics TTML word-by-word), `LrcParser` (Standard + Enhanced LRC + interpolated words).
  - `LyricsCacheStore` / `LyricsCacheKeys` (OS-agnostic cache contract + FNV-1a deterministic filenames) and `LrclibLyricsRepository` (BetterLyrics → SimpMusic → LRCLIB parallel fetch + in-memory & optional on-disk cache with `clearCache()` and transient `fromCache` indicator; `cachedCount()` reports disk count when backed by a disk cache).
  - `MediaSessionBridge` extended with default no-op `playPause()`, `skipNext()`, `skipPrevious()`, and default empty `ambientColors: StateFlow<AmbientColors?>`.
  - OS-agnostic `httpGetText()` & `monotonicTimeMs()` actuals (JVM + Android).
  - Unit tests passing (`:core:jvmTest`: 18/18 across `AlbumArtColorExtractorTest`, `LrcParserTest`, `LyricsCacheTest`, `LyricsCacheRepositoryTest`, `AppSettingsTest`, `VisualizerParamsTest`; `:desktopApp:jvmTest`: 3/3 across `DesktopLyricsCacheStoreTest` and `DesktopBackgroundMediaTest`).
- **Shared Compose UI (`composeApp/`):**
  - Fullscreen unified single-screen stage: live visualizer fills background with synced word-by-word lyrics floating on top (`DisplayMode`: `Lyrics + Visualizer`, `Lyrics Only`, `Visualizer Only`).
  - Auto-hiding HUD (top-right Settings icon + bottom-center compact playback controls pill with Prev / Play-Pause / Next, track progress slider, elapsed/total time): reveals on tap anywhere non-interactive or top-right `96.dp` hotspot, auto-fades after 3.5 s.
  - Categorized tabbed Settings overlay (`Display`, `Visualizer`, `Lyrics`, `Audio`) using warning-free `SliderState` sliders (`AuralisSlider`).
  - **Visualizer customization (categorized sub-tabs in Settings → Visualizer)**:
    - **Style**: engine/style selector (`NCS Sphere`, `Sphere + Edge`, `NCS Lite`, `Lite + Edge`, `Fluid Edge`) with active engine summary, built-in presets (`Fluid Edge`, `Classic Blue`, `Ultra Sphere`, `NCS Lite`), custom named presets (save/load/delete), and in-app preset JSON import/export.
    - **Color & Glow**: core color swatches & RGB sliders, separate glow color RGB sliders + `Match Core`, opacity, overlap strength, glow intensity/size/light strength/brightness offset, glow blend & color tracking toggles, plus Full-mode glow directions & quality.
    - **Sphere & Grid**: grid layout (`Flat Sheet` / `Polar Rings`), radial displacement toggle, particle density (Full mode), particle size/feather, sphere radius/feather, anti-alias, rotation speed.
    - **Motion & Audio**: bass radius pulse, fractal audio mixing & reaction multiplier, complexity/octaves, fractal scale, octave detail/scale, gamma, noise multiplier, displacement X/Y/Z, and flow X/Y/Z/evolution.
  - **Confirmed working on both Desktop & Android:** **Album-Art Ambient Tinting** (incl. visualizer sync), **Image/GIF & Solid Color backgrounds**, and **Google Theme** dynamic rainbow.
  - **Lyrics customization**: selectable active-line styles (**Liquid Crystal**, **Minimal Glow**, **Classic**), **font size slider** (`75%–145%`), **background scrim opacity slider** (`0%–75%`), **inactive line blur slider** (`0..14 dp`), manual sync offset, cache count + **Clear Cache** button, and `• cached` status badge.
  - Click any lyric line OR individual word (inside `FlowRow` active line) to seek real playback via `MediaSessionBridge.seekTo()`.
  - **Auto-scrolling vertically centered active line** (`contentPadding` + `animateScrollToItem(activeLineIdx, 0)`), dimmed surrounding lines, centered Instrumental card.
- **Desktop (`desktopApp/`):**
  - **Confirmed working on Desktop:** True click-through Wayland overlay (`DesktopFluidEdgeOverlay` + `desktopApp/native/auralis-overlay.c`) built via `scripts/build-desktop-overlay.sh`, using `GDK_BACKEND=wayland`, `GSK_RENDERER=cairo`, empty input region, `GTK_LAYER_SHELL_KEYBOARD_MODE_NONE`, calm subtle idle glow when paused, live per-edge toggles (`Top` / `Bottom` / `Left` / `Right`), Google Theme animated multi-stop rainbow edges (optional 11th stdin IPC field), **`F11` fullscreen toggle** (plus `Esc` to exit fullscreen or stop the overlay), and automatic EOF shutdown when Auralis exits. On non-Wayland / unbuilt environments the toggle is cleanly disabled with an explanatory status message rather than opening a black window.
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
