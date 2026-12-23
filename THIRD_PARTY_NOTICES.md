# Third-Party Notices

Auralis incorporates algorithms, presets, and shader code adapted from the following open-source projects.

---

## WayVes (GPL-3.0-only)

- Source: `WayVes` (`shaders/ncs/structs.glsl`, `shaders/ncs/fragment/1.frag`, `shaders/ncs/fragment/2.frag`, `shaders/utils/post-processing/glow/fragment/1.frag`, `starter-configs/ncs.glsl`, `advanced-configs/batmobile-wallpaper-extreme/ncs.glsl`, `advanced-configs/batmobile-wallpaper-extreme/ncs_mic.glsl`, `advanced-configs/WayVes Shell/wayves-shell/center-bar/ncs.glsl`, `include/AudioShaderStages.cpp`, `include/PipeWireHandler.cpp`, `include/ShaderProgram.cpp`, `schemas/WayVes_config_schema.json`)
- License: GNU General Public License v3.0 only (see [LICENSE](./LICENSE))
- Usage in Auralis:
  - WGSL port of the NCS atomic particle scatter, depth resolve, spherical coordinate grid, rotation matrices, 8-band sorted audio curve, and multi-pass radial glow shader logic inside `visualizer-core/src/shaders/ncs.wgsl`.
  - Parameter semantics, audio DSP smoothing/gravity/averaging model, and NCS preset configurations (`WayVes Default`, `WayVes Pink Mic`, `WayVes Shell`) in `visualizer-core/src/params.rs`, `visualizer-core/src/audio.rs`, and `core/src/commonMain/kotlin/dev/auralis/core/model/VisualizerParams.kt`.

---

## NCS_Spectrum_GLava (GPL-3.0)

- Source: `NCS_Spectrum_GLava` (`ncs.glsl`, `ncs/1.frag`, `ncs/2.frag`, `ncs/3.frag`)
- License: GNU General Public License v3.0 (see [LICENSE](./LICENSE))
- Usage in Auralis:
  - Original NCS audio-reactive sphere parameters, 2-pass resolve → glow pipeline, `0.92 + 0.92 / sqrt(length)` glow tone curve, and preset color/parameter inspirations (`Classic Blue`, `GLava Purple`, `GLava Crimson`).

---

## webgl-noise (MIT)

Classic Perlin noise, periodic variant (`pnoise(vec4, vec4)`), ported to WGSL inside `visualizer-core/src/shaders/ncs.wgsl`:

```text
Classic Perlin noise, periodic variant, from https://github.com/stegu/webgl-noise
Copyright (C) 2011-2016 by Stefan Gustavson

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit
persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the
Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
```
