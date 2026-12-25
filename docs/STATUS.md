# Auralis (`AndroidRelease` Branch) — Status

This branch contains the clean release edition of Auralis without the full-atomic NCS shader, third-party shader presets, or third-party shader credits (those remain exclusively on `main`).

## Included Visualizers (Zero Compute / Zero Atomics / Zero Third-Party Shader Code)
- **NCS Lite** (`style = 3`, Android fresh-install default) & **Lite + Edge** (`style = 4`, default preset `Fluid Edge`) — `shaders/ncs_lite.wgsl`
- **Fluid Edge** (`style = 1`) — rounded rotating 12-band edge-only glow
- **Prism Ring** (`style = 5`) & **Prism + Edge** (`style = 6`) — `shaders/prism_ring.wgsl`
- **Fluid Sim** (`style = 7`) & **Fluid + Edge** (`style = 8`) — `shaders/fluid.wgsl` (10-pass ping-pong `Rgba16Float` Eulerian Navier-Stokes)
- **Transparent Shader Compositing** (`transparent_background`) across all 4 visualizers (Skia `PREMUL` on Desktop, translucent `TextureView` on Android)

Legacy saved/imported `visualizer_style` values `0` and `2` automatically remap to `3` (`NCS Lite`) and `4` (`Lite + Edge`).

## Preserved App Features (100% Parity)
- Real-time word-by-word synced lyrics (`Liquid Crystal`, `Minimal Glow`, `Classic`), BetterLyrics/SimpMusic/LRCLIB parallel fetch, on-disk lyrics cache, tap-to-seek, auto-centering.
- Display backgrounds (`Shader`, `Image / GIF`, `Solid Color`, `Dynamic Shader`), `Google Theme`, Album-Art Ambient Tinting (+ visualizer sync).
- Android `AudioPlaybackCapture` (never microphone), click-through `Fluid Edge` overlay (per-edge toggles, notch-safe), AOD / lock-screen triggers with cached lyrics.
- Desktop Wayland click-through overlay, `F11` fullscreen, D-Bus/idle AOD, PipeWire loopback FFT, MPRIS2 controls.
- Compact playback HUD, custom named presets + JSON import/export, two-tap Reset Settings, Audio DSP controls.

## Removed on This Branch
- `visualizer-core/src/shaders/ncs.wgsl`
- `visualizer-core/examples/render_qa.rs`
- `THIRD_PARTY_NOTICES.md`
- Full-atomic `NcsPipeline` compute/storage/resolve/multi-pass glow code
- Presets: `classic_blue`, `wayves_default`, `wayves_mic`, `wayves_shell`, `glava_purple`, `glava_crimson`, `android_style`, `ultra_sphere`
- Full-atomic-only visualizer settings controls (multi-pass glow knobs, Z grid layers, form scale, Euler rotations, sphere center/scale/strength, outer clamp, periodic noise loop, affect size/opacity, fractal dimensions, 9-point sampling UI, atomic color tracking, GLava/WayVes blend/tone toggles)
