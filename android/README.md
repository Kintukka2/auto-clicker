# Cadence for Android

A tap automator for your phone. Native Kotlin + Jetpack Compose, no ads, no tracking, one permission.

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
- **Humanize** varies each delay by up to ±40 % and each tap position by up to 12 px.
- **Stop** rules: never, after N taps/cycles, or after a set time.
- **Presets** save everything, including target positions.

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
