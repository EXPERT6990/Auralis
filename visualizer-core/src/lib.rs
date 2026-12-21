#[cfg(target_os = "android")]
pub mod android_surface;
pub mod audio;
pub mod audio_capture;
pub mod ffi;
#[cfg(not(target_os = "android"))]
pub mod offscreen;
pub mod params;
pub mod pipeline;
pub mod pipelines;
#[cfg(feature = "preview")]
pub mod renderer;

pub use audio::{AudioFrame, AudioProcessor, FftAnalyzer, SPECTRUM_BINS, demo_audio_frame};
pub use audio_capture::LoopbackCapture;
#[cfg(not(target_os = "android"))]
pub use offscreen::OffscreenRenderer;
pub use params::{NcsParams, PresetId};
pub use pipeline::VisualizerPipeline;
pub use pipelines::NcsPipeline;
#[cfg(feature = "preview")]
pub use renderer::VisualizerRenderer;
