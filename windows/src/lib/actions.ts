import { toast } from "sonner";
import { api } from "./bridge";
import { play } from "./sound";
import { buildConfig, isLive, nextAutoName, uid, useStore, withIds } from "./store";
import type { Picked, RecordMode, Recorded } from "./types";

export type PickTarget = { kind: "clicker" } | { kind: "step"; id: string } | { kind: "new-step" };
let pickTarget: PickTarget | null = null;

/** Send the on-screen config to the engine right away (hotkeys run whatever it holds). */
export function pushConfig() {
  return api.setConfig(buildConfig(useStore.getState())).catch((e) => {
    toast.error(`Couldn't update the engine: ${String(e)}`);
  });
}

/** Start/Stop button. Same path as the hotkey, with the config attached. */
export async function toggle() {
  const s = useStore.getState();
  if (s.engine === "recording") {
    await stopRecording();
    return;
  }
  if (!isLive(s.engine) && s.mode === "sequence" && s.sequence.steps.length === 0) {
    play("error");
    toast.error("Add at least one step first.");
    return;
  }
  try {
    await api.toggleRun(buildConfig(s));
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
  // Keep the point in the same frame as the rest of the sequence when it follows a window.
  let { x, y } = p;
  const seq = s.sequence;
  const a = seq.anchor;
  const sameWindow = a && p.window && (p.window.title === a.title || (!!a.process && p.window.process === a.process));
  if (seq.useAnchor && a && p.window && sameWindow) {
    x -= p.window.rect.left - a.left;
    y -= p.window.rect.top - a.top;
  } else if (!a && p.window && p.window.title) {
    s.setSequence({ anchor: { title: p.window.title, left: p.window.rect.left, top: p.window.rect.top, process: p.window.process } });
  }
  if (t.kind === "step") {
    s.setSteps((steps) => steps.map((st) => (st.id === t.id && st.kind === "click" ? { ...st, x, y } : st)));
  } else {
    s.setSteps((steps) => [...steps, { id: uid(), kind: "click", x, y, button: "left", count: 1, holdMs: 0, delayMs: 250 }]);
  }
}

/**
 * Record button / record hotkey. With an empty sequence it starts straight away;
 * otherwise it asks where the new steps should go.
 */
export function beginRecord() {
  const s = useStore.getState();
  if (isLive(s.engine) || s.engine === "recording") return;
  if (s.sequence.steps.length === 0) void startRecording({ kind: "replace" });
  else s.set({ recordAskOpen: true });
}

export async function startRecording(mode: RecordMode) {
  const s = useStore.getState();
  s.set({ recordAskOpen: false, recordCount: 0, newStepIds: [] });
  // "Start over" never throws work away: keep the current sequence in the library first.
  if (mode.kind === "replace" && s.sequence.steps.length > 0 && (s.sequence.dirty || !s.sequence.savedId)) {
    const saved = s.saveSequence();
    toast(`Saved “${saved.name}” before starting over.`);
  }
  try {
    await api.startRecording(mode, buildConfig(useStore.getState()));
    play("record");
  } catch (e) {
    play("error");
    toast.error(String(e));
  }
}

export async function stopRecording() {
  await api.stopRecording();
}

/** The engine sends the whole merged sequence back; mirror it here. */
export function applyRecording(r: Recorded) {
  const s = useStore.getState();
  if (r.added === 0) {
    toast("Nothing was recorded.");
    return;
  }
  const steps = withIds(r.steps);
  const old = s.sequence.steps;
  if (r.mode.kind === "replace" || old.length === 0) {
    // A brand-new recording: name it and save it straight away so it can't be lost.
    useStore.setState({
      sequence: {
        name: nextAutoName(s.library),
        savedId: null,
        dirty: true,
        steps,
        anchor: r.anchor,
        useAnchor: !!r.anchor,
        stop: s.sequence.stop,
      },
      mode: "sequence",
    });
    const saved = useStore.getState().saveSequence();
    play("save");
    toast.success(`Recorded ${r.added} step${r.added === 1 ? "" : "s"} · saved as ${saved.name}.`);
  } else {
    // Keep the existing steps' ids (so nothing on screen jumps) and mark the new ones.
    const at = r.mode.kind === "append" ? old.length : Math.min(r.mode.index, old.length);
    const newIds: string[] = [];
    if (steps.length === old.length + r.added) {
      steps.forEach((st, i) => {
        if (i < at) st.id = old[i].id;
        else if (i >= at + r.added) st.id = old[i - r.added].id;
        else newIds.push(st.id);
      });
    }
    s.setSequence({ steps, anchor: r.anchor });
    useStore.setState({ newStepIds: newIds });
    useStore.setState({ mode: "sequence" });
    play("save");
    const where = r.mode.kind === "append" ? "to the end" : r.mode.index === 0 ? "to the start" : `after step ${r.mode.index}`;
    toast.success(`Added ${r.added} step${r.added === 1 ? "" : "s"} ${where}. Save to keep the change.`);
  }
  useStore.getState().setPage("sequence");
  void pushConfig();
}
