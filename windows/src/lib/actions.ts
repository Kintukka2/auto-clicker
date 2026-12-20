import { toast } from "sonner";
import { api } from "./bridge";
import { play } from "./sound";
import { buildConfig, isLive, uid, useStore } from "./store";
import type { EditorStep, Picked } from "./types";

export type PickTarget = { kind: "clicker" } | { kind: "step"; id: string } | { kind: "new-step" };
let pickTarget: PickTarget | null = null;

export async function toggle() {
  const s = useStore.getState();
  if (s.engine === "recording") {
    await stopRecording();
    return;
  }
  if (isLive(s.engine)) {
    await api.stop();
    return;
  }
  if (s.mode === "sequence" && s.sequence.steps.length === 0) {
    play("error");
    toast.error("Add at least one step first.");
    return;
  }
  try {
    await api.start(buildConfig(s));
  } catch (e) {
    play("error");
    toast.error(String(e));
  }
}

export async function pick(target: PickTarget) {
  pickTarget = target;
  try {
    await api.openPicker();
  } catch (e) {
    toast.error(String(e));
  }
}

export function applyPick(p: Picked) {
  const t = pickTarget;
  pickTarget = null;
  if (!t) return;
  play("pick");
  const s = useStore.getState();
  if (t.kind === "clicker") {
    s.setClicker({ target: { kind: "point", x: p.x, y: p.y } });
    toast(`Point set to ${p.x}, ${p.y}`);
    return;
  }
  // Sequence: keep coordinates consistent with the window anchor, if one is in use.
  let { x, y } = p;
  const seq = s.sequence;
  if (seq.useAnchor && seq.anchor && p.window && p.window.title === seq.anchor.title) {
    x -= p.window.rect.left - seq.anchor.left;
    y -= p.window.rect.top - seq.anchor.top;
  } else if (!seq.anchor && p.window && p.window.title) {
    s.setSequence({ anchor: { title: p.window.title, left: p.window.rect.left, top: p.window.rect.top } });
  }
  if (t.kind === "step") {
    s.setSteps((steps) => steps.map((st) => (st.id === t.id && st.kind === "click" ? { ...st, x, y } : st)));
  } else {
    s.setSteps((steps) => [
      ...steps,
      { id: uid(), kind: "click", x, y, button: "left", count: 1, holdMs: 0, delayMs: 250 },
    ]);
  }
}

export async function startRecording() {
  const s = useStore.getState();
  if (isLive(s.engine)) return;
  try {
    s.set({ recordCount: 0 });
    await api.startRecording();
    play("record");
  } catch (e) {
    play("error");
    toast.error(String(e));
  }
}

export async function stopRecording() {
  await api.stopRecording();
}

export function applyRecording(steps: EditorStep[], anchor: { title: string; left: number; top: number } | null) {
  const s = useStore.getState();
  if (steps.length === 0) {
    toast("Nothing was recorded.");
    return;
  }
  s.setSequence({ steps, anchor, useAnchor: !!anchor });
  s.setPage("sequence");
  play("save");
  toast.success(`Recorded ${steps.length} step${steps.length === 1 ? "" : "s"}${anchor ? ` in ${anchor.title}` : ""}.`);
}
