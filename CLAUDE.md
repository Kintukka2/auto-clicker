# Cadence: working agreement

Cadence ships as two apps that should feel like one product:

- `windows/`: Tauri 2 (Rust engine in `src-tauri/`, React + Tailwind UI in `src/`)
- `android/`: Kotlin + Jetpack Compose (accessibility service + overlay)

## Parity rule

Make every change in **both** apps wherever it makes sense: features, fixes, UI and layout changes, copy, settings, and data formats such as preset import/export. If one platform can't support a change (for example, Android has no global hotkeys and Windows has no accessibility overlay), make the nearest equivalent there, or say plainly in the PR and to the user that it's skipped and why. Bump the version of each app that changed.

## Shared design

Follow `docs/DESIGN.md`: near-black glass, violet accent, ember (orange) only for live or running states, Outfit for UI text, Fira Code for numbers. The two apps share layout patterns:

- **Name header:** name and saved dot, an "N saved" library menu, Save as, then Save as the only filled button.
- **Compact steps:** step rows that expand or open an editor for details.
- **Run settings:** one card of expandable rows: Stop after, Start delay, Timing variation, Position drift.
- **Last-run summary:** shown when idle; live numbers only while running.

## Before shipping

- **Windows:** `npx tsc -b`, `cargo test` in `windows/src-tauri`, and the cross-compiled NSIS build (`npx tauri build --target x86_64-pc-windows-gnu --bundles nsis`).
- **Android:** `./gradlew assembleRelease testDebugUnitTest recordRoborazziDebug`. Look at the re-recorded screenshots.
- **Both:** update `docs/screenshots/`. Release APKs are signed with the existing Cadence key, kept outside the repo.
