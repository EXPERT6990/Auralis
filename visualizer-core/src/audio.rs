use std::f32::consts::PI;
use std::sync::Arc;

use rustfft::{Fft, FftPlanner, num_complex::Complex};

pub const SPECTRUM_BINS: usize = 64;
pub const FFT_SIZE: usize = 2048;
pub const MAX_AVERAGE_FRAMES: usize = 16;

/// WayVes-inspired audio DSP configuration applied before uniforms reach the shaders.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct AudioDspConfig {
    /// Gravity drop rate (higher = faster decay; WayVes default: 4.2).
    pub gravity_step: f32,
    /// Number of recent frames averaged in ring buffer (1..=16; WayVes default: 5).
    pub average_frames: u32,
    /// Adjacent-bin smoothing blend factor (0..1; WayVes default: 0.025).
    pub smooth_factor: f32,
    /// Left/right neighbor count used for adjacent-bin smoothing (0..=8).
    pub adjacent_sample_nums: u32,
    /// 0 = average, 1 = peak, 2 = hybrid (WayVes `sample-mode`).
    pub sample_mode: u32,
    /// 0 = circular, 1 = sinusoidal, 2 = linear weighting curve (WayVes `round-formula`).
    pub round_formula: u32,
    /// Weight favoring average over peak when `sample_mode == 2`.
    pub sample_hybrid_weight: f32,
    /// Post-FFT gain multiplier (`1.0` = neutral).
    pub fft_scale: f32,
    /// Normalized bass cutoff ratio (`0.0` = off, up to `0.45`).
    pub fft_cutoff: f32,
}

impl Default for AudioDspConfig {
    fn default() -> Self {
        Self {
            gravity_step: 4.2,
            average_frames: 5,
            smooth_factor: 0.025,
            adjacent_sample_nums: 1,
            sample_mode: 0,
            round_formula: 0,
            sample_hybrid_weight: 0.65,
            fft_scale: 1.0,
            fft_cutoff: 0.0,
        }
    }
}

/// Normalized audio snapshot consumed by every visualizer pipeline.
#[derive(Debug, Clone)]
pub struct AudioFrame {
    pub spectrum: [f32; SPECTRUM_BINS],
    pub bass: f32,
    pub mid: f32,
    pub treble: f32,
    pub energy: f32,
}

impl Default for AudioFrame {
    fn default() -> Self {
        Self {
            spectrum: [0.0; SPECTRUM_BINS],
            bass: 0.0,
            mid: 0.0,
            treble: 0.0,
            energy: 0.0,
        }
    }
}

/// Applies attack/gravity decay, ring-buffer frame averaging, and configurable spatial smoothing
/// inspired by WayVes's `AudioShaderStages` (gravity -> average -> smooth).
#[derive(Debug, Clone)]
pub struct AudioProcessor {
    smoothed: AudioFrame,
    gravity_state: AudioFrame,
    history: [[f32; SPECTRUM_BINS]; MAX_AVERAGE_FRAMES],
    history_scalars: [[f32; 4]; MAX_AVERAGE_FRAMES], // bass, mid, treble, energy
    history_idx: usize,
    history_filled: usize,
    pub config: AudioDspConfig,
    pub attack: f32,
    pub decay: f32,
}

impl Default for AudioProcessor {
    fn default() -> Self {
        Self {
            smoothed: AudioFrame::default(),
            gravity_state: AudioFrame::default(),
            history: [[0.0; SPECTRUM_BINS]; MAX_AVERAGE_FRAMES],
            history_scalars: [[0.0; 4]; MAX_AVERAGE_FRAMES],
            history_idx: 0,
            history_filled: 0,
            config: AudioDspConfig::default(),
            attack: 0.65,
            decay: 0.16,
        }
    }
}

impl AudioProcessor {
    pub fn configure(&mut self, cfg: AudioDspConfig) {
        self.config = AudioDspConfig {
            gravity_step: cfg.gravity_step.clamp(0.2, 20.0),
            average_frames: cfg.average_frames.clamp(1, MAX_AVERAGE_FRAMES as u32),
            smooth_factor: cfg.smooth_factor.clamp(0.0, 1.0),
            adjacent_sample_nums: cfg.adjacent_sample_nums.min(8),
            sample_mode: cfg.sample_mode.min(2),
            round_formula: cfg.round_formula.min(2),
            sample_hybrid_weight: cfg.sample_hybrid_weight.clamp(0.0, 1.0),
            fft_scale: cfg.fft_scale.clamp(0.1, 4.0),
            fft_cutoff: cfg.fft_cutoff.clamp(0.0, 0.45),
        };
        // Map WayVes gravity_step (default 4.2 -> decay ~0.16) cleanly.
        self.decay = (self.config.gravity_step * 0.038).clamp(0.03, 0.65);
    }

    pub fn process(&mut self, input: &AudioFrame) -> &AudioFrame {
        let cfg = self.config;
        let scale = cfg.fft_scale;
        let cutoff_bins = (cfg.fft_cutoff * SPECTRUM_BINS as f32).floor() as usize;

        // 1. Gravity pass (max-hold attack + configurable decay step)
        for i in 0..SPECTRUM_BINS {
            let raw = if i < cutoff_bins {
                0.0
            } else {
                (input.spectrum[i] * scale).clamp(0.0, 1.0)
            };
            let cur = self.gravity_state.spectrum[i];
            let alpha = if raw > cur { self.attack } else { self.decay };
            self.gravity_state.spectrum[i] = cur + (raw - cur) * alpha;
        }
        let g_bass = smooth_scalar(
            self.gravity_state.bass,
            input.bass * scale,
            self.attack,
            self.decay,
        );
        let g_mid = smooth_scalar(
            self.gravity_state.mid,
            input.mid * scale,
            self.attack,
            self.decay,
        );
        let g_treble = smooth_scalar(
            self.gravity_state.treble,
            input.treble * scale,
            self.attack,
            self.decay,
        );
        let g_energy = smooth_scalar(
            self.gravity_state.energy,
            input.energy * scale,
            self.attack,
            self.decay,
        );
        self.gravity_state.bass = g_bass;
        self.gravity_state.mid = g_mid;
        self.gravity_state.treble = g_treble;
        self.gravity_state.energy = g_energy;

        // 2. Ring-buffer multi-frame averaging pass
        let slot = self.history_idx % MAX_AVERAGE_FRAMES;
        self.history[slot] = self.gravity_state.spectrum;
        self.history_scalars[slot] = [g_bass, g_mid, g_treble, g_energy];
        self.history_idx = (self.history_idx + 1) % MAX_AVERAGE_FRAMES;
        self.history_filled = (self.history_filled + 1).min(MAX_AVERAGE_FRAMES);

        let window = (cfg.average_frames as usize).clamp(1, self.history_filled.max(1));
        let mut avg_spec = [0.0f32; SPECTRUM_BINS];
        let mut avg_scalars = [0.0f32; 4];
        for k in 0..window {
            let idx = (self.history_idx + MAX_AVERAGE_FRAMES - 1 - k) % MAX_AVERAGE_FRAMES;
            let frame = &self.history[idx];
            for i in 0..SPECTRUM_BINS {
                avg_spec[i] += frame[i];
            }
            for c in 0..4 {
                avg_scalars[c] += self.history_scalars[idx][c];
            }
        }
        let inv_w = 1.0 / window as f32;
        for v in &mut avg_spec {
            *v *= inv_w;
        }
        for v in &mut avg_scalars {
            *v *= inv_w;
        }

        // 3. Adjacent-bin spatial smoothing pass (WayVes round-formula & sample-mode)
        let adj = cfg.adjacent_sample_nums as usize;
        let smooth_amt = cfg.smooth_factor.clamp(0.0, 1.0);
        if adj > 0 && smooth_amt > 0.001 {
            for i in 0..SPECTRUM_BINS {
                let mut w_sum = 0.0f32;
                let mut v_sum = 0.0f32;
                let mut peak = 0.0f32;
                let lo = i.saturating_sub(adj);
                let hi = (i + adj).min(SPECTRUM_BINS - 1);
                for j in lo..=hi {
                    let dist = (j as isize - i as isize).unsigned_abs() as f32 / (adj as f32 + 1.0);
                    let w = round_weight(1.0 - dist, cfg.round_formula);
                    let val = avg_spec[j];
                    v_sum += val * w;
                    w_sum += w;
                    if val > peak {
                        peak = val;
                    }
                }
                let mean = v_sum / w_sum.max(1e-5);
                let blended = match cfg.sample_mode {
                    1 => peak,
                    2 => peak + (mean - peak) * cfg.sample_hybrid_weight,
                    _ => mean,
                };
                self.smoothed.spectrum[i] =
                    (avg_spec[i] + (blended - avg_spec[i]) * smooth_amt).clamp(0.0, 1.0);
            }
        } else {
            self.smoothed.spectrum = avg_spec;
        }

        self.smoothed.bass = avg_scalars[0].clamp(0.0, 1.0);
        self.smoothed.mid = avg_scalars[1].clamp(0.0, 1.0);
        self.smoothed.treble = avg_scalars[2].clamp(0.0, 1.0);
        self.smoothed.energy = avg_scalars[3].clamp(0.0, 1.0);

        &self.smoothed
    }
}

#[inline]
fn round_weight(x: f32, formula: u32) -> f32 {
    let t = x.clamp(0.0, 1.0);
    match formula {
        // 0 = circular (matches WayVes shaders/utils/audio/utils.glsl)
        0 => (1.0 - (t - 1.0) * (t - 1.0)).max(0.0).sqrt(),
        // 1 = sinusoidal
        1 => 0.5 * (PI * t - PI * 0.5).sin() + 0.5,
        // 2 = linear
        _ => t,
    }
}

fn smooth_scalar(current: f32, target: f32, attack: f32, decay: f32) -> f32 {
    let clamped = target.clamp(0.0, 1.0);
    let alpha = if clamped > current { attack } else { decay };
    current + (clamped - current) * alpha
}

/// Reusable Hann-windowed FFT analyzer converting mono PCM samples into `AudioFrame`.
/// Shared by Linux PipeWire/PulseAudio, future Windows WASAPI, and Android JNI PCM feeds.
pub struct FftAnalyzer {
    fft: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    buffer: Vec<Complex<f32>>,
    sample_rate: f32,
}

impl FftAnalyzer {
    pub fn new(sample_rate: u32) -> Self {
        let mut planner = FftPlanner::<f32>::new();
        let fft = planner.plan_fft_forward(FFT_SIZE);
        let window = (0..FFT_SIZE)
            .map(|i| 0.5 * (1.0 - (2.0 * PI * i as f32 / (FFT_SIZE - 1) as f32).cos()))
            .collect();
        Self {
            fft,
            window,
            buffer: vec![Complex::new(0.0, 0.0); FFT_SIZE],
            sample_rate: sample_rate.max(8_000) as f32,
        }
    }

    pub fn analyze(&mut self, samples: &[f32]) -> AudioFrame {
        let len = samples.len().min(FFT_SIZE);
        let offset = FFT_SIZE - len;
        for (i, slot) in self.buffer.iter_mut().enumerate() {
            let s = if i >= offset { samples[i - offset] } else { 0.0 };
            *slot = Complex::new(s * self.window[i], 0.0);
        }

        self.fft.process(&mut self.buffer);

        let nyquist = self.sample_rate * 0.5;
        let max_bin = FFT_SIZE / 2;
        let min_freq = 28.0_f32;
        let max_freq = 16_000.0_f32.min(nyquist * 0.95);
        let inv_fft = 1.0 / (FFT_SIZE as f32 * 0.25);

        let mut spectrum = [0.0f32; SPECTRUM_BINS];
        for (i, out_bin) in spectrum.iter_mut().enumerate() {
            let t0 = i as f32 / SPECTRUM_BINS as f32;
            let t1 = (i + 1) as f32 / SPECTRUM_BINS as f32;
            let f0 = min_freq * (max_freq / min_freq).powf(t0);
            let f1 = min_freq * (max_freq / min_freq).powf(t1);

            let b0 = ((f0 / nyquist) * max_bin as f32).floor() as usize;
            let b1 = (((f1 / nyquist) * max_bin as f32).ceil() as usize)
                .max(b0 + 1)
                .min(max_bin);

            let mut peak = 0.0_f32;
            for c in &self.buffer[b0.min(max_bin - 1)..b1] {
                let mag = c.norm() * inv_fft;
                if mag > peak {
                    peak = mag;
                }
            }

            // Gentle perceptual tilt so highs remain visible alongside strong bass.
            let tilt = 1.0 + t0 * 1.45;
            let scaled = (peak * tilt).max(0.0);
            // Log compression mapped neatly into [0, 1].
            let db = 20.0 * (scaled + 1e-5).log10();
            *out_bin = ((db + 48.0) / 48.0).clamp(0.0, 1.0).powf(1.25);
        }

        let bass = (spectrum[0..10].iter().sum::<f32>() / 10.0).clamp(0.0, 1.0);
        let mid = (spectrum[10..34].iter().sum::<f32>() / 24.0).clamp(0.0, 1.0);
        let treble = (spectrum[34..64].iter().sum::<f32>() / 30.0).clamp(0.0, 1.0);
        let energy = (bass * 0.55 + mid * 0.30 + treble * 0.15).clamp(0.0, 1.0);

        AudioFrame {
            spectrum,
            bass,
            mid,
            treble,
            energy,
        }
    }
}

/// Generates a musical synthetic pulse for demo mode or when no audio loopback is available.
pub fn demo_audio_frame(time: f32) -> AudioFrame {
    let beat_phase = (time * 2.1).rem_euclid(1.0);
    let kick = (-beat_phase * 5.2).exp();
    let snare_phase = (time * 2.1 + 0.5).rem_euclid(1.0);
    let snare = (-snare_phase * 7.5).exp() * 0.65;

    let mut spectrum = [0.0f32; SPECTRUM_BINS];
    for (i, bin) in spectrum.iter_mut().enumerate() {
        let f = i as f32 / (SPECTRUM_BINS - 1) as f32;
        let bass_env = (1.0 - f).powf(2.4) * kick * 0.95;
        let mid_env = (-(f - 0.35).powi(2) * 18.0).exp() * (0.35 + snare * 0.65);
        let shimmer = (-(f - 0.72).powi(2) * 14.0).exp()
            * (0.18 + 0.14 * (time * 4.3 + f * 12.0).sin().abs());
        *bin = (bass_env + mid_env + shimmer).clamp(0.0, 1.0);
    }

    let bass = (spectrum[0..8].iter().sum::<f32>() / 8.0).clamp(0.0, 1.0);
    let mid = (spectrum[8..32].iter().sum::<f32>() / 24.0).clamp(0.0, 1.0);
    let treble = (spectrum[32..64].iter().sum::<f32>() / 32.0).clamp(0.0, 1.0);
    let energy = (bass * 0.55 + mid * 0.30 + treble * 0.15).clamp(0.0, 1.0);

    AudioFrame {
        spectrum,
        bass,
        mid,
        treble,
        energy,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fft_detects_low_frequency_sine_in_bass_bins() {
        let sr = 44_100u32;
        let mut analyzer = FftAnalyzer::new(sr);
        let freq = 80.0_f32;
        let samples: Vec<f32> = (0..FFT_SIZE)
            .map(|i| (2.0 * PI * freq * i as f32 / sr as f32).sin() * 0.8)
            .collect();
        let frame = analyzer.analyze(&samples);
        assert!(frame.bass > 0.3, "expected bass energy, got {}", frame.bass);
        assert!(frame.bass > frame.treble, "80 Hz sine should dominate bass over treble");
    }

    #[test]
    fn audio_processor_applies_cutoff_average_and_smoothing() {
        let mut proc = AudioProcessor::default();
        proc.configure(AudioDspConfig {
            gravity_step: 8.0,
            average_frames: 2,
            smooth_factor: 0.9,
            adjacent_sample_nums: 2,
            sample_mode: 1,
            round_formula: 1,
            sample_hybrid_weight: 0.5,
            fft_scale: 1.5,
            fft_cutoff: 0.25,
        });
        let mut input = AudioFrame::default();
        input.spectrum[0] = 1.0;
        input.spectrum[32] = 0.6;
        let out = proc.process(&input);
        assert_eq!(out.spectrum[0], 0.0, "bass cutoff must zero low bins");
        assert!(out.spectrum[31] > 0.0, "peak smoothing must spread to neighbor bins");
        assert!(out.spectrum[32] > 0.0);
    }
}
