# Cadence

An auto-clicker and macro recorder for **Windows** and **Android**. Both apps share one design: a dark OLED base, violet light, and ember orange while a run is live.

| Windows | Android |
|---|---|
| ![Windows](docs/screenshots/windows-running.png) | ![Android](docs/screenshots/android-home-running.png) |

## Download
Get the files from the [latest release](../../releases/latest):

- `Cadence-x.y.z-windows-setup.exe`: installer for Windows 10/11, per user, no admin needed.
- `Cadence-x.y.z-windows-portable.zip`: no install. Unzip and run `cadence.exe`.
- `Cadence-x.y.z-android-installer.zip` (Android 8+): Play Protect blocks installing it straight from the phone, so unzip it on your Windows PC, plug in the phone with USB debugging on, and double-click `Install-Cadence.bat`. See [android/README.md](android/README.md).

The builds aren't code-signed. Windows SmartScreen will warn you: choose **More info → Run anyway**. Android installs go through USB debugging (above), which Play Protect allows.

## What it does
| | Windows | Android |
|---|---|---|
| Repeat clicks or taps at a set interval (ms or per second) | ✓ | ✓ |
| Left / right / middle; single / double / hold | ✓ | tap / hold / swipe |
| Click at the cursor or a picked point | ✓ full-screen crosshair picker | ✓ draggable on-screen markers |
| Multi-step sequences, editable and reorderable | ✓ click, wait, key combo, text | ✓ tap, hold, swipe per target |
| Record a sequence by doing it | ✓ F9 | — |
| Follow a window: points move with it | ✓ | — |
| Humanize slider (timing ±40%, position drift) | ✓ | ✓ |
| Stop after N, after time, or never; start delay | ✓ | ✓ |
| Emergency stop | hotkey + corner of the screen | volume-down + floating bar |
| Presets: save, load, import/export | ✓ | ✓ |
| Live readout: count, rate, elapsed | ✓ + sparkline, mini HUD | ✓ + floating bar |
| No ads, no accounts, no network | ✓ | ✓ |

## Repo
- `windows/`: Tauri 2 app (Rust engine + React/Tailwind UI). See [windows/README.md](windows/README.md).
- `android/`: Kotlin + Jetpack Compose app with an Accessibility service. See [android/README.md](android/README.md).
- `docs/DESIGN.md`: the shared design system: tokens, type, motion and voice.
- `docs/research/`: the market research this design is built on.
- `.github/workflows/`: CI builds for both apps.

Use automation only where it's allowed. Many online games ban it.
