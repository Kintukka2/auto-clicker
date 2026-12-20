# Cadence — design system

Cadence is a personal auto-clicker for Windows (Tauri + React) and Android (Kotlin + Jetpack Compose).
Both apps share this one visual language so they feel like the same product.

## Direction
Minimal, sleek, technical. Near-black OLED base, violet light, one warm orange accent that means **live**.
Glass panels with hairline borders. Numbers in a monospace face. No decoration that doesn't carry state.

## Color tokens
| Token | Hex | Use |
|---|---|---|
| `bg` | `#0B0910` | App background |
| `surface` | `#131113` | Panels |
| `surface-2` | `#1A1622` | Inputs, raised rows |
| `glass` | `rgba(255,255,255,0.04)` | Glass fill |
| `hairline` | `rgba(255,255,255,0.08)` | Borders, dividers |
| `hairline-strong` | `rgba(255,255,255,0.14)` | Hover / focus borders |
| `text` | `#F5F4F4` | Primary text |
| `text-muted` | `#9A93AD` | Secondary text (≥4.5:1 on bg) |
| `text-faint` | `#6B6480` | Labels, hints (large / non-essential only) |
| `violet-900` | `#352372` | Deep glow |
| `violet-700` | `#4932A0` | Primary fill (pressed) |
| `violet-500` | `#7B5CF0` | Primary |
| `violet-300` | `#ADA0F5` | Primary text on dark, focus ring |
| `orchid` | `#AE63F0` | Gradient end |
| `ember` | `#FF8A36` | **Running / live** state only |
| `lime` | `#C6F36B` | Ready / armed status dot |
| `danger` | `#FF5A6E` | Stop, destructive |

Primary gradient: `linear(135°, #7B5CF0 → #AE63F0)`. Live gradient: `radial(#FF8A36 → #AE63F0 → transparent)`.

## Type
- **Outfit** (Google Fonts, OFL) — UI. Weights 300 / 400 / 500 / 600.
- **Fira Code** (OFL) — numbers, intervals, coordinates, hotkeys. Tabular figures.
- Scale: 12 label (uppercase, +0.08em tracking) · 14 body · 16 emphasis · 20 title · 32 / 56 display numerals.

## Shape & space
- Radius: 10 controls, 16 panels, 999 pills/core.
- Spacing: 4-pt grid; 8 / 12 / 16 / 24 / 32.
- Min hit target 44 px (Android 48 dp).

## Motion
- 150 ms for hover/press, 220 ms for panel transitions, ease `cubic-bezier(.2,.8,.2,1)`.
- The **Core** (big round start control) breathes slowly when idle, and emits one ring ripple per click while running (throttled to ≤ 12 rings/s).
- Respect reduced motion: no ripple, no breathing.

## Signature elements
1. **Core** — circular start/stop control with a violet halo; turns ember while running.
2. **Status pill** — dot + word: `Ready` (lime), `Running` (ember, pulsing), `Paused`, `Armed 3…2…1`.
3. **Readout** — big monospace numbers: clicks, live CPS, elapsed.
4. **Humanize** — one slider, 0–100%, explained in one line under it.
5. **Target markers** — numbered circles with a crosshair, violet ring, ember when firing.

## Voice
Plain and short. Sentence case. Verbs on buttons (`Start`, `Stop`, `Add target`, `Save preset`).
Say what happens, not how great it is. No exclamation marks, no "seamless", "powerful", "effortless".
Examples: `Clicks every 100 ms`, `Press F6 to start or stop`, `Move the mouse to the top-left corner to stop`.

## Sound & haptics
Windows: short synthesized UI sounds (start, stop, tick, error), off by default after first run toggle, volume low.
Android: haptics instead of sound (confirm on start/stop, tick on target placed).
