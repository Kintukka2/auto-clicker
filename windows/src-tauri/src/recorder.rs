//! Records real mouse clicks and key presses into editable sequence steps.
//! Uses low-level hooks on Windows; a short simulated recording elsewhere.

use crate::engine::{Anchor, Step};
use crate::platform::{self, Button};
use serde::Serialize;
use std::time::Instant;

#[derive(Debug, Clone)]
pub enum RawEvent {
    Down { button: Button, x: i32, y: i32, t: Instant },
    Up { button: Button, t: Instant },
    Key { combo: String, t: Instant },
}

#[derive(Debug, Clone, Serialize)]
pub struct Recorded {
    pub steps: Vec<Step>,
    pub anchor: Option<Anchor>,
}

/// Turn raw hook events into steps. Each step's delay is the gap before the next event,
/// so playback reproduces the original rhythm. Close down/up pairs at the same spot become
/// double-clicks; long presses become holds.
pub fn build_steps(events: &[RawEvent], ended: Instant) -> Vec<Step> {
    struct Pending {
        button: Button,
        x: i32,
        y: i32,
        down: Instant,
        up: Option<Instant>,
        count: u8,
    }
    enum Item {
        Click(Pending),
        Key(String, Instant),
    }
    let mut items: Vec<Item> = Vec::new();
    for ev in events {
        match ev {
            RawEvent::Down { button, x, y, t } => {
                if let Some(Item::Click(p)) = items.last_mut() {
                    let close = (p.x - x).abs() <= 4 && (p.y - y).abs() <= 4;
                    if p.button == *button && close && p.count == 1 && t.duration_since(p.down).as_millis() < 350 {
                        p.count = 2;
                        continue;
                    }
                }
                items.push(Item::Click(Pending { button: *button, x: *x, y: *y, down: *t, up: None, count: 1 }));
            }
            RawEvent::Up { button, t } => {
                if let Some(Item::Click(p)) = items.iter_mut().rev().find(|i| matches!(i, Item::Click(p) if p.button == *button && p.up.is_none())) {
                    p.up = Some(*t);
                }
            }
            RawEvent::Key { combo, t } => items.push(Item::Key(combo.clone(), *t)),
        }
    }
    let starts: Vec<Instant> = items
        .iter()
        .map(|i| match i {
            Item::Click(p) => p.down,
            Item::Key(_, t) => *t,
        })
        .collect();
    items
        .into_iter()
        .enumerate()
        .map(|(i, item)| {
            let next = starts.get(i + 1).copied().unwrap_or(ended);
            let gap = |from: Instant| next.saturating_duration_since(from).as_millis().min(600_000) as u32;
            match item {
                Item::Click(p) => {
                    let held = p.up.map(|u| u.duration_since(p.down).as_millis() as u32).unwrap_or(0);
                    let hold_ms = if p.count == 1 && held >= 300 { held } else { 0 };
                    let end = if hold_ms > 0 { p.up.unwrap_or(p.down) } else { p.down };
                    Step::Click { x: p.x, y: p.y, button: p.button, count: p.count, hold_ms, delay_ms: gap(end) }
                }
                Item::Key(combo, t) => Step::Key { combo, delay_ms: gap(t) },
            }
        })
        .collect()
}

pub fn anchor_for(events: &[RawEvent]) -> Option<Anchor> {
    events.iter().find_map(|e| match e {
        RawEvent::Down { x, y, .. } => platform::window_at(*x, *y)
            .filter(|w| !w.title.trim().is_empty())
            .map(|w| Anchor { title: w.title, left: w.rect.left, top: w.rect.top }),
        _ => None,
    })
}

#[cfg(windows)]
mod imp {
    use super::*;
    use parking_lot::Mutex;
    use std::sync::atomic::{AtomicU32, Ordering};
    use windows_sys::Win32::Foundation::{LPARAM, LRESULT, WPARAM};
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    use windows_sys::Win32::System::Threading::GetCurrentThreadId;
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::GetAsyncKeyState;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    static EVENTS: Mutex<Vec<RawEvent>> = Mutex::new(Vec::new());
    static IGNORE: Mutex<Vec<u16>> = Mutex::new(Vec::new());
    static THREAD: AtomicU32 = AtomicU32::new(0);

    fn held(vk: i32) -> bool {
        unsafe { (GetAsyncKeyState(vk) as u16 & 0x8000) != 0 }
    }

    unsafe extern "system" fn mouse_proc(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
        if code >= 0 {
            let info = &*(l as *const MSLLHOOKSTRUCT);
            if info.flags & LLMHF_INJECTED == 0 {
                let t = Instant::now();
                let (x, y) = (info.pt.x, info.pt.y);
                let ev = match w as u32 {
                    WM_LBUTTONDOWN => Some(RawEvent::Down { button: Button::Left, x, y, t }),
                    WM_RBUTTONDOWN => Some(RawEvent::Down { button: Button::Right, x, y, t }),
                    WM_MBUTTONDOWN => Some(RawEvent::Down { button: Button::Middle, x, y, t }),
                    WM_LBUTTONUP => Some(RawEvent::Up { button: Button::Left, t }),
                    WM_RBUTTONUP => Some(RawEvent::Up { button: Button::Right, t }),
                    WM_MBUTTONUP => Some(RawEvent::Up { button: Button::Middle, t }),
                    _ => None,
                };
                if let Some(ev) = ev {
                    EVENTS.lock().push(ev);
                }
            }
        }
        CallNextHookEx(std::ptr::null_mut(), code, w, l)
    }

    unsafe extern "system" fn key_proc(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
        if code >= 0 && (w as u32 == WM_KEYDOWN || w as u32 == WM_SYSKEYDOWN) {
            let info = &*(l as *const KBDLLHOOKSTRUCT);
            let vk = info.vkCode as u16;
            let is_modifier = matches!(vk, 0x10 | 0x11 | 0x12 | 0x5B | 0x5C | 0xA0..=0xA5);
            if info.flags & LLKHF_INJECTED == 0 && !is_modifier && !IGNORE.lock().contains(&vk) {
                let mut parts: Vec<String> = Vec::new();
                if held(0x11) { parts.push("Ctrl".into()); }
                if held(0x10) { parts.push("Shift".into()); }
                if held(0x12) { parts.push("Alt".into()); }
                if held(0x5B) || held(0x5C) { parts.push("Win".into()); }
                parts.push(platform::name_from_vk(vk));
                EVENTS.lock().push(RawEvent::Key { combo: parts.join("+"), t: Instant::now() });
            }
        }
        CallNextHookEx(std::ptr::null_mut(), code, w, l)
    }

    pub fn start(ignore_vks: Vec<u16>) -> Result<(), String> {
        if THREAD.load(Ordering::SeqCst) != 0 {
            return Err("Already recording.".into());
        }
        EVENTS.lock().clear();
        *IGNORE.lock() = ignore_vks;
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::Builder::new()
            .name("cadence-recorder".into())
            .spawn(move || unsafe {
                let hmod = GetModuleHandleW(std::ptr::null());
                let mh = SetWindowsHookExW(WH_MOUSE_LL, Some(mouse_proc), hmod, 0);
                let kh = SetWindowsHookExW(WH_KEYBOARD_LL, Some(key_proc), hmod, 0);
                if mh.is_null() || kh.is_null() {
                    let _ = tx.send(Err("Could not install input hooks.".to_string()));
                    return;
                }
                THREAD.store(GetCurrentThreadId(), Ordering::SeqCst);
                let _ = tx.send(Ok(()));
                let mut msg: MSG = std::mem::zeroed();
                while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                }
                UnhookWindowsHookEx(mh);
                UnhookWindowsHookEx(kh);
                THREAD.store(0, Ordering::SeqCst);
            })
            .map_err(|e| e.to_string())?;
        rx.recv().map_err(|e| e.to_string())?
    }

    pub fn is_recording() -> bool {
        THREAD.load(Ordering::SeqCst) != 0
    }

    pub fn event_count() -> usize {
        EVENTS.lock().len()
    }

    pub fn stop() -> Vec<RawEvent> {
        let id = THREAD.load(Ordering::SeqCst);
        if id != 0 {
            unsafe { PostThreadMessageW(id, WM_QUIT, 0, 0) };
            for _ in 0..50 {
                if THREAD.load(Ordering::SeqCst) == 0 {
                    break;
                }
                std::thread::sleep(std::time::Duration::from_millis(10));
            }
        }
        std::mem::take(&mut *EVENTS.lock())
    }
}

#[cfg(not(windows))]
mod imp {
    use super::*;
    use parking_lot::Mutex;
    use std::time::Duration;
    static STARTED: Mutex<Option<Instant>> = Mutex::new(None);

    pub fn start(_ignore: Vec<u16>) -> Result<(), String> {
        *STARTED.lock() = Some(Instant::now());
        Ok(())
    }
    pub fn is_recording() -> bool {
        STARTED.lock().is_some()
    }
    pub fn event_count() -> usize {
        STARTED.lock().map(|s| (s.elapsed().as_millis() / 700) as usize).unwrap_or(0)
    }
    pub fn stop() -> Vec<RawEvent> {
        let Some(t0) = STARTED.lock().take() else { return vec![] };
        let at = |ms| t0 + Duration::from_millis(ms);
        vec![
            RawEvent::Down { button: Button::Left, x: 420, y: 310, t: at(0) },
            RawEvent::Up { button: Button::Left, t: at(60) },
            RawEvent::Down { button: Button::Left, x: 760, y: 512, t: at(640) },
            RawEvent::Up { button: Button::Left, t: at(700) },
            RawEvent::Key { combo: "Ctrl+C".into(), t: at(1200) },
            RawEvent::Down { button: Button::Right, x: 980, y: 240, t: at(1900) },
            RawEvent::Up { button: Button::Right, t: at(2400) },
        ]
    }
}

pub use imp::*;

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    #[test]
    fn builds_clicks_doubles_holds_and_keys() {
        let t0 = Instant::now();
        let at = |ms| t0 + Duration::from_millis(ms);
        let evs = vec![
            RawEvent::Down { button: Button::Left, x: 10, y: 10, t: at(0) },
            RawEvent::Up { button: Button::Left, t: at(50) },
            RawEvent::Down { button: Button::Left, x: 11, y: 10, t: at(150) },
            RawEvent::Up { button: Button::Left, t: at(200) },
            RawEvent::Down { button: Button::Right, x: 300, y: 300, t: at(1000) },
            RawEvent::Up { button: Button::Right, t: at(1600) },
            RawEvent::Key { combo: "Ctrl+S".into(), t: at(2000) },
        ];
        let steps = build_steps(&evs, at(2500));
        assert_eq!(steps.len(), 3);
        match &steps[0] {
            Step::Click { count, delay_ms, .. } => {
                assert_eq!(*count, 2);
                assert_eq!(*delay_ms, 1000);
            }
            _ => panic!(),
        }
        match &steps[1] {
            Step::Click { hold_ms, delay_ms, button, .. } => {
                assert_eq!(*button, Button::Right);
                assert_eq!(*hold_ms, 600);
                assert_eq!(*delay_ms, 400);
            }
            _ => panic!(),
        }
        match &steps[2] {
            Step::Key { combo, delay_ms } => {
                assert_eq!(combo, "Ctrl+S");
                assert_eq!(*delay_ms, 500);
            }
            _ => panic!(),
        }
    }
}
