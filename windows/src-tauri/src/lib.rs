mod engine;
mod platform;
mod recorder;

use engine::{Engine, RunConfig, StatePayload, EV_STATE};
use parking_lot::Mutex;
use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager, State, WebviewUrl, WebviewWindowBuilder};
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

#[derive(Default)]
struct AppState {
    engine: Engine,
    config: Mutex<Option<RunConfig>>,
    hotkeys: Mutex<Hotkeys>,
}

#[derive(Serialize, Clone)]
struct Picked {
    x: i32,
    y: i32,
    window: Option<platform::WindowInfo>,
}

// ---- commands ------------------------------------------------------------------------

#[tauri::command]
fn set_config(state: State<AppState>, config: RunConfig) {
    *state.config.lock() = Some(config);
}

#[tauri::command]
fn start(app: AppHandle, state: State<AppState>, config: Option<RunConfig>) -> Result<(), String> {
    if recorder::is_recording() {
        return Err("Stop recording first.".into());
    }
    let cfg = match config {
        Some(c) => {
            *state.config.lock() = Some(c.clone());
            c
        }
        None => state.config.lock().clone().ok_or("Nothing to run yet.")?,
    };
    state.engine.start(app, cfg)
}

#[tauri::command]
fn stop(state: State<AppState>) {
    state.engine.stop();
}

#[tauri::command]
fn is_running(state: State<AppState>) -> bool {
    state.engine.is_running()
}

#[tauri::command]
fn cursor_pos() -> (i32, i32) {
    platform::cursor_pos()
}

#[tauri::command]
fn list_windows() -> Vec<platform::WindowInfo> {
    let mut w = platform::list_windows();
    w.retain(|w| w.title != "Cadence" && w.title != "Cadence picker");
    w
}

#[tauri::command]
fn start_recording(app: AppHandle, state: State<AppState>) -> Result<(), String> {
    if state.engine.is_running() {
        return Err("Stop the clicker first.".into());
    }
    let hk = state.hotkeys.lock().clone();
    let ignore: Vec<u16> = [hk.toggle, hk.record].iter().filter_map(|k| platform::vk_from_name(k)).collect();
    recorder::start(ignore)?;
    let _ = app.emit(EV_STATE, StatePayload { state: "recording", remaining_ms: 0, reason: None, message: None });
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.minimize();
    }
    // Progress ticker while recording.
    let app2 = app.clone();
    std::thread::spawn(move || {
        while recorder::is_recording() {
            let _ = app2.emit("cadence://record-progress", recorder::event_count());
            std::thread::sleep(std::time::Duration::from_millis(150));
        }
    });
    Ok(())
}

#[tauri::command]
fn stop_recording(app: AppHandle) -> Result<(), String> {
    finish_recording(&app);
    Ok(())
}

fn finish_recording(app: &AppHandle) {
    if !recorder::is_recording() {
        return;
    }
    let ended = std::time::Instant::now();
    let events = recorder::stop();
    // Drop the final click if it landed on Cadence itself (the user clicking Stop).
    let steps = recorder::build_steps(&events, ended);
    let anchor = recorder::anchor_for(&events);
    let _ = app.emit(EV_RECORDED, recorder::Recorded { steps, anchor });
    let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some("recorded"), message: None });
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

#[tauri::command]
fn set_hotkeys(app: AppHandle, state: State<AppState>, hotkeys: Hotkeys) -> Result<(), String> {
    let t: Shortcut = hotkeys.toggle.parse().map_err(|_| format!("Can't use {} as a hotkey.", hotkeys.toggle))?;
    let r: Shortcut = hotkeys.record.parse().map_err(|_| format!("Can't use {} as a hotkey.", hotkeys.record))?;
    if t == r {
        return Err("Start/stop and record need different keys.".into());
    }
    let gs = app.global_shortcut();
    let _ = gs.unregister_all();
    gs.register(t).map_err(|e| format!("{}: {e}", hotkeys.toggle))?;
    gs.register(r).map_err(|e| format!("{}: {e}", hotkeys.record))?;
    *state.hotkeys.lock() = hotkeys;
    Ok(())
}

#[tauri::command]
fn open_picker(app: AppHandle) -> Result<(), String> {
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
fn picker_done(app: AppHandle, cancelled: bool) {
    let (x, y) = platform::cursor_pos();
    if let Some(p) = app.get_webview_window("picker") {
        let _ = p.close();
    }
    if !cancelled {
        // Look through our own overlay: it is closed now, so ask for the window under the point.
        std::thread::sleep(std::time::Duration::from_millis(60));
        let window = platform::window_at(x, y);
        let _ = app.emit(EV_PICKED, Picked { x, y, window });
    }
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.unminimize();
        let _ = main.set_focus();
    }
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
        if state.engine.is_running() {
            state.engine.stop();
        } else if let Some(cfg) = state.config.lock().clone() {
            if let Err(e) = state.engine.start(app.clone(), cfg) {
                let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some("error"), message: Some(e) });
            }
        }
        let _ = app.emit(EV_HOTKEY, "toggle");
    } else if is(&hk.record) {
        if recorder::is_recording() {
            finish_recording(app);
        } else if !state.engine.is_running() {
            let _ = app.emit(EV_HOTKEY, "record");
            let r = start_recording(app.clone(), app.state::<AppState>());
            if let Err(e) = r {
                let _ = app.emit(EV_STATE, StatePayload { state: "idle", remaining_ms: 0, reason: Some("error"), message: Some(e) });
            }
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
            start,
            stop,
            is_running,
            cursor_pos,
            list_windows,
            start_recording,
            stop_recording,
            set_hotkeys,
            open_picker,
            picker_done
        ])
        .run(tauri::generate_context!())
        .expect("error while running Cadence");
}
