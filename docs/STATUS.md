# Auralis — Project Status & Backlog

Update this file at the end of every meaningful milestone so future sessions never re-do finished work or guess what's wired.

## Completed & Verified

- **Git repository initialized** — `main` branch pushed to `origin` (`0f629d7 INIT`, `13480ea Alpha 0.0.1`, `2af1332 Notch fix`, `45a6d11 Optimized + New features`).
- **Core architecture & agent docs** — KMP + Compose Multiplatform + Rust/`wgpu` layout mirroring SimpMusic (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `.cursorrules`, `docs/ARCHITECTURE.md`, `docs/STATUS.md`).
- **Rust `wgpu` engine (`visualizer-core/`):**
  - WGSL `NcsPipeline` (`shaders/ncs.wgsl`): atomic `u32` storage buffer, C² quintic 3D Perlin FBM, spherical hollow-out with `feather`, resolution-relative scaling, sub-pixel scatter, radial glow.
  - Presets (`Fluid Edge` default, `Classic Blue`, `Ultra Sphere`) with `snake_case` JSON save/load & hot-reload (`--preset <path>`).
  - Live `max_fps` frame pacing (default `60`, selectable `30 / 60 / 90 / 120 / 144` or `0` uncapped), live `visualizer_style` switching (`0` = NCS Sphere, `1` = Fluid Edge, `2` = Sphere + Fluid Edge; skips particle scatter in Fluid Edge-only mode), and live `color_theme` (`0` = Custom, `1` = Google Theme dynamic rainbow via `flags[2]`).
  - Desktop C ABI includes `auralis_offscreen_get_energy` for syncing the transparent Fluid Edge overlay.
  - Linux audio loopback (`parec -d @DEFAULT_MONITOR@`) + `rustfft` 2048-pt Hann FFT (64 log-spaced bins + bass/mid/treble/energy), graceful fallback to demo pulse.
  - Android `ANativeWindow` surface renderer (`android_surface.rs`) + 9 exported JNI entry points (`ffi.rs`); release `.so` rebuilt for both Desktop and `arm64-v8a` Android.
  - Unit tests passing (`4/4`); WGSL Google Theme (`flags[2] == 1u`) also verified via offscreen `wgpu` rendering of `libauralis_visualizer_core.so`.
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
  - **Visualizer customization**: style selector, color swatches + RGB sliders, built-in presets, particle density, opacity, glow intensity, glow size, sphere radius, sphere feather, audio reaction, flow speed, displacement, octave detail, grid/ColorTrack/glow blend/radial displacement toggles, **custom named presets** (save/load/delete), and **in-app preset JSON import/export**.
  - **Album-Art Ambient Tinting**: smooth cross-faded tinting on lyrics, background wash, and HUD, plus optional **Sync Visualizer** toggle (drives visualizer & Fluid Edge overlay colors from album art without overwriting saved manual RGB). Controls live in Settings → Display (with extracted swatch preview) and quick toggles in Settings → Lyrics.
  - **Background Modes** (Settings → Display): **Shader** (live GPU visualizer), **Image / GIF** (file picker + editable path + Clear button; zero-dep animated GIF support on both platforms), and **Solid Color** (blank/plain RGB background with swatches & R/G/B sliders).
  - **Google Theme**: selectable color theme applying animated Google Blue/Red/Yellow/Green rainbow colors across the fluid overlay, background wash, active lyrics pill/words, HUD, Settings border, and WGSL visualizer shader.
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
7. **NCS shader & preset polish pass** — *(partial: added opacity, glow size, flow speed, displacement, octave detail, glow blend/radial toggles, custom named presets, and in-app JSON import/export; remaining: side-by-side WGSL shader tuning against `OUTPUTS/NCS_GLAVA.png`, `WayVes`, and `OUTPUTS/Screencast_20261220_161205.webm`, plus true transparent compositing).*
8. ~~**More Lyrics customization**~~ — done (font size slider, scrim opacity slider, selectable styles **Liquid Crystal**, **Minimal Glow**, **Classic**, **Album-Art Ambient Tinting** with optional visualizer sync, **Background Modes** (`Shader`, `Image / GIF`, `Solid Color`), and **Google Theme** rainbow dynamic colors; *runtime visual QA pending for the new ambient tinting, GIF background, and Google Theme*).
9. ~~**Compact playback controls HUD**~~ — done (auto-hiding bottom pill with Prev / Play-Pause / Next + progress slider wired to `LinuxMprisMediaBridge` and `AndroidMediaSessionBridge`).
10. **Windows backends** — WASAPI loopback in `visualizer-core/src/audio_capture.rs` and SMTC `MediaSessionBridge` in `desktopApp/`.
11. **AOD / Lock-screen & X11/Windows click-through overlay** — port proven Android AOD/DreamService from `LyricsPulse`, add X11 click-through on Linux (Wayland `gtk4-layer-shell` overlay is already implemented via `desktopApp/native/auralis-overlay.c`), and `WS_EX_TRANSPARENT` layered window on Windows.
12. **Edge-case hardening** — *(Android foreground/background switching, track switching, lyrics styles, `Lyrics Only` GPU pause, and edge-to-edge per-edge overlay confirmed working; Desktop Wayland fullscreen overlay + `F11`/`Esc` confirmed working)*; remaining: live visual verification of Album-Art Ambient Tinting (incl. visualizer sync), Image/GIF & Solid Color backgrounds, and Google Theme on both platforms, plus rotation testing while `AudioPlaybackCaptureService` runs and rapid switching across Spotify / YouTube Music / SimpMusic.

### Long-Term / v1.0+
13. **Music-reactive Navier-Stokes `FluidPipeline`** (`visualizer-core/src/pipelines/fluid.rs`).
14. **Packaging & CI** — signed Android release APK/AAB (+ optional `armeabi-v7a` / `x86_64`), Linux AppImage/DEB, Windows MSI/EXE, and GitHub Actions checks.

## Known Minor Warnings / Notes

- `core/build.gradle.kts`: AGP note that `commonTest` runs on JVM (not Android host tests yet).
- `desktopApp/build.gradle.kts`: `compose.desktop.currentOs` is deprecated in CMP `1.13.0` (replace with explicit Compose artifacts once verified on a live desktop run).
- Note: `SliderState` in CMP `1.13.0` uses parameter name `trackRange` (not `valueRange`).
