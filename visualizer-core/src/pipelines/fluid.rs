/// Placeholder for Phase 5: Music-reactive Eulerian Navier-Stokes fluid simulation.
///
/// Planned WGSL compute stages sharing the exact same `AudioFrame` input and `VisualizerPipeline`
/// trait:
/// 1. `splat` — inject velocity & dye impulses driven by FFT frequency bands / beat transients
/// 2. `curl` & `vorticity` — preserve swirling filaments
/// 3. `divergence` & Jacobi `pressure` iterations — enforce incompressible flow
/// 4. `gradient_subtract` — project velocity field
/// 5. `advect` — semi-Lagrangian advection for velocity and dye textures
/// 6. `bloom` & composite — glow post-process shared with the app
pub struct FluidPipeline;
