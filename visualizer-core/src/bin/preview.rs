use std::sync::Arc;
use std::time::{Duration, Instant};

use auralis_visualizer_core::{
    AudioProcessor, LoopbackCapture, NcsParams, PresetId, VisualizerRenderer, demo_audio_frame,
};
use winit::application::ApplicationHandler;
use winit::dpi::LogicalSize;
use winit::event::WindowEvent;
use winit::event_loop::{ActiveEventLoop, ControlFlow, EventLoop};
use winit::keyboard::{KeyCode, PhysicalKey};
use winit::window::{Window, WindowId};

struct PreviewApp {
    window: Option<Arc<Window>>,
    renderer: Option<VisualizerRenderer>,
    capture: Option<LoopbackCapture>,
    use_live_audio: bool,
    preset: PresetId,
    params: NcsParams,
    audio: AudioProcessor,
    start: Instant,
    last_title_update: Instant,
    next_frame_at: Instant,
    last_preset_check: Instant,
    last_preset_mtime: Option<std::time::SystemTime>,
    watch_path: std::path::PathBuf,
    frame_count: u32,
    status_toast: Option<(String, Instant)>,
}

impl Default for PreviewApp {
    fn default() -> Self {
        let preset = PresetId::FluidEdge;
        let args: Vec<String> = std::env::args().collect();
        let custom_path = args
            .windows(2)
            .find(|w| w[0] == "--preset")
            .map(|w| std::path::PathBuf::from(&w[1]));
        let watch_path = custom_path
            .clone()
            .unwrap_or_else(NcsParams::default_preset_path);
        let should_load = custom_path.is_some() || args.iter().any(|a| a == "--load");
        let params = if should_load {
            NcsParams::load_json(&watch_path).unwrap_or_else(|e| {
                eprintln!("{e}; falling back to Fluid Edge");
                preset.to_params()
            })
        } else {
            preset.to_params()
        };
        let last_preset_mtime = std::fs::metadata(&watch_path).and_then(|m| m.modified()).ok();

        let capture = match LoopbackCapture::start_default() {
            Ok(cap) => {
                eprintln!("Auralis audio source: {}", cap.source_name());
                Some(cap)
            }
            Err(err) => {
                eprintln!("Audio loopback unavailable ({err}); using demo pulse");
                None
            }
        };
        let use_live_audio = capture.is_some();

        eprintln!(
            "Controls: [1] Fluid Edge [2] NCS Lite [3] Prism Ring [4] Fluid Sim | [Up/Down] Density | [Left/Right] Glow | [G] Grid | [R] Radial | [C] Palette | [M] Live/Demo | [S] Save JSON | [Esc] Quit"
        );

        Self {
            window: None,
            renderer: None,
            capture,
            use_live_audio,
            preset,
            params,
            audio: AudioProcessor::default(),
            start: Instant::now(),
            last_title_update: Instant::now(),
            next_frame_at: Instant::now(),
            last_preset_check: Instant::now(),
            last_preset_mtime,
            watch_path,
            frame_count: 0,
            status_toast: None,
        }
    }
}

impl PreviewApp {
    fn toast(&mut self, msg: impl Into<String>) {
        self.status_toast = Some((msg.into(), Instant::now()));
    }
}

impl ApplicationHandler for PreviewApp {
    fn resumed(&mut self, event_loop: &ActiveEventLoop) {
        if self.window.is_some() {
            return;
        }
        let attrs = Window::default_attributes()
            .with_title("Auralis Preview — Fluid Edge")
            .with_inner_size(LogicalSize::new(720.0, 720.0));
        let window = Arc::new(
            event_loop
                .create_window(attrs)
                .expect("failed to create preview window"),
        );
        let renderer = VisualizerRenderer::new(Arc::clone(&window), &self.params)
            .expect("failed to initialize wgpu renderer");
        self.window = Some(window);
        self.renderer = Some(renderer);
    }

    fn window_event(&mut self, event_loop: &ActiveEventLoop, _id: WindowId, event: WindowEvent) {
        match event {
            WindowEvent::CloseRequested => event_loop.exit(),
            WindowEvent::Resized(size) => {
                if let Some(renderer) = &mut self.renderer {
                    renderer.resize(size.width, size.height);
                }
            }
            WindowEvent::KeyboardInput { event, .. } if event.state.is_pressed() => {
                if let PhysicalKey::Code(code) = event.physical_key {
                    match code {
                        KeyCode::Escape => event_loop.exit(),
                        KeyCode::Digit1 => {
                            self.preset = PresetId::FluidEdge;
                            self.params = self.preset.to_params();
                            self.toast("Preset: Fluid Edge");
                        }
                        KeyCode::Digit2 => {
                            self.preset = PresetId::LowEndNcs;
                            self.params = self.preset.to_params();
                            self.toast("Preset: NCS Lite");
                        }
                        KeyCode::Digit3 => {
                            self.preset = PresetId::PrismRing;
                            self.params = self.preset.to_params();
                            self.toast("Preset: Prism Ring");
                        }
                        KeyCode::Digit4 => {
                            self.preset = PresetId::FluidSim;
                            self.params = self.preset.to_params();
                            self.toast("Preset: Fluid Sim");
                        }
                        KeyCode::ArrowUp => {
                            self.params.particle_density =
                                (self.params.particle_density + 0.1).min(2.0);
                        }
                        KeyCode::ArrowDown => {
                            self.params.particle_density =
                                (self.params.particle_density - 0.1).max(0.2);
                        }
                        KeyCode::ArrowRight => {
                            self.params.glow_intensity =
                                (self.params.glow_intensity + 0.1).min(2.5);
                        }
                        KeyCode::ArrowLeft => {
                            self.params.glow_intensity =
                                (self.params.glow_intensity - 0.1).max(0.0);
                        }
                        KeyCode::KeyG => {
                            self.params.grid_type = (self.params.grid_type + 1) % 2;
                            let label = if self.params.grid_type == 1 {
                                "Grid: Polar"
                            } else {
                                "Grid: Mesh"
                            };
                            self.toast(label);
                        }
                        KeyCode::KeyR => {
                            self.params.radial_displacement = !self.params.radial_displacement;
                            let label = if self.params.radial_displacement {
                                "Displace: Radial"
                            } else {
                                "Displace: XYZ"
                            };
                            self.toast(label);
                        }
                        KeyCode::KeyC => {
                            self.params.color_tracking = !self.params.color_tracking;
                            let label = if self.params.color_tracking {
                                "Palette Alt: ON"
                            } else {
                                "Palette Alt: OFF"
                            };
                            self.toast(label);
                        }
                        KeyCode::KeyM => {
                            if self.capture.is_some() {
                                self.use_live_audio = !self.use_live_audio;
                                let label = if self.use_live_audio {
                                    "Audio: LIVE"
                                } else {
                                    "Audio: DEMO"
                                };
                                self.toast(label);
                            } else {
                                self.toast("No loopback available");
                            }
                        }
                        KeyCode::KeyS => {
                            let path = self.watch_path.clone();
                            match self.params.save_json(&path) {
                                Ok(()) => {
                                    self.last_preset_mtime =
                                        std::fs::metadata(&path).and_then(|m| m.modified()).ok();
                                    eprintln!("Saved preset to {}", path.display());
                                    self.toast("Saved preset.json");
                                }
                                Err(err) => {
                                    eprintln!("{err}");
                                    self.toast("Save failed");
                                }
                            }
                        }
                        _ => {}
                    }
                }
            }
            WindowEvent::RedrawRequested => {
                // Hot-reload preset JSON whenever the Compose app updates it on disk.
                if self.last_preset_check.elapsed().as_secs_f32() >= 0.25 {
                    self.last_preset_check = Instant::now();
                    if let Ok(mtime) = std::fs::metadata(&self.watch_path).and_then(|m| m.modified())
                        && self.last_preset_mtime != Some(mtime)
                    {
                        self.last_preset_mtime = Some(mtime);
                        if let Ok(loaded) = NcsParams::load_json(&self.watch_path) {
                            self.params = loaded;
                            self.toast("Preset reloaded");
                        }
                    }
                }

                let t = self.start.elapsed().as_secs_f32();
                let raw_audio = if self.use_live_audio {
                    self.capture
                        .as_ref()
                        .map(|c| c.latest_frame())
                        .unwrap_or_else(|| demo_audio_frame(t))
                } else {
                    demo_audio_frame(t)
                };
                self.audio.configure(self.params.audio_dsp_config());
                let smooth_audio = self.audio.process(&raw_audio);

                if let Some(renderer) = &mut self.renderer {
                    if let Err(err) = renderer.render(&self.params, smooth_audio, t) {
                        eprintln!("Render error: {err}");
                    }
                    self.frame_count += 1;

                    let elapsed = self.last_title_update.elapsed().as_secs_f32();
                    if elapsed >= 0.4 {
                        let fps = self.frame_count as f32 / elapsed;
                        let (w, h) = renderer.size();
                        let side = self.params.grid_side(w, h);
                        let audio_tag = if self.use_live_audio { "LIVE" } else { "DEMO" };
                        let toast_suffix = match &self.status_toast {
                            Some((msg, at)) if at.elapsed().as_secs_f32() < 2.0 => {
                                format!(" | {msg}")
                            }
                            _ => String::new(),
                        };
                        if let Some(window) = &self.window {
                            let cap_label = if self.params.max_fps == 0 {
                                "max".to_string()
                            } else {
                                self.params.max_fps.to_string()
                            };
                            window.set_title(&format!(
                                "Auralis — {} | {} | {}x{} | glow {:.1} | {:.0}/{} FPS{}",
                                self.preset.display_name(),
                                audio_tag,
                                side,
                                side,
                                self.params.glow_intensity,
                                fps,
                                cap_label,
                                toast_suffix
                            ));
                        }
                        self.frame_count = 0;
                        self.last_title_update = Instant::now();
                    }
                }

                let fps_cap = self.params.max_fps;
                if fps_cap > 0 {
                    let frame_budget = Duration::from_secs_f64(1.0 / fps_cap as f64);
                    let now = Instant::now();
                    self.next_frame_at = if self.next_frame_at + frame_budget > now {
                        self.next_frame_at + frame_budget
                    } else {
                        now + frame_budget
                    };
                    event_loop.set_control_flow(ControlFlow::WaitUntil(self.next_frame_at));
                } else {
                    self.next_frame_at = Instant::now();
                    event_loop.set_control_flow(ControlFlow::Poll);
                    if let Some(window) = &self.window {
                        window.request_redraw();
                    }
                }
            }
            _ => {}
        }
    }

    fn about_to_wait(&mut self, event_loop: &ActiveEventLoop) {
        if self.params.max_fps == 0 {
            if let Some(window) = &self.window {
                window.request_redraw();
            }
            return;
        }
        let now = Instant::now();
        if now >= self.next_frame_at {
            if let Some(window) = &self.window {
                window.request_redraw();
            }
        } else {
            event_loop.set_control_flow(ControlFlow::WaitUntil(self.next_frame_at));
        }
    }
}

fn main() {
    let event_loop = EventLoop::new().expect("failed to create event loop");
    event_loop.set_control_flow(ControlFlow::WaitUntil(Instant::now()));
    let mut app = PreviewApp::default();
    event_loop.run_app(&mut app).expect("event loop failed");
}
