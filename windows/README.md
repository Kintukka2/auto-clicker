# Cadence for Windows

An auto-clicker and macro recorder for Windows 10 and 11. Built with Tauri 2 (Rust engine, React UI).

## Install
1. Download `Cadence_1.0.0_x64-setup.exe` from the latest release.
2. Run it. It installs for your user only, without admin rights.
3. Windows SmartScreen may warn about an unknown publisher, because the app isn't code-signed. Choose **More info → Run anyway**.

You can also download `cadence.exe` on its own and run it without installing. It needs the WebView2 runtime, which Windows 10 and 11 already include.

## Use it
| | |
|---|---|
| **F6** | Start or stop the clicker or sequence, from any app |
| **F9** | Start recording; press again to stop. If the sequence already has steps, Cadence asks where the new ones go |
| **Top-left corner** | Move the mouse into the very top-left corner of your main display to stop right away. Other monitors, and spots Cadence clicks itself, don't trigger it |
| **Ctrl K** | Command menu: run, record, pick a point, load a preset |
| **Ctrl 1–4** | Switch between Clicker, Sequence, Presets and Settings |

You can change both hotkeys in Settings.

### Clicker
- **Interval:** set it in milliseconds or clicks per second, or use the preset chips.
- **Button and type:** left, right or middle button; single, double, or hold for a set time.
- **Where:** wherever the cursor is, or a fixed point. Use **Pick on screen** and click the spot.
- **Stop after:** never, after N clicks, or after a set time.
- **Feel:** two separate sliders. **Timing variation** (exact to ±50%) and **Position drift** (exact to 20 px), so you can have exact clicks with loose timing, or the reverse.
- **Start delay:** 3, 5 or 10 s to switch to the window you want to click in.

### Sequence
- **Header:** the sequence's name, a **Saved** menu (load, new, duplicate, delete), **Save** and **Save as**. An orange dot means unsaved changes. Loading another sequence over unsaved changes offers Undo.
- **Recording into an existing sequence** asks where the new steps go: at the end, at the start, after step N, or as a new sequence. A new sequence is saved right away as `New-SequenceN` (one past the highest number saved), and the old one stays in the list. Steps that were just added get an orange border and a **NEW** tag. These stay until you save, record again, or leave the Sequence screen.
- Record with **F9**, or add steps by hand: click, wait, key combo (`Ctrl+Shift+S`) or text. Typed words are recorded as one Text step (`charm city`), not one step per key.
- Every step can be edited. Drag steps to reorder them, and duplicate or delete them.
- **Follow a window:** points are saved relative to a window. If the window moves, the sequence still clicks in the right place. Browser tab titles change, so if the exact title is gone Cadence falls back to a partial title match, then to the same program (e.g. `chrome.exe`).
- While a sequence runs, the current step is highlighted.

### Presets
Everything you save from the Clicker or Sequence screen goes into **Presets**, and recordings are saved there automatically. Both screens have the same header: a name, a menu of saved items (load, new, duplicate, delete), **Save** (`Ctrl S`) and **Save as**. The Presets screen lists everything together. You can filter by clickers or sequences, search, rename inline, load, duplicate, delete with Undo, and import or export as JSON. Presets from 1.0/1.1, and their export files, are converted automatically.

### Everything else
- **Screen glow:** while recording (red) or running (orange), every monitor gets a soft glow around its edges and a small status pill. Clicks pass straight through it, and it never takes focus. You can turn it off in Settings.
- **Mini mode:** shrinks Cadence to a small always-on-top HUD with a start button and live numbers.
- **Readout:** clicks, live clicks per second, elapsed time and a CPS sparkline.
- **Sound:** short sound cues (made with earshot). You can turn them off in Settings.

## Build from source
```bash
npm ci
npm run tauri build                        # on Windows: NSIS + MSI installers
cargo test --manifest-path src-tauri/Cargo.toml
```
To cross-compile from Linux, install `gcc-mingw-w64-x86-64` and `nsis`, then run:
`npx tauri build --target x86_64-pc-windows-gnu --bundles nsis`.

`npm run dev` opens the UI in a browser with a simulated engine, which is handy for design work.

## How it works
- `src-tauri/src/engine.rs`: the click engine runs on its own thread. It sleeps coarsely, spins for the last ~2 ms, and sets the system timer resolution to 1 ms, so short intervals stay accurate.
- `src-tauri/src/platform.rs`: Win32 `SendInput`, `SetCursorPos`, and window lookup.
- `src-tauri/src/recorder.rs`: low-level mouse and keyboard hooks. It skips input that Cadence injects itself, merges quick repeat clicks into double-clicks, and records long presses as holds.
- The point picker is a transparent window across all monitors. It reads the real cursor position from Win32, so DPI scaling and multiple monitors work.

## Limits
- Some games and anti-cheat systems block or flag simulated input. Use Cadence where automation is allowed.
- Windows won't let a normal app click into windows that run as administrator. Run Cadence as administrator if you need that.
- **Follow a window** tracks the window's position, not its size or zoom.
