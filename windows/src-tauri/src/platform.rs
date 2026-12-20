//! Thin wrapper over the OS input APIs. Real on Windows; a harmless simulation elsewhere
//! so the crate still builds and runs (useful for UI work on other machines).

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Button {
    Left,
    Right,
    Middle,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, Default)]
pub struct Rect {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

#[derive(Debug, Clone, Serialize)]
pub struct WindowInfo {
    pub title: String,
    pub rect: Rect,
    /// Executable file name, e.g. "chrome.exe". Empty if unknown.
    pub process: String,
}

#[cfg(windows)]
mod imp {
    use super::*;
    use std::mem::size_of;
    use windows_sys::Win32::Foundation::{BOOL, HWND, LPARAM, POINT, RECT};
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::*;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    pub fn init_timer() {
        unsafe {
            windows_sys::Win32::Media::timeBeginPeriod(1);
        }
    }

    pub fn cursor_pos() -> (i32, i32) {
        let mut p = POINT { x: 0, y: 0 };
        unsafe { GetCursorPos(&mut p) };
        (p.x, p.y)
    }

    pub fn move_to(x: i32, y: i32) {
        unsafe { SetCursorPos(x, y) };
    }

    fn send_mouse(flags: u32) {
        let input = INPUT {
            r#type: INPUT_MOUSE,
            Anonymous: INPUT_0 {
                mi: MOUSEINPUT { dx: 0, dy: 0, mouseData: 0, dwFlags: flags, time: 0, dwExtraInfo: 0 },
            },
        };
        unsafe { SendInput(1, &input, size_of::<INPUT>() as i32) };
    }

    pub fn mouse_down(b: Button) {
        send_mouse(match b {
            Button::Left => MOUSEEVENTF_LEFTDOWN,
            Button::Right => MOUSEEVENTF_RIGHTDOWN,
            Button::Middle => MOUSEEVENTF_MIDDLEDOWN,
        });
    }

    pub fn mouse_up(b: Button) {
        send_mouse(match b {
            Button::Left => MOUSEEVENTF_LEFTUP,
            Button::Right => MOUSEEVENTF_RIGHTUP,
            Button::Middle => MOUSEEVENTF_MIDDLEUP,
        });
    }

    fn key_input(vk: u16, scan: u16, flags: u32) -> INPUT {
        INPUT {
            r#type: INPUT_KEYBOARD,
            Anonymous: INPUT_0 {
                ki: KEYBDINPUT { wVk: vk, wScan: scan, dwFlags: flags, time: 0, dwExtraInfo: 0 },
            },
        }
    }

    /// Press every key in order, release in reverse order (e.g. Ctrl, Shift, S).
    pub fn key_combo(vks: &[u16]) {
        let mut inputs: Vec<INPUT> = vks.iter().map(|&vk| key_input(vk, 0, 0)).collect();
        inputs.extend(vks.iter().rev().map(|&vk| key_input(vk, 0, KEYEVENTF_KEYUP)));
        unsafe { SendInput(inputs.len() as u32, inputs.as_ptr(), size_of::<INPUT>() as i32) };
    }

    pub fn type_text(text: &str) {
        let mut inputs = Vec::new();
        for unit in text.encode_utf16() {
            inputs.push(key_input(0, unit, KEYEVENTF_UNICODE));
            inputs.push(key_input(0, unit, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP));
        }
        if !inputs.is_empty() {
            unsafe { SendInput(inputs.len() as u32, inputs.as_ptr(), size_of::<INPUT>() as i32) };
        }
    }

    fn title_of(hwnd: HWND) -> String {
        unsafe {
            let len = GetWindowTextLengthW(hwnd);
            if len <= 0 {
                return String::new();
            }
            let mut buf = vec![0u16; len as usize + 1];
            let n = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
            String::from_utf16_lossy(&buf[..n.max(0) as usize])
        }
    }

    fn process_of(hwnd: HWND) -> String {
        use windows_sys::Win32::Foundation::CloseHandle;
        use windows_sys::Win32::System::Threading::{OpenProcess, QueryFullProcessImageNameW, PROCESS_QUERY_LIMITED_INFORMATION};
        unsafe {
            let mut pid: u32 = 0;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid == 0 {
                return String::new();
            }
            let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if h.is_null() {
                return String::new();
            }
            let mut buf = [0u16; 1024];
            let mut len = buf.len() as u32;
            let ok = QueryFullProcessImageNameW(h, 0, buf.as_mut_ptr(), &mut len);
            CloseHandle(h);
            if ok == 0 {
                return String::new();
            }
            let full = String::from_utf16_lossy(&buf[..len as usize]);
            full.rsplit(['\\', '/']).next().unwrap_or("").to_string()
        }
    }

    fn info_of(hwnd: HWND) -> WindowInfo {
        WindowInfo { title: title_of(hwnd), rect: rect_of(hwnd), process: process_of(hwnd) }
    }

    fn rect_of(hwnd: HWND) -> Rect {
        let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
        unsafe { GetWindowRect(hwnd, &mut r) };
        Rect { left: r.left, top: r.top, right: r.right, bottom: r.bottom }
    }

    unsafe extern "system" fn enum_cb(hwnd: HWND, lparam: LPARAM) -> BOOL {
        let out = &mut *(lparam as *mut Vec<WindowInfo>);
        if IsWindowVisible(hwnd) != 0 && IsIconic(hwnd) == 0 {
            let title = title_of(hwnd);
            if !title.trim().is_empty() && title != "Program Manager" {
                let rect = rect_of(hwnd);
                if rect.right - rect.left > 40 && rect.bottom - rect.top > 40 {
                    out.push(WindowInfo { title, rect, process: process_of(hwnd) });
                }
            }
        }
        1
    }

    pub fn list_windows() -> Vec<WindowInfo> {
        let mut out: Vec<WindowInfo> = Vec::new();
        unsafe { EnumWindows(Some(enum_cb), &mut out as *mut _ as LPARAM) };
        out
    }

    pub fn window_at(x: i32, y: i32) -> Option<WindowInfo> {
        unsafe {
            let h = WindowFromPoint(POINT { x, y });
            if h.is_null() {
                return None;
            }
            let root = GetAncestor(h, GA_ROOT);
            let root = if root.is_null() { h } else { root };
            let info = info_of(root);
            if !info.title.starts_with("Cadence") {
                return Some(info);
            }
            // Under one of our own windows (overlay, picker): take the topmost real window
            // at that point instead.
            list_windows().into_iter().find(|w| {
                !w.title.starts_with("Cadence") && x >= w.rect.left && x < w.rect.right && y >= w.rect.top && y < w.rect.bottom
            })
        }
    }
}

#[cfg(not(windows))]
mod imp {
    //! Simulation backend: tracks a virtual cursor and logs nothing. Lets the app run on
    //! Linux/macOS for development without touching real input.
    use super::*;
    use parking_lot::Mutex;
    static CURSOR: Mutex<(i32, i32)> = Mutex::new((640, 400));

    pub fn init_timer() {}
    pub fn cursor_pos() -> (i32, i32) {
        *CURSOR.lock()
    }
    pub fn move_to(x: i32, y: i32) {
        *CURSOR.lock() = (x, y);
    }
    pub fn mouse_down(_b: Button) {}
    pub fn mouse_up(_b: Button) {}
    pub fn key_combo(_vks: &[u16]) {}
    pub fn type_text(_t: &str) {}
    pub fn list_windows() -> Vec<WindowInfo> {
        vec![WindowInfo { title: "Simulated window".into(), rect: Rect { left: 100, top: 100, right: 900, bottom: 700 }, process: "sim.exe".into() }]
    }
    pub fn window_at(_x: i32, _y: i32) -> Option<WindowInfo> {
        list_windows().into_iter().next()
    }
}

pub use imp::*;

/// Find the window a sequence is anchored to. Browser and editor titles change with the
/// page or file, so fall back from exact title, to a partial title match, to the same
/// program (topmost window first, since EnumWindows walks in z-order).
pub fn find_window(windows: &[WindowInfo], title: &str, process: &str) -> Option<WindowInfo> {
    if let Some(w) = windows.iter().find(|w| w.title == title) {
        return Some(w.clone());
    }
    let t = title.trim();
    if t.len() >= 4 {
        if let Some(w) = windows.iter().find(|w| w.title.len() >= 4 && (w.title.contains(t) || t.contains(w.title.as_str()))) {
            return Some(w.clone());
        }
    }
    if !process.is_empty() {
        return windows.iter().find(|w| w.process.eq_ignore_ascii_case(process)).cloned();
    }
    None
}

/// Map a key name ("Enter", "A", "F5", "Ctrl") to a Windows virtual-key code.
pub fn vk_from_name(name: &str) -> Option<u16> {
    let n = name.trim().to_ascii_lowercase();
    let vk = match n.as_str() {
        "ctrl" | "control" => 0x11,
        "shift" => 0x10,
        "alt" => 0x12,
        "win" | "meta" | "super" => 0x5B,
        "enter" | "return" => 0x0D,
        "esc" | "escape" => 0x1B,
        "tab" => 0x09,
        "space" => 0x20,
        "backspace" => 0x08,
        "delete" | "del" => 0x2E,
        "insert" | "ins" => 0x2D,
        "home" => 0x24,
        "end" => 0x23,
        "pageup" | "pgup" => 0x21,
        "pagedown" | "pgdn" => 0x22,
        "up" => 0x26,
        "down" => 0x28,
        "left" => 0x25,
        "right" => 0x27,
        "capslock" => 0x14,
        "pause" => 0x13,
        "scrolllock" => 0x91,
        _ => {
            if n.len() == 1 {
                let c = n.as_bytes()[0];
                if c.is_ascii_lowercase() {
                    return Some(c.to_ascii_uppercase() as u16);
                }
                if c.is_ascii_digit() {
                    return Some(c as u16);
                }
                return None;
            }
            if let Some(num) = n.strip_prefix('f').and_then(|s| s.parse::<u16>().ok()) {
                if (1..=24).contains(&num) {
                    return Some(0x70 + num - 1);
                }
            }
            return None;
        }
    };
    Some(vk)
}

/// Inverse of [`vk_from_name`], used when recording keys.
#[cfg_attr(not(windows), allow(dead_code))]
pub fn name_from_vk(vk: u16) -> String {
    match vk {
        0x11 | 0xA2 | 0xA3 => "Ctrl".into(),
        0x10 | 0xA0 | 0xA1 => "Shift".into(),
        0x12 | 0xA4 | 0xA5 => "Alt".into(),
        0x5B | 0x5C => "Win".into(),
        0x0D => "Enter".into(),
        0x1B => "Esc".into(),
        0x09 => "Tab".into(),
        0x20 => "Space".into(),
        0x08 => "Backspace".into(),
        0x2E => "Delete".into(),
        0x2D => "Insert".into(),
        0x24 => "Home".into(),
        0x23 => "End".into(),
        0x21 => "PageUp".into(),
        0x22 => "PageDown".into(),
        0x26 => "Up".into(),
        0x28 => "Down".into(),
        0x25 => "Left".into(),
        0x27 => "Right".into(),
        0x14 => "CapsLock".into(),
        0x13 => "Pause".into(),
        0x91 => "ScrollLock".into(),
        0x70..=0x87 => format!("F{}", vk - 0x70 + 1),
        0x30..=0x39 | 0x41..=0x5A => ((vk as u8) as char).to_string(),
        other => format!("VK{other:02X}"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn win(title: &str, process: &str, left: i32) -> WindowInfo {
        WindowInfo { title: title.into(), rect: Rect { left, top: 0, right: left + 500, bottom: 500 }, process: process.into() }
    }

    #[test]
    fn finds_window_by_title_then_program() {
        let ws = vec![win("Claude", "claude.exe", 0), win("FHC 27 PTCs: every challenge - Chrome", "chrome.exe", -1928)];
        assert_eq!(find_window(&ws, "Claude", "").unwrap().process, "claude.exe");
        // Title changed with the page, same browser: still found.
        assert_eq!(find_window(&ws, "FHC 27 PTC Solver: see what a challenge needs", "chrome.exe").unwrap().rect.left, -1928);
        assert!(find_window(&ws, "Nothing like it", "").is_none());
    }
    #[test]
    fn key_names_round_trip() {
        for name in ["Enter", "A", "7", "F6", "F12", "Ctrl", "Shift", "Space", "Esc"] {
            let vk = vk_from_name(name).unwrap();
            assert_eq!(name_from_vk(vk), name);
        }
        assert_eq!(vk_from_name("nope"), None);
    }
}
