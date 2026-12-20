// Talks to the Rust engine inside Tauri. In a plain browser (design work, screenshots)
// a small simulator stands in, so the whole UI can be exercised without Windows.
import type { Hotkeys, Picked, RecordMode, Recorded, RunConfig, StatePayload, Step, TickPayload, WindowInfo } from "./types";

export const inTauri = typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;

type Handler<T> = (payload: T) => void;
type Events = {
  "cadence://state": StatePayload;
  "cadence://tick": TickPayload;
  "cadence://picked": Picked;
  "cadence://recorded": Recorded;
  "cadence://record-progress": number;
  "cadence://hotkey": "toggle" | "record-ask";
  "cadence://overlay": string;
};

// ---- simulator -------------------------------------------------------------------------
const bus = new Map<string, Set<Handler<unknown>>>();
function emit<K extends keyof Events>(ev: K, payload: Events[K]) {
  bus.get(ev)?.forEach((h) => h(payload));
}

const sim = {
  timer: 0 as number | ReturnType<typeof setTimeout>,
  running: false,
  config: null as RunConfig | null,
  recStart: 0,
  recMode: { kind: "replace" } as RecordMode,
  stop(reason: StatePayload["reason"] = "stopped") {
    clearTimeout(sim.timer as number);
    if (!sim.running) return;
    sim.running = false;
    emit("cadence://state", { state: "idle", remainingMs: 0, reason, message: null });
  },
  start(cfg: RunConfig) {
    if (sim.running) throw new Error("Already running.");
    sim.running = true;
    const startAt = performance.now() + cfg.countdownMs;
    let clicks = 0;
    let cycles = 0;
    let first = 0;
    const recent: number[] = [];
    const loop = () => {
      if (!sim.running) return;
      const now = performance.now();
      if (now < startAt) {
        emit("cadence://state", { state: "countdown", remainingMs: startAt - now, reason: null, message: null });
        sim.timer = setTimeout(loop, 50);
        return;
      }
      if (!first) {
        first = now;
        emit("cadence://state", { state: "running", remainingMs: 0, reason: null, message: null });
      }
      const elapsed = now - first;
      const seq = cfg.mode === "sequence";
      const count = seq ? cycles : clicks;
      if (
        (cfg.stop.kind === "count" && cfg.stop.n > 0 && count >= cfg.stop.n) ||
        (cfg.stop.kind === "time" && cfg.stop.ms > 0 && elapsed >= cfg.stop.ms)
      ) {
        emit("cadence://tick", { clicks, cycles, elapsedMs: elapsed, cps: 0, step: null });
        sim.stop("done");
        return;
      }
      clicks++;
      recent.push(now);
      while (recent.length && now - recent[0] > 1000) recent.shift();
      const step = seq && cfg.steps.length ? (clicks - 1) % cfg.steps.length : null;
      if (seq && step === cfg.steps.length - 1) cycles++;
      const cps = elapsed < 1000 ? (elapsed > 50 ? recent.length / (elapsed / 1000) : 0) : recent.length;
      emit("cadence://tick", { clicks, cycles, elapsedMs: elapsed, cps: Math.round(cps * 10) / 10, step });
      const s = seq ? cfg.steps[step ?? 0] : null;
      const base = s ? ("delayMs" in s ? s.delayMs : s.kind === "wait" ? s.ms : 100) : cfg.intervalMs;
      const jitter = base * cfg.timingJitter * (Math.random() + Math.random() - 1);
      sim.timer = setTimeout(loop, Math.max(4, base + jitter));
    };
    loop();
  },
};

// ---- public api ------------------------------------------------------------------------
async function tauriInvoke<T>(cmd: string, args?: Record<string, unknown>): Promise<T> {
  const { invoke } = await import("@tauri-apps/api/core");
  return invoke<T>(cmd, args);
}

export const api = {
  async setConfig(config: RunConfig) {
    if (inTauri) return tauriInvoke<void>("set_config", { config });
    sim.config = config;
  },
  /** Start or stop: the same code path as the hotkey, with the on-screen config. */
  async toggleRun(config: RunConfig) {
    if (inTauri) return tauriInvoke<void>("toggle_run", { config });
    sim.config = config;
    if (sim.running) sim.stop();
    else sim.start(config);
  },
  async stop() {
    if (inTauri) return tauriInvoke<void>("stop");
    sim.stop();
  },
  async listWindows(): Promise<WindowInfo[]> {
    if (inTauri) return tauriInvoke<WindowInfo[]>("list_windows");
    return [
      { title: "Untitled - Notepad", rect: { left: 320, top: 180, right: 1220, bottom: 820 }, process: "notepad.exe" },
      { title: "Cookie Clicker - Google Chrome", rect: { left: 0, top: 0, right: 1920, bottom: 1040 }, process: "chrome.exe" },
    ];
  },
  async cursorPos(): Promise<[number, number]> {
    if (inTauri) return tauriInvoke<[number, number]>("cursor_pos");
    return [Math.round(lastMouse.x * devicePixelRatio), Math.round(lastMouse.y * devicePixelRatio)];
  },
  async openPicker() {
    if (inTauri) return tauriInvoke<void>("open_picker");
    // Browser preview: fake a pick after a moment.
    setTimeout(
      () =>
        emit("cadence://picked", {
          x: 960 + Math.round(Math.random() * 400),
          y: 420 + Math.round(Math.random() * 200),
          window: { title: "Untitled - Notepad", rect: { left: 320, top: 180, right: 1220, bottom: 820 }, process: "notepad.exe" },
        }),
      500,
    );
  },
  async pickerDone(cancelled: boolean) {
    if (inTauri) return tauriInvoke<void>("picker_done", { cancelled });
  },
  async startRecording(mode: RecordMode, config: RunConfig) {
    if (inTauri) return tauriInvoke<void>("start_recording", { mode, config });
    sim.config = config;
    sim.recMode = mode;
    sim.recStart = performance.now();
    emit("cadence://state", { state: "recording", remainingMs: 0, reason: null, message: null });
    const prog = () => {
      if (!sim.recStart) return;
      emit("cadence://record-progress", Math.floor((performance.now() - sim.recStart) / 700));
      setTimeout(prog, 150);
    };
    prog();
  },
  async stopRecording() {
    if (inTauri) return tauriInvoke<void>("stop_recording");
    if (!sim.recStart) return;
    sim.recStart = 0;
    const fresh: Step[] = [
      { kind: "click", x: 420, y: 310, button: "left", count: 2, holdMs: 0, delayMs: 640 },
      { kind: "text", text: "charm city", delayMs: 560 },
      { kind: "key", combo: "Enter", delayMs: 700 },
      { kind: "click", x: 980, y: 240, button: "right", count: 1, holdMs: 500, delayMs: 300 },
    ];
    const old = sim.config?.steps ?? [];
    const mode = sim.recMode;
    let steps = fresh;
    if (mode.kind === "append" && old.length) steps = [...old, ...fresh];
    if (mode.kind === "insert" && old.length) steps = [...old.slice(0, mode.index), ...fresh, ...old.slice(mode.index)];
    const anchor = (mode.kind !== "replace" && sim.config?.anchor) || { title: "Untitled - Notepad", left: 320, top: 180, process: "notepad.exe" };
    emit("cadence://recorded", { steps, anchor, mode, added: fresh.length });
    emit("cadence://state", { state: "idle", remainingMs: 0, reason: "recorded", message: null });
  },
  async setOverlayEnabled(enabled: boolean) {
    if (inTauri) return tauriInvoke<void>("set_overlay_enabled", { enabled });
  },
  async setHotkeys(hotkeys: Hotkeys) {
    if (inTauri) return tauriInvoke<void>("set_hotkeys", { hotkeys });
  },
};

const lastMouse = { x: 0, y: 0 };
if (typeof window !== "undefined") {
  window.addEventListener("mousemove", (e) => {
    lastMouse.x = e.screenX;
    lastMouse.y = e.screenY;
  });
}

export async function on<K extends keyof Events>(ev: K, handler: Handler<Events[K]>): Promise<() => void> {
  if (inTauri) {
    const { listen } = await import("@tauri-apps/api/event");
    return listen<Events[K]>(ev, (e) => handler(e.payload));
  }
  if (!bus.has(ev)) bus.set(ev, new Set());
  bus.get(ev)!.add(handler as Handler<unknown>);
  return () => bus.get(ev)?.delete(handler as Handler<unknown>);
}

export async function appWindow() {
  if (!inTauri) return null;
  const { getCurrentWindow } = await import("@tauri-apps/api/window");
  return getCurrentWindow();
}
