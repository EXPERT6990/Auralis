use std::sync::{Arc, Mutex};

use crate::audio::AudioFrame;

/// Cross-platform handle to live system audio loopback feeding `AudioFrame`.
///
/// - Linux: PipeWire / PulseAudio monitor via `parec -d @DEFAULT_MONITOR@`
/// - Windows (Phase 2b): WASAPI loopback
/// - Android (Phase 3): PCM fed via JNI from `AudioPlaybackCapture` / `Visualizer`
pub struct LoopbackCapture {
    latest: Arc<Mutex<AudioFrame>>,
    source_name: String,
    #[cfg(target_os = "linux")]
    child: Option<std::process::Child>,
    #[cfg(target_os = "linux")]
    _thread: Option<std::thread::JoinHandle<()>>,
}

impl LoopbackCapture {
    pub fn start_default() -> Result<Self, String> {
        #[cfg(target_os = "linux")]
        {
            Self::start_linux_monitor()
        }
        #[cfg(not(target_os = "linux"))]
        {
            Err("Live loopback capture is not implemented for this OS yet".to_string())
        }
    }

    pub fn latest_frame(&self) -> AudioFrame {
        self.latest
            .lock()
            .map(|guard| guard.clone())
            .unwrap_or_default()
    }

    pub fn source_name(&self) -> &str {
        &self.source_name
    }

    #[cfg(target_os = "linux")]
    fn start_linux_monitor() -> Result<Self, String> {
        use std::io::Read;
        use std::process::{Command, Stdio};

        use crate::audio::{FFT_SIZE, FftAnalyzer};

        const SAMPLE_RATE: u32 = 44_100;
        const CHUNK_SAMPLES: usize = 512;

        // Resolve human-friendly sink name if pactl is available; otherwise show @DEFAULT_MONITOR@.
        let source_name = Command::new("pactl")
            .args(["get-default-sink"])
            .output()
            .ok()
            .filter(|o| o.status.success())
            .map(|o| format!("{}.monitor", String::from_utf8_lossy(&o.stdout).trim()))
            .filter(|s| s != ".monitor")
            .unwrap_or_else(|| "@DEFAULT_MONITOR@".to_string());

        let mut child = Command::new("parec")
            .args([
                "--format=float32le",
                &format!("--rate={SAMPLE_RATE}"),
                "--channels=1",
                "--latency-msec=16",
                "-d",
                "@DEFAULT_MONITOR@",
            ])
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .map_err(|e| format!("Failed to launch parec for PipeWire/PulseAudio monitor: {e}"))?;

        let mut stdout = child
            .stdout
            .take()
            .ok_or_else(|| "Failed to attach to parec stdout".to_string())?;

        let latest = Arc::new(Mutex::new(AudioFrame::default()));
        let latest_bg = Arc::clone(&latest);

        let thread = std::thread::Builder::new()
            .name("auralis-audio-fft".to_string())
            .spawn(move || {
                let mut analyzer = FftAnalyzer::new(SAMPLE_RATE);
                let mut ring = vec![0.0_f32; FFT_SIZE];
                let mut raw = vec![0_u8; CHUNK_SAMPLES * 4];

                while stdout.read_exact(&mut raw).is_ok() {
                    ring.rotate_left(CHUNK_SAMPLES);
                    let tail = &mut ring[FFT_SIZE - CHUNK_SAMPLES..];
                    for (dst, chunk) in tail.iter_mut().zip(raw.chunks_exact(4)) {
                        *dst = f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
                    }

                    let frame = analyzer.analyze(&ring);
                    if let Ok(mut guard) = latest_bg.lock() {
                        *guard = frame;
                    }
                }
            })
            .map_err(|e| format!("Failed to spawn audio FFT thread: {e}"))?;

        Ok(Self {
            latest,
            source_name,
            child: Some(child),
            _thread: Some(thread),
        })
    }
}

impl Drop for LoopbackCapture {
    fn drop(&mut self) {
        #[cfg(target_os = "linux")]
        if let Some(mut child) = self.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
    }
}
