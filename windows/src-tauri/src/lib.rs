mod engine;
mod platform;
mod recorder;

use engine::{Engine, Mode, RunConfig, StatePayload, EV_STATE};
use parking_lot::Mutex;
use recorder::RecordMode;
use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Listener, Manager, State, WebviewUrl, WebviewWindowBuilder};
use tauri_plugin_global_shortcut::{GlobalShortcutExt, Shortcut, ShortcutState};

const EV_PICKED: &str = "cadence://picked";
const EV_RECORDED: &str = "cadence://recorded";
const EV_HOTKEY: &str = "cadence://hotkey";

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Hotkeys {
    toggle: String,
    record: String,
}

impl Default for Hotkeys {
    fn default() -> Self {
        Self { toggle: "F6".into(), record: "F9".into() }
    }
}

struct AppState {
    engine: Engine,
    /// The config the UI last pushed. Hotkeys and buttons both run exactly this.
    config: Mutex<Option<RunConfig>>,
    hotkeys: Mutex<Hotkeys>,
    record_mode: Mutex<RecordMode>,
    /// Show the subtle on-screen glow while recording or running.
    overlay_enabled: std::sync::atomic::AtomicBool,
    /// Which overlay is up right now ("recording", "running"), if any.
    overlay_mode: Mutex<Option<String>>,
}

impl Default for AppState {
    fn default() -> Self {
        Self {
            engine: Engine::default(),
            config: Mutex::new(None),
            hotkeys: Mutex::new(Hotkeys::default()),
            record_mode: Mutex::new(RecordMode::default()),
            overlay_enabled: std::sync::atomic::AtomicBool::new(true),
            overlay_mode: Mutex::new(None),
        }
    }
}

// ---- screen overlay -------------------------------------------------------------------
// One click-through, never-focused, transparent window per monitor. Created when a
// recording or run starts and closed when it ends, so nothing sits over the screen idle.

const OVERLAY_PREFIX: &str = "overlay-";

fn set_overlay(app: &AppHandle, mode: Option<&str>) {
    let state = app.state::<AppState>();
    let mode = if state.overlay_enabled.load(std::sync::atomic::Ordering::Relaxed) { mode } else { None };
    {
        let mut cur = state.overlay_mode.lock();
        if cur.as_deref() == mode {
            return;
        }
        *cur = mode.map(String::from);
    }
    let app = app.clone();
    let mode = mode.map(String::from);
    let hk = state.hotkeys.lock().clone();
    // Window creation must not run on the event-loop thread (it can deadlock on Windows).
    std::thread::spawn(move || {
        let existing: Vec<_> = app.webview_windows().into_iter().filter(|(l, _)| l.starts_with(OVERLAY_PREFIX)).collect();
        let Some(mode) = mode else {
            for (_, w) in existing {
                let _ = w.close();
            }
            return;
        };
        if !existing.is_empty() {
            let _ = app.emit("cadence://overlay", &mode);
            return;
        }
        let monitors = app.available_monitors().unwrap_or_default();
        for (i, m) in monitors.iter().enumerate() {
            let url = format!("index.html#overlay?mode={mode}&toggle={}&record={}&primary={}", hk.toggle, hk.record, i == 0);
            let built = WebviewWindowBuilder::new(&app, format!("{OVERLAY_PREFIX}{i}"), WebviewUrl::App(url.into()))
                .title("Cadence overlay")
                .decorations(false)
                .transparent(true)
                .always_on_top(true)
                .skip_taskbar(true)
                .resizable(false)
                .shadow(false)
                .focused(false)
                .focusable(false)
                .visible(false)
                .build();
            let Ok(w) = built else { continue };
            let _ = w.set_position(*m.position());
            let _ = w.set_size(*m.size());
            let _ = w.set_ignore_cursor_events(true);
            let _ = w.show();
        }
        // A run may have ended while we were building.
        if app.state::<AppState>().overlay_mode.lock().is_none() {
            for (l, w) in app.webview_windows() {
                if l.starts_with(OVERLAY_PREFIX) {
                    let _ = w.close();
                }
            }
        }
    });
}

#[derive(Serialize, Clone)]
struct Picked {
    x: i32,
    y: i32,
    window: Option<platform::WindowInfo>,
}

fn emit_error(app: &AppHandle, message: String) {
    let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some("error"), message: Some(message) });
}

// ---- shared actions (used by buttons and hotkeys alike) -------------------------------

/// Start or stop the clicker/sequence with the latest pushed config.
fn run_toggle(app: &AppHandle) -> Result<(), String> {
    let state = app.state::<AppState>();
    if recorder::is_recording() {
        finish_recording(app);
        return Ok(());
    }
    if state.engine.is_running() {
        state.engine.stop();
        return Ok(());
    }
    let cfg = state.config.lock().clone().ok_or("Nothing to run yet.")?;
    if cfg.mode == Mode::Sequence && cfg.steps.is_empty() {
        return Err("Add at least one step first.".into());
    }
    state.engine.start(app.clone(), cfg)
}

fn begin_recording(app: &AppHandle, mode: RecordMode) -> Result<(), String> {
    let state = app.state::<AppState>();
    if state.engine.is_running() {
        return Err("Stop the clicker first.".into());
    }
    if recorder::is_recording() {
        return Err("Already recording.".into());
    }
    let hk = state.hotkeys.lock().clone();
    let ignore: Vec<u16> = [hk.toggle, hk.record].iter().filter_map(|k| platform::vk_from_name(k)).collect();
    *state.record_mode.lock() = mode;
    recorder::start(ignore)?;
    let _ = app.emit(EV_STATE, StatePayload { state: "recording", remaining_ms: 0, reason: None, message: None });
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.minimize();
    }
    let app2 = app.clone();
    std::thread::spawn(move || {
        while recorder::is_recording() {
            let _ = app2.emit("cadence://record-progress", recorder::event_count());
            std::thread::sleep(std::time::Duration::from_millis(150));
        }
    });
    Ok(())
}

/// Stop recording and merge the new steps into the current sequence. The merged result
/// is stored here first, so a hotkey pressed right after uses it even before the UI
/// has caught up.
fn finish_recording(app: &AppHandle) {
    if !recorder::is_recording() {
        return;
    }
    let ended = std::time::Instant::now();
    let events = recorder::stop();
    let new_steps = recorder::coalesce_typing(recorder::build_steps(&events, ended));
    let recorded_anchor = recorder::anchor_for(&events);
    let state = app.state::<AppState>();
    let mode = *state.record_mode.lock();
    let added = new_steps.len();

    let mut guard = state.config.lock();
    let (existing, existing_anchor) = match guard.as_ref() {
        Some(c) => (c.steps.clone(), c.anchor.clone()),
        None => (Vec::new(), None),
    };
    let shift = existing_anchor
        .as_ref()
        .and_then(|a| platform::find_window(&platform::list_windows(), &a.title, &a.process).map(|w| (w.rect.left - a.left, w.rect.top - a.top)))
        .unwrap_or((0, 0));
    let (steps, anchor) = if added == 0 {
        (existing, existing_anchor)
    } else {
        recorder::merge(&existing, existing_anchor.as_ref(), new_steps, recorded_anchor, mode, shift)
    };
    if let Some(cfg) = guard.as_mut() {
        cfg.steps = steps.clone();
        cfg.anchor = anchor.clone();
        cfg.mode = Mode::Sequence;
    }
    drop(guard);

    let _ = app.emit(EV_RECORDED, recorder::Recorded { steps, anchor, mode, added });
    let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some("recorded"), message: None });
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

fn focus_main(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
    }
}

// ---- commands ------------------------------------------------------------------------
// Sync commands run in order on the main thread, which keeps config pushes ordered.
// Anything that touches windows or waits runs async, off the main thread.

#[tauri::command]
fn set_config(state: State<AppState>, config: RunConfig) {
    *state.config.lock() = Some(config);
}

/// The Start/Stop button: same path as the hotkey, with the config sent along so the
/// run always matches what is on screen.
#[tauri::command]
async fn toggle_run(app: AppHandle, config: Option<RunConfig>) -> Result<(), String> {
    if let Some(c) = config {
        *app.state::<AppState>().config.lock() = Some(c);
    }
    run_toggle(&app)
}

#[tauri::command]
async fn stop(app: AppHandle) -> Result<(), String> {
    app.state::<AppState>().engine.stop();
    Ok(())
}

#[tauri::command]
async fn cursor_pos() -> Result<(i32, i32), String> {
    Ok(platform::cursor_pos())
}

#[tauri::command]
async fn list_windows() -> Result<Vec<platform::WindowInfo>, String> {
    let mut w = platform::list_windows();
    w.retain(|w| !w.title.starts_with("Cadence"));
    Ok(w)
}

#[tauri::command]
async fn start_recording(app: AppHandle, mode: RecordMode, config: Option<RunConfig>) -> Result<(), String> {
    if let Some(c) = config {
        *app.state::<AppState>().config.lock() = Some(c);
    }
    begin_recording(&app, mode)
}

#[tauri::command]
async fn stop_recording(app: AppHandle) -> Result<(), String> {
    finish_recording(&app);
    Ok(())
}

#[tauri::command]
async fn set_hotkeys(app: AppHandle, hotkeys: Hotkeys) -> Result<(), String> {
    let t: Shortcut = hotkeys.toggle.parse().map_err(|_| format!("Can't use {} as a hotkey.", hotkeys.toggle))?;
    let r: Shortcut = hotkeys.record.parse().map_err(|_| format!("Can't use {} as a hotkey.", hotkeys.record))?;
    if t == r {
        return Err("Start/stop and record need different keys.".into());
    }
    let gs = app.global_shortcut();
    let _ = gs.unregister_all();
    gs.register(t).map_err(|e| format!("{}: {e}", hotkeys.toggle))?;
    gs.register(r).map_err(|e| format!("{}: {e}", hotkeys.record))?;
    *app.state::<AppState>().hotkeys.lock() = hotkeys;
    Ok(())
}

#[tauri::command]
async fn set_overlay_enabled(app: AppHandle, enabled: bool) -> Result<(), String> {
    let state = app.state::<AppState>();
    state.overlay_enabled.store(enabled, std::sync::atomic::Ordering::Relaxed);
    if !enabled {
        set_overlay(&app, None);
    }
    Ok(())
}

#[tauri::command]
async fn open_picker(app: AppHandle) -> Result<(), String> {
    if let Some(w) = app.get_webview_window("picker") {
        let _ = w.set_focus();
        return Ok(());
    }
    let (x, y, w, h) = virtual_screen();
    let win = WebviewWindowBuilder::new(&app, "picker", WebviewUrl::App("index.html#picker".into()))
        .title("Cadence picker")
        .decorations(false)
        .transparent(true)
        .always_on_top(true)
        .skip_taskbar(true)
        .resizable(false)
        .shadow(false)
        .visible(false)
        .build()
        .map_err(|e| e.to_string())?;
    let _ = win.set_position(tauri::PhysicalPosition::new(x, y));
    let _ = win.set_size(tauri::PhysicalSize::new(w as u32, h as u32));
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.minimize();
    }
    let _ = win.show();
    let _ = win.set_focus();
    Ok(())
}

#[tauri::command]
async fn picker_done(app: AppHandle, cancelled: bool) -> Result<(), String> {
    let (x, y) = platform::cursor_pos();
    if let Some(p) = app.get_webview_window("picker") {
        let _ = p.close();
    }
    if !cancelled {
        // The overlay is closing; give Windows a moment so we see the window beneath.
        std::thread::sleep(std::time::Duration::from_millis(80));
        let window = platform::window_at(x, y);
        let _ = app.emit(EV_PICKED, Picked { x, y, window });
    }
    focus_main(&app);
    Ok(())
}

#[cfg(windows)]
fn virtual_screen() -> (i32, i32, i32, i32) {
    use windows_sys::Win32::UI::WindowsAndMessaging::*;
    unsafe {
        (
            GetSystemMetrics(SM_XVIRTUALSCREEN),
            GetSystemMetrics(SM_YVIRTUALSCREEN),
            GetSystemMetrics(SM_CXVIRTUALSCREEN),
            GetSystemMetrics(SM_CYVIRTUALSCREEN),
        )
    }
}

#[cfg(not(windows))]
fn virtual_screen() -> (i32, i32, i32, i32) {
    (0, 0, 1920, 1080)
}

fn on_hotkey(app: &AppHandle, shortcut: &Shortcut) {
    let state = app.state::<AppState>();
    let hk = state.hotkeys.lock().clone();
    let is = |s: &str| s.parse::<Shortcut>().map(|k| &k == shortcut).unwrap_or(false);
    if is(&hk.toggle) {
        if recorder::is_recording() {
            return;
        }
        if let Err(e) = run_toggle(app) {
            emit_error(app, e);
        }
        let _ = app.emit(EV_HOTKEY, "toggle");
    } else if is(&hk.record) {
        if recorder::is_recording() {
            finish_recording(app);
            return;
        }
        if state.engine.is_running() {
            return;
        }
        let has_steps = state.config.lock().as_ref().map(|c| !c.steps.is_empty()).unwrap_or(false);
        if has_steps {
            // Ask where the new recording should go.
            focus_main(app);
            let _ = app.emit(EV_HOTKEY, "record-ask");
        } else if let Err(e) = begin_recording(app, RecordMode::Replace) {
            emit_error(app, e);
        }
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    platform::init_timer();
    tauri::Builder::default()
        .plugin(
            tauri_plugin_global_shortcut::Builder::new()
                .with_handler(|app, shortcut, event| {
                    if event.state() == ShortcutState::Pressed {
                        on_hotkey(app, shortcut);
                    }
                })
                .build(),
        )
        .manage(AppState::default())
        .setup(|app| {
            // Drive the screen overlay from the engine's own state events.
            let handle = app.handle().clone();
            app.listen_any(EV_STATE, move |event| {
                let state = serde_json::from_str::<serde_json::Value>(event.payload())
                    .ok()
                    .and_then(|v| v.get("state").and_then(|s| s.as_str()).map(String::from));
                match state.as_deref() {
                    Some("recording") => set_overlay(&handle, Some("recording")),
                    Some("countdown") | Some("running") => set_overlay(&handle, Some("running")),
                    Some("idle") => set_overlay(&handle, None),
                    _ => {}
                }
            });
            let state = app.state::<AppState>();
            let hk = state.hotkeys.lock().clone();
            let gs = app.global_shortcut();
            for k in [hk.toggle, hk.record] {
                if let Ok(s) = k.parse::<Shortcut>() {
                    let _ = gs.register(s);
                }
            }
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            set_config,
            toggle_run,
            stop,
            cursor_pos,
            list_windows,
            start_recording,
            stop_recording,
            set_hotkeys,
            set_overlay_enabled,
            open_picker,
            picker_done
        ])
        .run(tauri::generate_context!())
        .expect("error while running Cadence");
}
