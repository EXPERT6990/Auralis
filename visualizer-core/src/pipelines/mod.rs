pub mod fluid;
pub mod ncs;
pub mod prism;

pub use fluid::FluidPipeline;
pub use ncs::NcsPipeline;
pub use prism::PrismRingPipeline;

use crate::audio::AudioFrame;
use crate::params::NcsParams;
use crate::pipeline::VisualizerPipeline;

/// Routes live rendering between independent `VisualizerPipeline` plugins (`NcsPipeline` for
/// styles `0..=4` and `PrismRingPipeline` for styles `5..=6`) without duplicating host code.
pub struct VisualizerRouter {
    ncs: NcsPipeline,
    prism: Option<PrismRingPipeline>,
    active_prism: bool,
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
        let active_prism = matches!(params.visualizer_style, 5 | 6);
        let ncs = NcsPipeline::new_with_capability(
            device,
            width,
            height,
            target_format,
            params,
            full_atomic_supported,
        );
        let prism = if active_prism {
            Some(PrismRingPipeline::new(device, width, height, target_format, params))
        } else {
            None
        };
        Self {
            ncs,
            prism,
            active_prism,
            width: width.max(1),
            height: height.max(1),
            target_format,
        }
    }

    pub fn is_lite_fallback(&self) -> bool {
        !self.active_prism && self.ncs.is_lite_fallback()
    }
}

impl VisualizerPipeline for VisualizerRouter {
    fn name(&self) -> &'static str {
        if self.active_prism {
            "prism_ring"
        } else {
            self.ncs.name()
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
    }

    fn prepare_for_params(&mut self, device: &wgpu::Device, params: &NcsParams) {
        let want_prism = matches!(params.visualizer_style, 5 | 6);
        self.active_prism = want_prism;
        if want_prism {
            if self.prism.is_none() {
                self.prism = Some(PrismRingPipeline::new(
                    device,
                    self.width,
                    self.height,
                    self.target_format,
                    params,
                ));
            }
            // Reclaim Full Atomic depth/color/glow buffers while Prism Ring is active.
            let mut lite_hint = params.clone();
            lite_hint.visualizer_style = 3;
            self.ncs.prepare_for_params(device, &lite_hint);
        } else {
            self.ncs.prepare_for_params(device, params);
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
        if self.active_prism {
            if let Some(p) = self.prism.as_mut() {
                p.update(queue, params, audio, time, width, height);
            }
        } else {
            self.ncs.update(queue, params, audio, time, width, height);
        }
    }

    fn encode(
        &self,
        encoder: &mut wgpu::CommandEncoder,
        target: &wgpu::TextureView,
        width: u32,
        height: u32,
    ) {
        if self.active_prism {
            if let Some(p) = self.prism.as_ref() {
                p.encode(encoder, target, width, height);
            }
        } else {
            self.ncs.encode(encoder, target, width, height);
        }
    }
}
