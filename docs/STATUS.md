# Auralis — Project Status & Backlog

Update this file at the end of every meaningful milestone so future sessions never re-do finished work or guess what's wired.

## Completed & Verified

- **Core architecture & agent docs** — KMP + Compose Multiplatform + Rust/`wgpu` layout mirroring SimpMusic (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `.cursorrules`, `docs/ARCHITECTURE.md`, `docs/STATUS.md`).
- **Rust `wgpu` engine (`visualizer-core/`):**
  - WGSL `NcsPipeline` (`shaders/ncs.wgsl`): atomic `u32` storage buffer, C² quintic 3D Perlin FBM, spherical hollow-out with `feather`, resolution-relative scaling, sub-pixel scatter, radial glow.
  - Presets (`Fluid Edge` default, `Classic Blue`, `Ultra Sphere`) with `snake_case` JSON save/load & hot-reload (`--preset <path>`).
  - Live `max_fps` frame pacing (default `60`, selectable `30 / 60 / 90 / 120 / 144` or `0` uncapped) and live `visualizer_style` switching (`0` = NCS Sphere, `1` = Fluid Edge, `2` = Sphere + Fluid Edge; skips particle scatter in Fluid Edge-only mode).
  - Desktop C ABI includes `auralis_offscreen_get_energy` for syncing the transparent Fluid Edge overlay.
  - Linux audio loopback (`parec -d @DEFAULT_MONITOR@`) + `rustfft` 2048-pt Hann FFT (64 log-spaced bins + bass/mid/treble/energy), graceful fallback to demo pulse.
  - Android `ANativeWindow` surface renderer (`android_surface.rs`) + 6 exported JNI entry points (`ffi.rs`).
  - Unit tests passing (`3/3`).
- **Kotlin Multiplatform domain (`core/`):**
  - `NcsParams` / `PresetId` mirrored with exact `snake_case` `@SerialName` keys (verified by `VisualizerParamsTest`).
  - Word-by-word models (`LyricSyncType`, `LyricWord`, `LyricLine`, `TrackInfo` with `interpolatedPositionMs`).
  - `TtmlParser` (Apple/BetterLyrics TTML word-by-word), `LrcParser` (Standard + Enhanced LRC + interpolated words).
  - `LrclibLyricsRepository` (BetterLyrics → SimpMusic → LRCLIB parallel fetch + in-memory cache).
  - OS-agnostic `httpGetText()` & `monotonicTimeMs()` actuals (JVM + Android).
  - Unit tests passing (`:core:jvmTest`).
- **Shared Compose UI (`composeApp/`):**
  - Fullscreen unified single-screen stage: live visualizer fills background with synced word-by-word lyrics floating on top (`DisplayMode`: `Lyrics + Visualizer`, `Lyrics Only`, `Visualizer Only`).
  - Auto-hiding top-right Settings icon: invisible until user taps the top-right corner (`96.dp` hotspot), auto-fades after 3.5 s of inactivity.
  - Categorized tabbed Settings overlay (`Display`, `Visualizer`, `Lyrics`, `Audio`).
  - Click any lyric line OR individual word (inside `FlowRow` active pill) to seek real playback via `MediaSessionBridge.seekTo()`.
  - LyricsPulse/SimpMusic-inspired **Liquid Crystal** active word-by-word pill (layered frosted glass, specular rim border, animated lift/scale on active word), **auto-scrolling vertically centered active line** (`contentPadding` + `animateScrollToItem(activeLineIdx, 0)`), configurable **inactive line blur slider** (`0..14 dp`), dimmed surrounding lines, centered Instrumental card.
- **Desktop (`desktopApp/`):**
  - **Single-screen parity with Android**: `DesktopNativeVisualizer` embeds the live Rust `wgpu` NCS sphere directly behind the lyrics via JNA (`offscreen.rs` → `ImageBitmap`) with **live aspect-matched resizing (`onSizeChanged` + `FillBounds`)** so all 4 Fluid Edge bars stay visible at every window size without cropping.
  - Matching LyricsPulse window icon (`AuralisIcon.kt`).
  - `LinuxMprisMediaBridge` (`gdbus` MPRIS2, including stuck-`Position` fix verified against SimpMusic + `SetPosition` seek support).
  - `DesktopPresetStore` persists full `AppSettings` to `~/.config/auralis/settings.json` and `preset.json` (shared with standalone `auralis-preview`).
- **Android (`androidApp/`):**
  - Immersive edge-to-edge fullscreen **above display cutout / notch** (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` + `fitInsetsTypes = 0` on both `MainActivity` and `FluidEdgeOverlayService`).
  - Full `AppSettings` persistence via `AndroidSettingsStore` (`filesDir/auralis_settings.json`).
  - Adaptive launcher icon copied from LyricsPulse (`ic_launcher*`).
  - `FluidEdgeOverlayService` uses `specialUse` FGS type (required on `targetSdk 35`).
  - **Confirmed working on real device:** Internal playback audio capture via `AudioPlaybackCaptureService` (`MediaProjection` + `AudioPlaybackCaptureConfiguration`, **never the microphone**), streaming raw mono PCM directly into Rust `rustfft` via `nativePushPcm`.
  - `AndroidSurfaceRenderer` tries Vulkan first with automatic GLES fallback and surfaces real backend/error status (`nativeRendererStatus`) inside Settings → Display.
  - `AndroidMediaSessionBridge` with `transportControls.seekTo()` for tap-lyric-to-seek.
  - Bundled `arm64-v8a` `libauralis_visualizer_core.so` (9 JNI symbols) + fullscreen `SurfaceView` wired via `visualizerSlot`.
  - `:androidApp:assembleDebug` builds cleanly (`androidApp/build/outputs/apk/debug/androidApp-debug.apk`).

## Not Yet Implemented (Alpha → Beta Plan List)

### Alpha Wrap-Up Wins
1. ~~**Initialize `git` & tag `v0.1.0-alpha`**~~ — done (`alpha 0.0.1`).
2. ~~**Persist all UI settings on both platforms**~~ — done (`AppSettings` persisted via `AndroidSettingsStore` and `DesktopPresetStore`).
3. ~~**Wire live resize on Desktop's embedded visualizer**~~ — done (`onSizeChanged` + thread-safe `requestResize` + `FillBounds`).
4. **Pause GPU rendering in `Lyrics Only` mode** — skip frames when hidden to save battery/GPU on both Android and Desktop.
5. **Clear minor deprecation warnings** — `SliderState` overload in `AuralisApp.kt` and `compose.desktop.currentOs` in `desktopApp/build.gradle.kts`.

### Beta Features
6. **On-disk lyrics cache** — instant load & offline replay without re-fetching BetterLyrics / SimpMusic / LRCLIB.
7. **NCS shader & preset polish pass** — side-by-side tuning against `OUTPUTS/NCS_GLAVA.png`, `WayVes`, and `OUTPUTS/Screencast_20261220_161205.webm`; true transparent compositing; flow/displacement/octave/blend sliders; named preset save/load/import/export.
8. **More Lyrics customization** — font size slider, scrim opacity slider, selectable styles (*Liquid Crystal*, *Minimal Glow*, *Classic*), and album-art ambient tinting.
9. **Compact playback controls HUD** — play/pause/prev/next inside the auto-hiding overlay HUD.
10. **Windows backends** — WASAPI loopback in `visualizer-core/src/audio_capture.rs` and SMTC `MediaSessionBridge` in `desktopApp/`.
11. **AOD / Lock-screen & Wayland layer-shell click-through** — port proven Android AOD/DreamService from `LyricsPulse`, add native Wayland layer-shell / X11 click-through on Linux, and `WS_EX_TRANSPARENT` layered window on Windows.
12. **Edge-case hardening** — test Android rotation + background/foreground while `AudioPlaybackCaptureService` runs; rapid track switching across Spotify / YouTube Music / SimpMusic.

### Long-Term / v1.0+
13. **Music-reactive Navier-Stokes `FluidPipeline`** (`visualizer-core/src/pipelines/fluid.rs`).
14. **Packaging & CI** — signed Android release APK/AAB (+ optional `armeabi-v7a` / `x86_64`), Linux AppImage/DEB, Windows MSI/EXE, and GitHub Actions checks.

## Known Minor Warnings / Notes

- `composeApp/.../AuralisApp.kt`: deprecation warning for `Slider(value, onValueChange, ...)` overload (switch to `SliderState` during polish).
- `desktopApp/build.gradle.kts`: deprecation warning for `compose.desktop.currentOs`.
- `core/build.gradle.kts`: AGP note that `commonTest` runs on JVM (not Android host tests yet).
- Git repository has **not** been initialized yet (`git init` pending user preference).
