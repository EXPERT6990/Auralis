use crate::audio::AudioFrame;
use crate::params::NcsParams;

/// Common interface implemented by every GPU visualizer mode.
///
/// - Current: `NcsPipeline` (`pipelines/ncs.rs`)
/// - Future (Phase 5): `FluidPipeline` (`pipelines/fluid.rs`, Navier-Stokes compute sim)
pub trait VisualizerPipeline {
    fn name(&self) -> &'static str;

    /// Optionally allocates lazy GPU resources when switching styles/modes at runtime.
    fn prepare_for_params(&mut self, _device: &wgpu::Device, _params: &NcsParams) {}

    fn resize(&mut self, device: &wgpu::Device, width: u32, height: u32, format: wgpu::TextureFormat);

    fn update(
        &mut self,
        queue: &wgpu::Queue,
        params: &NcsParams,
        audio: &AudioFrame,
        time: f32,
        width: u32,
        height: u32,
    );

    fn encode(&self, encoder: &mut wgpu::CommandEncoder, target: &wgpu::TextureView, width: u32, height: u32);
}
