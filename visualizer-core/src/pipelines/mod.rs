pub mod fluid;
pub mod ncs;
pub mod prism;

pub use fluid::FluidPipeline;
pub use ncs::NcsPipeline;
pub use prism::PrismRingPipeline;

use crate::audio::AudioFrame;
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ActiveMode {
    Ncs,
    Prism,
    Fluid,
}

impl ActiveMode {
    fn from_style(style: u32) -> Self {
        match style {
            5 | 6 => Self::Prism,
            7 | 8 => Self::Fluid,
            _ => Self::Ncs,
        }
    }
}

/// Routes live rendering between independent `VisualizerPipeline` plugins:
/// - `NcsPipeline` (`shaders/ncs_lite.wgsl`) for styles `1`, `3`, `4` (legacy `0`/`2` map to `3`/`4`)
/// - `PrismRingPipeline` (`shaders/prism_ring.wgsl`) for styles `5..=6`
/// - `FluidPipeline` (`shaders/fluid.wgsl`, Navier-Stokes) for styles `7..=8`
pub struct VisualizerRouter {
    ncs: NcsPipeline,
    prism: Option<PrismRingPipeline>,
    fluid: Option<FluidPipeline>,
    active: ActiveMode,
    width: u32,
    height: u32,
    target_format: wgpu::TextureFormat,
}

impl VisualizerRouter {
    pub fn new_with_capability(
        device: &wgpu::Device,
        width: u32,
        height: u32,
        target_format: wgpu::TextureFormat,
        params: &NcsParams,
        full_atomic_supported: bool,
    ) -> Self {
        let active = ActiveMode::from_style(params.visualizer_style);
        let ncs = NcsPipeline::new_with_capability(
            device,
            width,
            height,
            target_format,
            params,
            full_atomic_supported,
        );
        let prism = if active == ActiveMode::Prism {
            Some(PrismRingPipeline::new(device, width, height, target_format, params))
        } else {
            None
        };
        let fluid = if active == ActiveMode::Fluid {
            Some(FluidPipeline::new(device, width, height, target_format, params))
        } else {
            None
        };
        Self {
            ncs,
            prism,
            fluid,
            active,
            width: width.max(1),
            height: height.max(1),
            target_format,
        }
    }

    pub fn is_lite_fallback(&self) -> bool {
        self.active == ActiveMode::Ncs && self.ncs.is_lite_fallback()
    }
}

impl VisualizerPipeline for VisualizerRouter {
    fn name(&self) -> &'static str {
        match self.active {
            ActiveMode::Prism => "prism_ring",
            ActiveMode::Fluid => "navier_stokes_fluid",
            ActiveMode::Ncs => self.ncs.name(),
        }
    }

    fn resize(&mut self, device: &wgpu::Device, width: u32, height: u32, format: wgpu::TextureFormat) {
        self.width = width.max(1);
        self.height = height.max(1);
        self.target_format = format;
        self.ncs.resize(device, self.width, self.height, format);
        if let Some(p) = self.prism.as_mut() {
            p.resize(device, self.width, self.height, format);
        }
        if let Some(f) = self.fluid.as_mut() {
            f.resize(device, self.width, self.height, format);
        }
    }

    fn prepare_for_params(&mut self, device: &wgpu::Device, params: &NcsParams) {
        let next = ActiveMode::from_style(params.visualizer_style);
        self.active = next;
        match next {
            ActiveMode::Prism => {
                if self.prism.is_none() {
                    self.prism = Some(PrismRingPipeline::new(
                        device,
                        self.width,
                        self.height,
                        self.target_format,
                        params,
                    ));
                }
                self.fluid = None;
                let mut lite_hint = params.clone();
                lite_hint.visualizer_style = 3;
                self.ncs.prepare_for_params(device, &lite_hint);
            }
            ActiveMode::Fluid => {
                if self.fluid.is_none() {
                    self.fluid = Some(FluidPipeline::new(
                        device,
                        self.width,
                        self.height,
                        self.target_format,
                        params,
                    ));
                }
                self.prism = None;
                let mut lite_hint = params.clone();
                lite_hint.visualizer_style = 3;
                self.ncs.prepare_for_params(device, &lite_hint);
            }
            ActiveMode::Ncs => {
                self.prism = None;
                self.fluid = None;
                self.ncs.prepare_for_params(device, params);
            }
        }
    }

    fn update(
        &mut self,
        queue: &wgpu::Queue,
        params: &NcsParams,
        audio: &AudioFrame,
        time: f32,
        width: u32,
        height: u32,
    ) {
        match self.active {
            ActiveMode::Prism => {
                if let Some(p) = self.prism.as_mut() {
                    p.update(queue, params, audio, time, width, height);
                }
            }
            ActiveMode::Fluid => {
                if let Some(f) = self.fluid.as_mut() {
                    f.update(queue, params, audio, time, width, height);
                }
            }
            ActiveMode::Ncs => {
                self.ncs.update(queue, params, audio, time, width, height);
            }
        }
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        width: u32,
        height: u32,
    ) {
        match self.active {
            ActiveMode::Prism => {
                if let Some(p) = self.prism.as_ref() {
                    p.encode(encoder, target, width, height);
                }
            }
            ActiveMode::Fluid => {
                if let Some(f) = self.fluid.as_ref() {
                    f.encode(encoder, target, width, height);
                }
            }
            ActiveMode::Ncs => {
                self.ncs.encode(encoder, target, width, height);
            }
        }
    }
}
