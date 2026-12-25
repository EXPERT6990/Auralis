# Auralis

Cross-platform music-reactive GPU visualizer and real-time word-by-word synced-lyrics app for **Android, Linux, and Windows** (built on a `wgpu` backend that also targets macOS/iOS).

## Docs

- [AGENTS.md](./AGENTS.md) — Canonical rules, toolchain versions, verified build commands (for Codex, Antigravity, Claude Code, Copilot, Cursor).
- [docs/ARCHITECTURE.md](./docs/ARCHITECTURE.md) — Exact module/file map, Kotlin ↔ Rust JSON schema, JNI exports, and solved platform quirks.
- [docs/STATUS.md](./docs/STATUS.md) — Current progress, known warnings, and next steps.

## Quick Start

### Desktop app (Compose UI + MPRIS + Word-by-word lyrics + live GPU visualizer)
```bash
./scripts/build-desktop-overlay.sh   # Optional: Linux Wayland click-through Fluid Edge overlay
./gradlew :desktopApp:run
```

### Standalone Rust `wgpu` preview
```bash
cargo run --manifest-path visualizer-core/Cargo.toml --bin auralis-preview
# Or reload saved preset:
cargo run --manifest-path visualizer-core/Cargo.toml --bin auralis-preview -- --load
```

Preview keys: `[1]` Fluid Edge · `[2]` NCS Lite · `[3]` Prism Ring · `[4]` Fluid Sim · `[Up/Down]` Density · `[Left/Right]` Glow · `[G]` Grid · `[R]` Radial/XYZ · `[C]` Palette Alt · `[M]` Live/Demo audio · `[S]` Save preset JSON · `[Esc]` Quit.

> **Branch note (`AndroidRelease`):** This branch ships the clean release edition with lightweight single-pass visualizers only (**NCS Lite**, **Fluid Edge**, **Prism Ring**, and **Navier-Stokes Fluid Sim**) — the full-atomic NCS shader and all third-party shader presets/credits live only on `main`.

### Android APK (`arm64-v8a`)
```bash
./scripts/build-android-core.sh
./gradlew :androidApp:assembleDebug
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```
