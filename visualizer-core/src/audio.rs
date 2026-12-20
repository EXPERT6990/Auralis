use std::f32::consts::PI;
use std::sync::Arc;

use rustfft::{Fft, FftPlanner, num_complex::Complex};

pub const SPECTRUM_BINS: usize = 64;
pub const FFT_SIZE: usize = 2048;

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

/// Applies attack/decay smoothing so audio visuals stay fluid and stable.
#[derive(Debug, Clone)]
pub struct AudioProcessor {
    smoothed: AudioFrame,
    pub attack: f32,
    pub decay: f32,
}

impl Default for AudioProcessor {
    fn default() -> Self {
        Self {
            smoothed: AudioFrame::default(),
            attack: 0.52,
            decay: 0.16,
        }
    }
}

impl AudioProcessor {
    pub fn process(&mut self, input: &AudioFrame) -> &AudioFrame {
        for i in 0..SPECTRUM_BINS {
            let target = input.spectrum[i].clamp(0.0, 1.0);
            let cur = self.smoothed.spectrum[i];
            let alpha = if target > cur { self.attack } else { self.decay };
            self.smoothed.spectrum[i] = cur + (target - cur) * alpha;
        }

        self.smoothed.bass = smooth_scalar(self.smoothed.bass, input.bass, self.attack, self.decay);
        self.smoothed.mid = smooth_scalar(self.smoothed.mid, input.mid, self.attack, self.decay);
        self.smoothed.treble =
            smooth_scalar(self.smoothed.treble, input.treble, self.attack, self.decay);
        self.smoothed.energy =
            smooth_scalar(self.smoothed.energy, input.energy, self.attack, self.decay);

        &self.smoothed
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
}
