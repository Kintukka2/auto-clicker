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
- **Home**, top to bottom: the **mode** switch (Single target / Sequence), the Core button, the name and Save / Save as header, what the mode runs, and one **Run settings** card (Stop after, Start delay, Timing variation, Position drift). Tap a Run settings row to change it. The live taps / rate / elapsed readout only shows during a run; afterwards a one-line "Last run" summary replaces it.
- **Sequence** mode: build it from the floating bar. Record it, or add taps and swipes, then tap a marker to edit it (see *Using the overlay*). Home lists the same steps as compact rows. Tap a row to edit that step in a bottom sheet: action, wait, tap/hold/swipe time, repeats, and delete. **Edit on screen** opens the floating controls. With no steps yet, **Record on screen** opens them and starts recording.
- **Timing variation** (exact to ±50 % of each delay) and **Position drift** (exact to 20 screen pixels) are separate settings, so taps can hit the same pixel with loose timing, or the reverse. Settings from 1.0's single Humanize slider are converted on first launch.
- **Sequences have names.** In Sequence mode the header shows the name (tap to edit), an orange dot when there are unsaved changes, and these controls:
  - **Saved:** load, duplicate or delete a saved sequence, or start a **New sequence**.
  - **Save** and **Save as**.

  New sequences are named `New-SequenceN`, one past the highest number saved. Loading over unsaved changes, starting a new sequence, or deleting all show **Undo**. A sequence you had in 1.0 is saved as `New-Sequence1`.
- **New steps are marked.** Taps you add from the floating bar to a saved sequence get an orange border and a **NEW** tag in the step list, plus an orange ring and dot on their on-screen marker. The marks clear when you save, open another sequence, or leave Home.
- **Screen glow.** While a run or its countdown is active, a faint orange edge glows around the screen. Taps pass straight through it. Turn it off under Setup → Preferences.
- Start always uses the targets and settings on screen at the moment you press it.
- **Stop** rules: never, after N taps/cycles, or after a set time.
- **Clickers and sequences share one header.** In Single target mode the header is for the open *clicker*: its interval, point, tap/hold/swipe and stop rule. In Sequence mode it's for the open sequence. Each header has a name (orange dot = unsaved), a **Saved** list (load, New, duplicate, delete with Undo), **Save** and **Save as**. Unnamed items are auto-named `New-ClickerN` / `New-SequenceN`. Loading a clicker never touches the open sequence, and the reverse is true too.
- **Presets** lists everything you've saved, clickers and sequences together. You can filter All / Clickers / Sequences, search, rename inline, **Load** (or **Go to** for the item already open), duplicate, and delete with Undo. Saving only happens in the header on Home. Its **N saved** button lists the saved items for the current mode, and **Save** is the only filled button (it reads "Saved" when there's nothing new). Presets from 1.0/1.1 are moved into this list on first launch of 1.2, and a backup of the old data is kept.
- **Import / Export** (the two icons at the top of Presets): export saves every clicker and sequence to a `.json` file wherever you pick (Downloads, Drive and so on). Import adds the presets from a file at the top of the list, with new names like `Idle farm (2)` if one already exists. Files exported from Cadence for Windows work too: their clickers come in with their interval and stop rule, and you place the point again on the phone. Windows sequences are skipped, since desktop clicks, keys and text can't run on a phone.

### Using the overlay
Pick a mode on Home and tap **Open**. Everything else happens in the floating bar, over whatever app you're using.

| Button | What it does |
|---|---|
| Cadence mark | Drag to move the bar. Let go and it snaps to the nearest edge. |
| **Play / Stop** | Run the sequence (or single point). Turns orange while running. |
| **Record** | Record a sequence by using the phone normally (see below). |
| **Add tap** / **Add swipe** | Add a numbered tap, or a swipe with a start and an end marker joined by a band. |
| **−** | Remove the last step. |
| **Save** | Save into Presets. You're asked for a name the first time, then it saves in place. |
| **Cog** | Open **Edit sequence**. |
| **Eye** | Hide or show the step markers. |
| **×** | Close the overlay. |
| **⌃** | Collapse the bar to the mark, Play and expand. |

Single target mode shows a shorter bar: Play, Save, Cog, Eye, Close and Collapse.

**Recording.** Press Record and use your phone as normal. Each touch goes through to the app underneath and is saved as a step:
- **Tap:** a quick touch.
- **Hold:** a still touch of 0.4 s or more. Its length is kept.
- **Swipe:** a touch that moves. Its start, end and speed are kept.

The time between your touches becomes each step's **Wait after**. A small timer at the top shows elapsed time and steps captured, with **Pause** and **Stop**, and a soft red glow edges the screen. Stopping adds the new steps to the end of the current sequence. If the sequence already had steps, the new ones are marked **NEW**.

**Editing.** Tap any marker, or the Cog, to open **Edit sequence**:
- Numbered step chips across the top. Tap one to select it.
- **Re-aim:** tap the screen where the step should go.
- **Duplicate**, **move earlier / later** and **Delete** for the selected step, plus **Undo**.
- **Action:** Tap / Hold / Swipe.
- **Wait after**, in ms or s.
- **Tap duration** / **Hold for** / **Swipe time**.
- **Repeat this step N times** before moving on.
- For the whole sequence: **Stop after** (never, N loops, or a time), **Timing variation** and **Position drift**.

**Done** applies your changes. **Cancel** throws away everything since the panel opened. Drag a marker to move it.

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
