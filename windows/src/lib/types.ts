export type Button = "left" | "right" | "middle";
export type ClickType = "single" | "double" | "hold";
export type Mode = "clicker" | "sequence";

export type Target = { kind: "cursor" } | { kind: "point"; x: number; y: number };
export type StopRule = { kind: "never" } | { kind: "count"; n: number } | { kind: "time"; ms: number };

export type Step =
  | { kind: "click"; x: number; y: number; button: Button; count: number; holdMs: number; delayMs: number }
  | { kind: "wait"; ms: number }
  | { kind: "key"; combo: string; delayMs: number }
  | { kind: "text"; text: string; delayMs: number };

export type Anchor = { title: string; left: number; top: number; process?: string };

export type RunConfig = {
  mode: Mode;
  intervalMs: number;
  button: Button;
  clickType: ClickType;
  holdMs: number;
  target: Target;
  /** Timing variation as a fraction of each delay (0.2 = up to ±20%). */
  timingJitter: number;
  /** Position drift radius in px. */
  driftPx: number;
  stop: StopRule;
  countdownMs: number;
  steps: Step[];
  anchor: Anchor | null;
  useAnchor: boolean;
  failsafe: boolean;
};

export type EngineState = "idle" | "countdown" | "running" | "recording";

export type StatePayload = {
  state: EngineState;
  remainingMs: number;
  reason: "done" | "stopped" | "failsafe" | "error" | "recorded" | null;
  message: string | null;
};

export type TickPayload = { clicks: number; cycles: number; elapsedMs: number; cps: number; step: number | null };
export type WindowInfo = { title: string; rect: { left: number; top: number; right: number; bottom: number }; process: string };
export type Picked = { x: number; y: number; window: WindowInfo | null };
export type RecordMode = { kind: "replace" } | { kind: "append" } | { kind: "insert"; index: number };
/** The whole sequence after the recording was merged in, plus how many steps it added. */
export type Recorded = { steps: Step[]; anchor: Anchor | null; mode: RecordMode; added: number };
export type Hotkeys = { toggle: string; record: string };

/** A step in the editor carries a stable id for drag-and-drop. */
export type EditorStep = Step & { id: string };

/** Name and save state of what's open on the Clicker screen. */
export type ClickerDoc = { name: string; savedId: string | null; dirty: boolean };

export type SavedClicker = {
  id: string;
  name: string;
  clicker: ClickerSettings;
  updatedAt: number;
};

/** v1/v2 presets, read only for migration. */
export type LegacyPreset = {
  id: string;
  name: string;
  createdAt: number;
  clicker: ClickerSettings;
  sequence: Partial<SequenceSettings>;
  mode: Mode;
};

export type ClickerSettings = {
  intervalMs: number;
  button: Button;
  clickType: ClickType;
  holdMs: number;
  target: Target;
  stop: StopRule;
};

export type SequenceSettings = {
  /** Name shown in the header. */
  name: string;
  /** Library entry this sequence was loaded from or saved to. */
  savedId: string | null;
  /** True when it differs from its saved copy (or was never saved). */
  dirty: boolean;
  steps: EditorStep[];
  anchor: Anchor | null;
  useAnchor: boolean;
  stop: StopRule;
};

export type SavedSequence = {
  id: string;
  name: string;
  steps: EditorStep[];
  anchor: Anchor | null;
  useAnchor: boolean;
  stop: StopRule;
  updatedAt: number;
};
