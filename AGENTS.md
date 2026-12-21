# Auralis — Canonical Agent Rules

Read this file **first** in every new conversation, together with:
- [docs/ARCHITECTURE.md](./docs/ARCHITECTURE.md) — exact file map, JNI exports, JSON schema, and solved platform quirks.
- [docs/STATUS.md](./docs/STATUS.md) — exact current state (done vs. partial vs. remaining vs. backlog).

**Do not invent file paths, Gradle task names, APIs, or completion status.** Check the actual repo files and `docs/STATUS.md` before acting.

## Verified Toolchain (do not assume older versions)

- **Rust:** `1.100.1` · `wgpu = "31"` · `winit = "0.30"` (optional `preview` feature) · `rustfft = "6"` · `jni-sys = "0.4"` · `ndk-sys = "0.6"` · `raw-window-handle = "0.6"`
- **Kotlin / Android:** Kotlin `2.5.0` · AGP `9.5.3` · Compose Multiplatform `1.13.0` · Gradle `9.8.1` · JVM toolchain `21` · `compileSdk 37.2` · `minSdk 26` · `targetSdk 35` · NDK `30.0.16248370` (`arm64-v8a`)

## Hard Rules (do not violate)

1. **No OS-specific APIs in `core/commonMain` or `composeApp/commonMain`.**
   - Declare contracts in `core/src/commonMain/kotlin/dev/auralis/core/platform/`.
   - Implement them only in `desktopApp/`, `androidApp/`, `jvmMain`, or `androidMain`.
2. **Keep `androidApp` thin.**
   - `androidApp` does NOT depend directly on Compose `foundation`/`material3`. Pass state/callbacks/slots (like `visualizerSlot`, `bannerMessage`) into `AuralisApp(...)` inside `composeApp`.
3. **No `#define` customization in shaders.**
   - Every visual setting lives as a live uniform in `visualizer-core/src/params.rs` and mirrors `core/src/commonMain/kotlin/dev/auralis/core/model/VisualizerParams.kt` using **exact `snake_case` JSON keys** (`@SerialName`).
   - All spatial math scales relative to `min(viewport.x, viewport.y) * 0.5` so resizing never clips or turns spheres into squares.
   - Colors in `NcsParams` are **linear space** (swapchain is sRGB).
4. **One shader codebase (WGSL).**
   - Write GPU stages only in `visualizer-core/src/shaders/`. Do not add OpenGL / GLES / HLSL forks.
5. **Plugin trait for visualizer modes.**
   - Every mode implements `VisualizerPipeline` in `visualizer-core/src/pipeline.rs` (`pipelines/ncs.rs` now; `pipelines/fluid.rs` future Navier-Stokes fluid sim).
6. **Keep `winit` optional & Android builds clean.**
   - `winit` stays behind the Cargo `preview` feature so Android builds (`--lib --no-default-features`) never pull desktop dependencies.
7. **Mobile-safe default preset.**
   - `Fluid Edge` is the default preset. `max_fps` defaults to `60` (`0` = uncapped). Never hardcode `screen.x * screen.y` particles.
8. **No stray root scaffolding.**
   - Never add `package.json`, `vite.config.ts`, `src/`, or duplicate wrapper folders in the repo root.
9. **Verify `wgpu 31` / `jni-sys 0.4` APIs before writing them.**
   - `wgpu 31`: `queue.present(output)`, `PowerPreference::default()`, `SurfaceColorSpace::default()`, `apply_limit_buckets: false`, `default_queue: QueueDescriptor::default()`, `PollType::Wait { submission_index: None, timeout: None }`.
   - `jni-sys 0.4`: JNI functions are nested under `(**env).v1_1.*` (e.g. `NewStringUTF`, `GetStringUTFChars`); `jboolean` is `bool` (not `u8`).
10. **Feature parity rule (Android & Desktop).**
    - Any new feature (unless explicitly scoped to one platform by the user) must be implemented for **both** Android and Desktop. Both share the same single-screen fullscreen UI inside `AuralisApp`.

## Verified Build & Verify Commands

Always run the commands relevant to what you changed before finishing:

### Rust (`visualizer-core/`)
```bash
cargo test --manifest-path visualizer-core/Cargo.toml
cargo build --manifest-path visualizer-core/Cargo.toml --bin auralis-preview
./scripts/build-android-core.sh          # builds arm64-v8a release .so into androidApp/src/main/jniLibs/arm64-v8a/
```

### Kotlin Multiplatform (`core/`, `composeApp/`, `desktopApp/`, `androidApp/`)
```bash
./gradlew :core:jvmTest
./gradlew :desktopApp:compileKotlinJvm
./gradlew :androidApp:assembleDebug
```
*(Note: the desktop compile task is `:desktopApp:compileKotlinJvm`, NOT `:desktopApp:compileKotlin`.)*

### Run
```bash
./gradlew :desktopApp:run
cargo run --manifest-path visualizer-core/Cargo.toml --bin auralis-preview -- --load
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

## External Reference Folders (read-only inspiration)

- `/home/expert/Desktop/NCS_Spectrum_GLava` — original GLava shader math & parameters.
- `/home/expert/Desktop/WayVes` — GPL-3.0-only Wayland visualizer (`shaders/ncs/structs.glsl`, periodic noise notice).
- `/home/expert/Desktop/SimpMusic` — KMP/CMP architecture reference (same Kotlin/AGP/CMP versions).
- `/home/expert/Projects/LyricsPulse` — prior Android/Desktop prototype (source for proven TTML/MPRIS/MediaSession logic).
- `/home/expert/Desktop/Auralis/OUTPUTS/` — user-provided visual references (`NCS_GLAVA.png`, `LyricPulse1.jpg`, `LyricsPulse2.jpg`, `Screencast_20261220_161205.webm`).

**Licensing note:** Do not copy GPL-3.0 code from `WayVes` directly unless you explicitly switch the project license to GPL-3.0 compatible and keep MIT `webgl-noise` attribution. `visualizer-core/src/shaders/ncs.wgsl` is currently written cleanly from first principles.

## End-of-Task Rule

After any meaningful feature or architectural change:
1. Run the relevant verification commands above and report exact results.
2. Update [docs/STATUS.md](./docs/STATUS.md) (and [docs/ARCHITECTURE.md](./docs/ARCHITECTURE.md) if files, contracts, or JNI exports changed) so the next conversation starts from accurate ground truth.
