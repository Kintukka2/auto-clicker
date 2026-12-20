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

export type Anchor = { title: string; left: number; top: number };

export type RunConfig = {
  mode: Mode;
  intervalMs: number;
  button: Button;
  clickType: ClickType;
  holdMs: number;
  target: Target;
  humanize: number;
  stop: StopRule;
  countdownMs: number;
  steps: Step[];
  anchor: Anchor | null;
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
export type WindowInfo = { title: string; rect: { left: number; top: number; right: number; bottom: number } };
export type Picked = { x: number; y: number; window: WindowInfo | null };
export type Recorded = { steps: Step[]; anchor: Anchor | null };
export type Hotkeys = { toggle: string; record: string };

/** A step in the editor carries a stable id for drag-and-drop. */
export type EditorStep = Step & { id: string };

export type Preset = {
  id: string;
  name: string;
  createdAt: number;
  clicker: ClickerSettings;
  sequence: SequenceSettings;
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
  steps: EditorStep[];
  anchor: Anchor | null;
  useAnchor: boolean;
  stop: StopRule;
};
