# Cadence for Android

A tap automator for your phone. Native Kotlin + Jetpack Compose, no ads, no tracking, one permission.

## Install (recommended): from your Windows PC

Google Play Protect blocks installing Cadence from a browser or file manager. The message is "App blocked to protect your device". This happens because Cadence uses the Accessibility permission, which banking malware also abuses. Installs over **ADB (USB debugging)** aren't blocked, and Google keeps that route open for people installing their own apps.

1. On the phone, turn on USB debugging (one time): **Settings → About phone →** tap **Build number** 7 times, then **Settings → System → Developer options → USB debugging**.
2. Plug the phone into the PC and double-click **`Install-Cadence.bat`** (in `Cadence-x.y.z-android-installer.zip`, or [`android/install/`](install/)). Tap **Allow** on the phone.

The script downloads Google's `adb` the first time, installs or updates Cadence, turns on its Accessibility service (keeping any others you use), and opens it. Use `-Wireless` to pair over Wi-Fi instead of a cable. Run it again with a newer APK to update, and your presets are kept.

## Install
1. Copy `Cadence-android.apk` to the phone and open it. Allow installs from that source when Android asks.
2. Open Cadence → **Setup** → **Open Accessibility settings** → Installed apps → **Cadence** → On.
   - Switch greyed out? Android 13+ blocks Accessibility for sideloaded apps until you allow it:
     Settings → Apps → Cadence → ⋮ (top right) → **Allow restricted settings**. Then turn it on again.
3. Optional: **Allow background use** on the Setup screen, so battery saving doesn't cut long runs.

## Use
- **Home → Open** shows the floating bar and a crosshair over whatever app you go to.
- Drag the crosshair onto the spot. Drag the bar by its logo.
- Press play. After the start delay, Cadence taps until you stop it.
- **Sequence** mode: tap **+** on the bar to add numbered targets. On Home, set each one to Tap, Hold or Swipe and how long to wait after it. Swipe targets get a second dashed marker for the end point.
- **Timing variation** (exact to ±50 % of each delay) and **Position drift** (exact to 20 screen pixels) are separate sliders, so taps can hit the same pixel with loose timing, or the reverse. Settings from 1.0's single Humanize slider are converted on first launch.
- **Sequences have names.** In Sequence mode the header shows the name (tap to edit), an orange dot when there are unsaved changes, and these controls:
  - **Saved:** load, duplicate or delete a saved sequence, or start a **New sequence**.
  - **Save** and **Save as**.

  New sequences are named `New-SequenceN`, one past the highest number saved. Loading over unsaved changes, starting a new sequence, or deleting all show **Undo**. A sequence you had in 1.0 is saved as `New-Sequence1`.
- **New steps are marked.** Taps you add from the floating bar to a saved sequence get an orange border and a **NEW** tag in the step list, plus an orange ring and dot on their on-screen marker. The marks clear when you save, open another sequence, or leave Home.
- **Screen glow.** While a run or its countdown is active, a faint orange edge glows around the screen. Taps pass straight through it. Turn it off under Setup → Preferences.
- Start always uses the targets and settings on screen at the moment you press it.
- **Stop** rules: never, after N taps/cycles, or after a set time.
- **Clickers and sequences share one header.** In Single target mode the header is for the open *clicker*: its interval, point, tap/hold/swipe and stop rule. In Sequence mode it's for the open sequence. Each header has a name (orange dot = unsaved), a **Saved** list (load, New, duplicate, delete with Undo), **Save** and **Save as**. Unnamed items are auto-named `New-ClickerN` / `New-SequenceN`. Loading a clicker never touches the open sequence, and the reverse is true too.
- **Presets** lists everything you've saved, clickers and sequences together. You can filter All / Clickers / Sequences, search, rename inline, **Load** (or **Go to** for the item already open), duplicate, and delete with Undo. Saving only happens in the header on Home. Presets from 1.0/1.1 are moved into this list on first launch of 1.2, and a backup of the old data is kept.
- **Import / Export** (the two icons at the top of Presets): export saves every clicker and sequence to a `.json` file wherever you pick (Downloads, Drive and so on). Import adds the presets from a file at the top of the list, with new names like `Idle farm (2)` if one already exists. Files exported from Cadence for Windows work too: their clickers come in with their interval and stop rule, and you place the point again on the phone. Windows sequences are skipped, since desktop clicks, keys and text can't run on a phone.

### Ways to stop
- Stop on the floating bar
- **Volume down** (only captured while a run is going)
- Close the bar

## Build
```bash
cd android
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # engine math tests
./gradlew recordRoborazziDebug   # screenshots → app/build/screenshots/
```
Release signing reads `CADENCE_KEYSTORE`, `CADENCE_KEYSTORE_PASSWORD` (and optional `CADENCE_KEY_ALIAS`, `CADENCE_KEY_PASSWORD`) from the environment or `local.properties`; without them the release build is signed with the debug key.

## How it works
- `ClickerAccessibilityService` performs gestures with `dispatchGesture` and owns the overlay windows (`TYPE_ACCESSIBILITY_OVERLAY`), so no "display over other apps" permission is needed.
- Markers become untouchable during a run so the taps land on the app underneath.
- `Engine` runs the loop in a coroutine; `Humanize` and `StopRules` hold the pure math (unit tested).

## Limits
- Android caps injected gestures at roughly 50–100 per second. Each tap also waits for the system to confirm it.
- Some apps and secure screens (banking, lock screen, password fields) ignore injected touches. Nothing can get around that.
- The floating bar can cover a target. Move it out of the way before you start.
- Games with anti-cheat may flag automated input. Use it where that's allowed.
