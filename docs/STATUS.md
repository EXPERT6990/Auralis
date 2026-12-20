# Auralis — Project Status & Backlog

Update this file at the end of every meaningful milestone so future sessions never re-do finished work or guess what's wired.

## Completed & Verified

- **Core architecture & agent docs** — KMP + Compose Multiplatform + Rust/`wgpu` layout mirroring SimpMusic (`AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `.cursorrules`, `docs/ARCHITECTURE.md`, `docs/STATUS.md`).
- **Rust `wgpu` engine (`visualizer-core/`):**
  - WGSL `NcsPipeline` (`shaders/ncs.wgsl`): atomic `u32` storage buffer, C² quintic 3D Perlin FBM, spherical hollow-out with `feather`, resolution-relative scaling, sub-pixel scatter, radial glow.
  - Presets (`Fluid Edge` default, `Classic Blue`, `Ultra Sphere`) with `snake_case` JSON save/load & hot-reload (`--preset <path>`).
  - Live `max_fps` frame pacing (default `60`, selectable `30 / 60 / 90 / 120 / 144` or `0` uncapped).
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
  - Responsive layout (`BoxWithConstraints`): side-by-side on desktop, stacked (`visualizerSlot` → lyrics → controls) on portrait Android.
  - LyricsPulse-inspired frosted glass active word-by-word pill, dimmed surrounding lines, centered Instrumental card, ambient Fluid-Edge border glow.
  - Live presets, Max FPS selector, Density/Glow/Radius/Feather/Audio Reaction sliders, Grid/ColorTrack toggles, sync offset nudge, click-line-to-sync.
- **Desktop (`desktopApp/`):**
  - `LinuxMprisMediaBridge` (`gdbus` MPRIS2, including stuck-`Position` fix verified against SimpMusic).
  - `DesktopVisualizerHost` launching `auralis-preview --preset` with live JSON hot-reload.
- **Android (`androidApp/`):**
  - Notification Access permission banner (`ACTION_NOTIFICATION_LISTENER_SETTINGS`) + auto-start on resume.
  - `AndroidMediaSessionBridge` verified on real Android device (accurate mid-song word-by-word lyrics).
  - Bundled `arm64-v8a` `libauralis_visualizer_core.so` (`7.9 MB` release) + live `SurfaceView` wired via JNI into `AuralisApp`.
  - `:androidApp:assembleDebug` builds cleanly (`androidApp/build/outputs/apk/debug/androidApp-debug.apk`).

## Not Yet Implemented (Next Steps)

1. **Android real audio capture → JNI:** Wire `android.media.audiofx.Visualizer` (and optional `AudioPlaybackCapture`) into `NativeVisualizerBridge.updateAudio()` so Android reacts to real playback instead of the demo pulse.
2. **Verify Android `SurfaceView` rendering on device:** User has confirmed lyrics + JNI load; confirm live `wgpu` sphere rendering/FPS/lifecycle on real phone (Vulkan vs GLES fallback, pause/resume, rotation).
3. **Tap lyric line/word to seek real playback:** Wire `MediaController.transportControls.seekTo()` on Android and MPRIS `SetPosition` (plus Windows SMTC seek) on Desktop.
4. **Unified single-screen stage & immersive fullscreen:** One screen combining visualizer + lyrics, hiding all settings by default and dynamically revealing a corner settings button on tap/hover.
5. **Windows backends:** WASAPI loopback in `visualizer-core/src/audio_capture.rs` and SMTC `MediaSessionBridge` in `desktopApp/`.
6. **Transparent overlay / AOD / lock-screen modes:** Wayland layer-shell / X11 / Windows layered click-through window; Android overlay, AOD, and lock-screen services (porting proven parts from `LyricsPulse`).
7. **In-window Desktop `wgpu` embedding** (replacing spawned `auralis-preview` process when desired).
8. **NCS shader & preset polish pass:** Side-by-side tuning against `OUTPUTS/NCS_GLAVA.png`, `WayVes`, and `OUTPUTS/Screencast_20261220_161205.webm`; true transparent compositing; color pickers; expanded lyrics/visualizer styles, fonts, particle/mode options; named preset import/export UI.
9. **On-disk lyrics cache, album art tinting, playback controls** (play/pause/skip).
10. **Packaging & extra Android ABIs:** Optional `x86_64` / `armeabi-v7a` builds, release signing, AppImage/DEB, MSI/EXE.
11. **Long-term (Phase 5):** Music-reactive Navier-Stokes `FluidPipeline` (`visualizer-core/src/pipelines/fluid.rs`).

## Known Minor Warnings / Notes

- `composeApp/.../AuralisApp.kt`: deprecation warning for `Slider(value, onValueChange, ...)` overload (switch to `SliderState` during polish).
- `desktopApp/build.gradle.kts`: deprecation warning for `compose.desktop.currentOs`.
- `core/build.gradle.kts`: AGP note that `commonTest` runs on JVM (not Android host tests yet).
- Git repository has **not** been initialized yet (`git init` pending user preference).
