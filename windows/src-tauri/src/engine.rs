//! The click engine: runs a config on a dedicated thread with precise timing.

use crate::platform::{self, Button};
use rand::Rng;
use serde::{Deserialize, Serialize};
use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tauri::{AppHandle, Emitter};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Mode {
    Clicker,
    Sequence,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum ClickType {
    Single,
    Double,
    Hold,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "lowercase")]
pub enum Target {
    Cursor,
    Point { x: i32, y: i32 },
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "lowercase")]
pub enum StopRule {
    Never,
    Count { n: u64 },
    Time { ms: u64 },
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "lowercase", rename_all_fields = "camelCase")]
pub enum Step {
    Click { x: i32, y: i32, button: Button, count: u8, hold_ms: u32, delay_ms: u32 },
    Wait { ms: u32 },
    Key { combo: String, delay_ms: u32 },
    Text { text: String, delay_ms: u32 },
}

/// Points in a sequence were captured while `title` sat at (left, top). At run time the
/// window is found again and every point is shifted by how far it moved.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Anchor {
    pub title: String,
    pub left: i32,
    pub top: i32,
    /// Program that owns the window (e.g. "chrome.exe"), used when the title changes.
    #[serde(default)]
    pub process: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunConfig {
    pub mode: Mode,
    pub interval_ms: f64,
    pub button: Button,
    pub click_type: ClickType,
    pub hold_ms: u32,
    pub target: Target,
    /// Timing variation as a fraction of each delay: 0.2 = up to ±20 %.
    #[serde(default)]
    pub timing_jitter: f64,
    /// Position drift radius in pixels.
    #[serde(default)]
    pub drift_px: f64,
    pub stop: StopRule,
    pub countdown_ms: u64,
    #[serde(default)]
    pub steps: Vec<Step>,
    #[serde(default)]
    pub anchor: Option<Anchor>,
    /// Shift points by how far the anchor window has moved.
    #[serde(default)]
    pub use_anchor: bool,
    #[serde(default = "yes")]
    pub failsafe: bool,
}

fn yes() -> bool {
    true
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StatePayload {
    pub state: &'static str,
    pub remaining_ms: u64,
    pub reason: Option<&'static str>,
    pub message: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TickPayload {
    pub clicks: u64,
    pub cycles: u64,
    pub elapsed_ms: u64,
    pub cps: f64,
    pub step: Option<usize>,
}

pub const EV_STATE: &str = "cadence://state";
pub const EV_TICK: &str = "cadence://tick";

#[derive(Default)]
pub struct Engine {
    running: Arc<AtomicBool>,
    stop: Arc<AtomicBool>,
}

// ---- pure helpers (unit-tested) -------------------------------------------------------

/// Delay with timing variation: up to ±`jitter` × delay, triangular distribution so most
/// delays land near the target.
pub fn jittered_interval(base_ms: f64, jitter: f64, rng: &mut impl Rng) -> f64 {
    let j = jitter.clamp(0.0, 0.9);
    if j == 0.0 || base_ms <= 0.0 {
        return base_ms.max(1.0);
    }
    let spread = base_ms * j;
    let r = (rng.gen::<f64>() + rng.gen::<f64>()) - 1.0; // triangular in [-1, 1]
    (base_ms + r * spread).max(1.0)
}

/// Random offset inside a circle of radius `drift_px`.
pub fn jittered_point(x: i32, y: i32, drift_px: f64, rng: &mut impl Rng) -> (i32, i32) {
    let radius = drift_px.clamp(0.0, 200.0);
    if radius < 0.5 {
        return (x, y);
    }
    let a = rng.gen::<f64>() * std::f64::consts::TAU;
    let d = rng.gen::<f64>().sqrt() * radius;
    (x + (a.cos() * d).round() as i32, y + (a.sin() * d).round() as i32)
}

/// The failsafe corner is the top-left pixel area of the main display: (0, 0) to (1, 1).
/// Screens to the left of or above the main one have negative coordinates and must not
/// count as the corner, and a spot Cadence just moved to is never the user's signal.
pub fn in_failsafe_corner(cursor: (i32, i32), placed: Option<(i32, i32)>) -> bool {
    let (x, y) = cursor;
    let in_corner = (0..=1).contains(&x) && (0..=1).contains(&y);
    if !in_corner {
        return false;
    }
    match placed {
        Some((px, py)) => (px - x).abs() > 1 || (py - y).abs() > 1,
        None => true,
    }
}

pub fn should_stop(rule: &StopRule, count: u64, elapsed: Duration) -> bool {
    match rule {
        StopRule::Never => false,
        StopRule::Count { n } => *n > 0 && count >= *n,
        StopRule::Time { ms } => *ms > 0 && elapsed.as_millis() as u64 >= *ms,
    }
}

/// Parse "Ctrl+Shift+S" into virtual-key codes.
pub fn parse_combo(combo: &str) -> Result<Vec<u16>, String> {
    combo
        .split('+')
        .filter(|p| !p.trim().is_empty())
        .map(|p| platform::vk_from_name(p).ok_or_else(|| format!("Unknown key: {}", p.trim())))
        .collect()
}

// ---- runner ---------------------------------------------------------------------------

struct Ctx {
    app: AppHandle,
    stop: Arc<AtomicBool>,
    cfg: RunConfig,
    started: Instant,
    clicks: u64,
    cycles: u64,
    recent: VecDeque<Instant>,
    last_tick: Instant,
    step: Option<usize>,
    offset: (i32, i32),
    /// Where Cadence itself last put the cursor. The failsafe ignores this spot, so a step
    /// that targets the corner never stops its own run.
    placed: Option<(i32, i32)>,
}

enum Exit {
    Done,
    Stopped,
    Failsafe,
    Error(String),
}

impl Ctx {
    fn stopped(&self) -> bool {
        self.stop.load(Ordering::Relaxed)
    }

    fn failsafe_hit(&self) -> bool {
        self.cfg.failsafe && in_failsafe_corner(platform::cursor_pos(), self.placed)
    }

    fn move_to(&mut self, x: i32, y: i32) {
        platform::move_to(x, y);
        self.placed = Some((x, y));
    }

    /// Sleep until `deadline`, staying responsive to stop and failsafe. Sleeps coarsely,
    /// then spins for the last ~2 ms for accurate short intervals.
    fn wait_until(&mut self, deadline: Instant) -> Result<(), Exit> {
        loop {
            if self.stopped() {
                return Err(Exit::Stopped);
            }
            if self.failsafe_hit() {
                return Err(Exit::Failsafe);
            }
            self.maybe_tick();
            let now = Instant::now();
            if now >= deadline {
                return Ok(());
            }
            let left = deadline - now;
            if left > Duration::from_millis(3) {
                std::thread::sleep((left - Duration::from_millis(2)).min(Duration::from_millis(15)));
            } else {
                std::hint::spin_loop();
                std::thread::yield_now();
            }
        }
    }

    fn wait_ms(&mut self, ms: f64) -> Result<(), Exit> {
        let d = Instant::now() + Duration::from_micros((ms * 1000.0) as u64);
        self.wait_until(d)
    }

    fn record_click(&mut self) {
        let now = Instant::now();
        self.clicks += 1;
        self.recent.push_back(now);
        while let Some(&f) = self.recent.front() {
            if now.duration_since(f) > Duration::from_secs(1) {
                self.recent.pop_front();
            } else {
                break;
            }
        }
    }

    fn cps(&self) -> f64 {
        let el = self.started.elapsed().as_secs_f64();
        let n = self.recent.len() as f64;
        if el < 1.0 {
            if el > 0.05 { n / el } else { 0.0 }
        } else {
            n
        }
    }

    fn maybe_tick(&mut self) {
        if self.last_tick.elapsed() >= Duration::from_millis(50) {
            self.tick();
        }
    }

    fn tick(&mut self) {
        self.last_tick = Instant::now();
        let _ = self.app.emit(
            EV_TICK,
            TickPayload {
                clicks: self.clicks,
                cycles: self.cycles,
                elapsed_ms: self.started.elapsed().as_millis() as u64,
                cps: (self.cps() * 10.0).round() / 10.0,
                step: self.step,
            },
        );
    }

    fn press(&mut self, button: Button, kind: ClickType, hold_ms: u32) -> Result<(), Exit> {
        match kind {
            ClickType::Single => {
                platform::mouse_down(button);
                platform::mouse_up(button);
            }
            ClickType::Double => {
                platform::mouse_down(button);
                platform::mouse_up(button);
                std::thread::sleep(Duration::from_millis(30));
                platform::mouse_down(button);
                platform::mouse_up(button);
            }
            ClickType::Hold => {
                platform::mouse_down(button);
                let r = self.wait_ms(hold_ms.max(1) as f64);
                platform::mouse_up(button);
                r?;
            }
        }
        self.record_click();
        Ok(())
    }

    fn run_clicker(&mut self) -> Result<(), Exit> {
        let mut rng = rand::thread_rng();
        let mut next = Instant::now();
        loop {
            if should_stop(&self.cfg.stop, self.clicks, self.started.elapsed()) {
                return Err(Exit::Done);
            }
            if let Target::Point { x, y } = self.cfg.target {
                let (jx, jy) = jittered_point(x, y, self.cfg.drift_px, &mut rng);
                self.move_to(jx, jy);
            }
            self.press(self.cfg.button, self.cfg.click_type, self.cfg.hold_ms)?;
            let gap = jittered_interval(self.cfg.interval_ms, self.cfg.timing_jitter, &mut rng);
            next += Duration::from_micros((gap * 1000.0) as u64);
            // If we fell behind (e.g. long hold), don't burst to catch up.
            let now = Instant::now();
            if next < now {
                next = now;
            }
            self.wait_until(next)?;
        }
    }

    fn run_sequence(&mut self) -> Result<(), Exit> {
        if self.cfg.steps.is_empty() {
            return Err(Exit::Error("The sequence has no steps.".into()));
        }
        if let (true, Some(anchor)) = (self.cfg.use_anchor, self.cfg.anchor.clone()) {
            let found = platform::find_window(&platform::list_windows(), &anchor.title, &anchor.process);
            match found {
                Some(w) => self.offset = (w.rect.left - anchor.left, w.rect.top - anchor.top),
                None => return Err(Exit::Error(format!("Window not found: {}", anchor.title))),
            }
        }
        let mut rng = rand::thread_rng();
        let steps = self.cfg.steps.clone();
        loop {
            if should_stop(&self.cfg.stop, self.cycles, self.started.elapsed()) {
                return Err(Exit::Done);
            }
            for (i, step) in steps.iter().enumerate() {
                self.step = Some(i);
                match step {
                    Step::Click { x, y, button, count, hold_ms, delay_ms } => {
                        let (jx, jy) = jittered_point(x + self.offset.0, y + self.offset.1, self.cfg.drift_px, &mut rng);
                        self.move_to(jx, jy);
                        std::thread::sleep(Duration::from_millis(8));
                        if *hold_ms > 0 {
                            self.press(*button, ClickType::Hold, *hold_ms)?;
                        } else if *count >= 2 {
                            self.press(*button, ClickType::Double, 0)?;
                        } else {
                            self.press(*button, ClickType::Single, 0)?;
                        }
                        self.wait_ms(jittered_interval(*delay_ms as f64, self.cfg.timing_jitter, &mut rng))?;
                    }
                    Step::Wait { ms } => {
                        self.wait_ms(jittered_interval(*ms as f64, self.cfg.timing_jitter, &mut rng))?;
                    }
                    Step::Key { combo, delay_ms } => {
                        let vks = parse_combo(combo).map_err(Exit::Error)?;
                        platform::key_combo(&vks);
                        self.wait_ms(jittered_interval(*delay_ms as f64, self.cfg.timing_jitter, &mut rng))?;
                    }
                    Step::Text { text, delay_ms } => {
                        platform::type_text(text);
                        self.wait_ms(jittered_interval(*delay_ms as f64, self.cfg.timing_jitter, &mut rng))?;
                    }
                }
            }
            self.cycles += 1;
            // Never spin a zero-delay sequence flat out.
            self.wait_ms(1.0)?;
        }
    }
}

impl Engine {
    pub fn is_running(&self) -> bool {
        self.running.load(Ordering::SeqCst)
    }

    pub fn stop(&self) {
        self.stop.store(true, Ordering::SeqCst);
    }

    pub fn start(&self, app: AppHandle, cfg: RunConfig) -> Result<(), String> {
        if self.running.swap(true, Ordering::SeqCst) {
            return Err("Already running.".into());
        }
        if cfg.mode == Mode::Clicker && cfg.interval_ms < 1.0 {
            self.running.store(false, Ordering::SeqCst);
            return Err("Interval must be at least 1 ms.".into());
        }
        self.stop.store(false, Ordering::SeqCst);
        let running = self.running.clone();
        let stop = self.stop.clone();
        std::thread::Builder::new()
            .name("cadence-engine".into())
            .spawn(move || {
                let exit = run(app.clone(), stop, cfg);
                running.store(false, Ordering::SeqCst);
                let (reason, message) = match exit {
                    Exit::Done => ("done", None),
                    Exit::Stopped => ("stopped", None),
                    Exit::Failsafe => ("failsafe", Some("Stopped: mouse moved to the top-left corner.".to_string())),
                    Exit::Error(m) => ("error", Some(m)),
                };
                let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some(reason), message });
            })
            .map_err(|e| e.to_string())?;
        Ok(())
    }
}

fn run(app: AppHandle, stop: Arc<AtomicBool>, cfg: RunConfig) -> Exit {
    // Countdown
    let start_at = Instant::now() + Duration::from_millis(cfg.countdown_ms);
    while Instant::now() < start_at {
        if stop.load(Ordering::Relaxed) {
            return Exit::Stopped;
        }
        let left = start_at.saturating_duration_since(Instant::now()).as_millis() as u64;
        let _ = app.emit(EV_STATE, StatePayload { state: "countdown", remaining_ms: left, reason: None, message: None });
        std::thread::sleep(Duration::from_millis(50));
    }
    let _ = app.emit(EV_STATE, StatePayload { state: "running", remaining_ms: 0, reason: None, message: None });

    let now = Instant::now();
    let mut ctx = Ctx {
        app,
        stop,
        cfg,
        started: now,
        clicks: 0,
        cycles: 0,
        recent: VecDeque::new(),
        last_tick: now,
        step: None,
        offset: (0, 0),
        placed: None,
    };
    let result = match ctx.cfg.mode {
        Mode::Clicker => ctx.run_clicker(),
        Mode::Sequence => ctx.run_sequence(),
    };
    ctx.step = None;
    ctx.tick();
    match result {
        Ok(()) => Exit::Done,
        Err(e) => e,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use rand::SeedableRng;

    #[test]
    fn interval_without_humanize_is_exact() {
        let mut r = rand::rngs::StdRng::seed_from_u64(1);
        assert_eq!(jittered_interval(100.0, 0.0, &mut r), 100.0);
        assert_eq!(jittered_point(10, 20, 0.0, &mut r), (10, 20));
    }

    #[test]
    fn interval_jitter_stays_in_band() {
        let mut r = rand::rngs::StdRng::seed_from_u64(7);
        let mut sum = 0.0;
        for _ in 0..10_000 {
            let v = jittered_interval(100.0, 0.4, &mut r);
            assert!((60.0..=140.0).contains(&v), "{v}");
            sum += v;
        }
        let mean = sum / 10_000.0;
        assert!((mean - 100.0).abs() < 1.5, "mean {mean}");
    }

    #[test]
    fn point_jitter_within_radius() {
        let mut r = rand::rngs::StdRng::seed_from_u64(3);
        for _ in 0..5_000 {
            let (x, y) = jittered_point(500, 500, 6.0, &mut r);
            let d = (((x - 500).pow(2) + (y - 500).pow(2)) as f64).sqrt();
            assert!(d <= 7.0, "{d}");
        }
        assert_eq!(jittered_point(10, 20, 0.0, &mut r), (10, 20));
    }

    #[test]
    fn failsafe_only_fires_in_the_main_screen_corner() {
        // Monitors left of / above the main one have negative coordinates: not the corner.
        assert!(!in_failsafe_corner((-1609, -314), None));
        assert!(!in_failsafe_corner((-5, 0), None));
        assert!(!in_failsafe_corner((0, -3), None));
        assert!(in_failsafe_corner((0, 0), None));
        assert!(in_failsafe_corner((1, 1), Some((-1609, -314))));
        // Cadence moved there itself for a step: ignore.
        assert!(!in_failsafe_corner((0, 0), Some((0, 0))));
        assert!(!in_failsafe_corner((300, 2), None));
    }

    #[test]
    fn stop_rules() {
        assert!(!should_stop(&StopRule::Never, 1_000_000, Duration::from_secs(9999)));
        assert!(should_stop(&StopRule::Count { n: 10 }, 10, Duration::ZERO));
        assert!(!should_stop(&StopRule::Count { n: 10 }, 9, Duration::ZERO));
        assert!(!should_stop(&StopRule::Count { n: 0 }, 99, Duration::ZERO));
        assert!(should_stop(&StopRule::Time { ms: 500 }, 0, Duration::from_millis(500)));
        assert!(!should_stop(&StopRule::Time { ms: 500 }, 0, Duration::from_millis(499)));
    }

    #[test]
    fn combos_parse() {
        assert_eq!(parse_combo("Ctrl+C").unwrap(), vec![0x11, 0x43]);
        assert_eq!(parse_combo("enter").unwrap(), vec![0x0D]);
        assert!(parse_combo("Ctrl+Nope").is_err());
    }

    #[test]
    fn config_json_shape() {
        let json = r#"{"mode":"sequence","intervalMs":100,"button":"left","clickType":"single","holdMs":0,
          "target":{"kind":"point","x":5,"y":6},"timingJitter":0.3,"driftPx":4,"useAnchor":true,"stop":{"kind":"count","n":3},"countdownMs":0,
          "steps":[{"kind":"click","x":1,"y":2,"button":"right","count":2,"holdMs":0,"delayMs":50},
                   {"kind":"wait","ms":20},{"kind":"key","combo":"Ctrl+V","delayMs":0},{"kind":"text","text":"hi","delayMs":0}],
          "anchor":{"title":"Notepad","left":10,"top":20}}"#;
        let cfg: RunConfig = serde_json::from_str(json).unwrap();
        assert_eq!(cfg.steps.len(), 4);
        assert!(cfg.failsafe);
        assert!(cfg.use_anchor);
        assert_eq!(cfg.drift_px, 4.0);
        assert_eq!(cfg.anchor.unwrap().process, "");
    }
}
