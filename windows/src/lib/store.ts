import { create } from "zustand";
import { persist } from "zustand/middleware";
import type {
  ClickerSettings,
  EditorStep,
  EngineState,
  Hotkeys,
  Mode,
  Preset,
  RunConfig,
  SequenceSettings,
  Step,
  TickPayload,
} from "./types";

export type Page = "clicker" | "sequence" | "presets" | "settings";

export const uid = () => Math.random().toString(36).slice(2, 10);

export type Settings = {
  sound: boolean;
  volume: number;
  hotkeys: Hotkeys;
  alwaysOnTop: boolean;
  reduceMotion: boolean;
  failsafe: boolean;
};

type LastRun = { clicks: number; cycles: number; elapsedMs: number; reason: string | null; mode: Mode } | null;

type Store = {
  page: Page;
  mode: Mode;
  clicker: ClickerSettings;
  sequence: SequenceSettings;
  humanize: number;
  countdownMs: number;
  presets: Preset[];
  settings: Settings;
  activePresetId: string | null;

  // runtime
  engine: EngineState;
  remainingMs: number;
  tick: TickPayload;
  lastRun: LastRun;
  recordCount: number;
  mini: boolean;
  paletteOpen: boolean;

  setPage: (p: Page) => void;
  setClicker: (patch: Partial<ClickerSettings>) => void;
  setSequence: (patch: Partial<SequenceSettings>) => void;
  setSteps: (fn: (s: EditorStep[]) => EditorStep[]) => void;
  set: (patch: Partial<Store>) => void;
  setSettings: (patch: Partial<Settings>) => void;
  savePreset: (name: string) => Preset;
  loadPreset: (id: string) => void;
  deletePreset: (id: string) => void;
  renamePreset: (id: string, name: string) => void;
  duplicatePreset: (id: string) => void;
};

const zeroTick: TickPayload = { clicks: 0, cycles: 0, elapsedMs: 0, cps: 0, step: null };

const sampleSteps: EditorStep[] = [
  { id: uid(), kind: "click", x: 640, y: 380, button: "left", count: 1, holdMs: 0, delayMs: 250 },
  { id: uid(), kind: "click", x: 880, y: 420, button: "left", count: 1, holdMs: 0, delayMs: 250 },
  { id: uid(), kind: "wait", ms: 500 },
];

export const useStore = create<Store>()(
  persist(
    (set, get) => ({
      page: "clicker",
      mode: "clicker",
      clicker: {
        intervalMs: 100,
        button: "left",
        clickType: "single",
        holdMs: 120,
        target: { kind: "cursor" },
        stop: { kind: "never" },
      },
      sequence: { steps: sampleSteps, anchor: null, useAnchor: false, stop: { kind: "never" } },
      humanize: 0.25,
      countdownMs: 0,
      presets: [],
      settings: {
        sound: true,
        volume: 0.5,
        hotkeys: { toggle: "F6", record: "F9" },
        alwaysOnTop: false,
        reduceMotion: false,
        failsafe: true,
      },
      activePresetId: null,

      engine: "idle",
      remainingMs: 0,
      tick: zeroTick,
      lastRun: null,
      recordCount: 0,
      mini: false,
      paletteOpen: false,

      setPage: (page) =>
        set((s) => ({ page, mode: page === "clicker" || page === "sequence" ? page : s.mode })),
      setClicker: (patch) => set((s) => ({ clicker: { ...s.clicker, ...patch }, activePresetId: null })),
      setSequence: (patch) => set((s) => ({ sequence: { ...s.sequence, ...patch }, activePresetId: null })),
      setSteps: (fn) => set((s) => ({ sequence: { ...s.sequence, steps: fn(s.sequence.steps) }, activePresetId: null })),
      set: (patch) => set(patch),
      setSettings: (patch) => set((s) => ({ settings: { ...s.settings, ...patch } })),

      savePreset: (name) => {
        const s = get();
        const p: Preset = {
          id: uid(),
          name: name.trim() || "Untitled",
          createdAt: Date.now(),
          mode: s.mode,
          clicker: structuredClone(s.clicker),
          sequence: structuredClone(s.sequence),
        };
        set({ presets: [p, ...s.presets], activePresetId: p.id });
        return p;
      },
      loadPreset: (id) => {
        const p = get().presets.find((x) => x.id === id);
        if (!p) return;
        set({
          clicker: structuredClone(p.clicker),
          sequence: structuredClone(p.sequence),
          mode: p.mode,
          page: p.mode,
          activePresetId: p.id,
        });
      },
      deletePreset: (id) =>
        set((s) => ({
          presets: s.presets.filter((p) => p.id !== id),
          activePresetId: s.activePresetId === id ? null : s.activePresetId,
        })),
      renamePreset: (id, name) =>
        set((s) => ({ presets: s.presets.map((p) => (p.id === id ? { ...p, name } : p)) })),
      duplicatePreset: (id) =>
        set((s) => {
          const p = s.presets.find((x) => x.id === id);
          if (!p) return {};
          const copy = { ...structuredClone(p), id: uid(), name: `${p.name} copy`, createdAt: Date.now() };
          return { presets: [copy, ...s.presets] };
        }),
    }),
    {
      name: "cadence",
      version: 1,
      partialize: (s) => ({
        page: s.page,
        mode: s.mode,
        clicker: s.clicker,
        sequence: s.sequence,
        humanize: s.humanize,
        countdownMs: s.countdownMs,
        presets: s.presets,
        settings: s.settings,
        activePresetId: s.activePresetId,
      }),
    },
  ),
);

export function buildConfig(s: Pick<Store, "mode" | "clicker" | "sequence" | "humanize" | "countdownMs" | "settings">): RunConfig {
  const seq = s.mode === "sequence";
  return {
    mode: s.mode,
    intervalMs: s.clicker.intervalMs,
    button: s.clicker.button,
    clickType: s.clicker.clickType,
    holdMs: s.clicker.holdMs,
    target: s.clicker.target,
    humanize: s.humanize,
    stop: seq ? s.sequence.stop : s.clicker.stop,
    countdownMs: s.countdownMs,
    steps: s.sequence.steps.map(({ id: _id, ...rest }) => rest as Step),
    anchor: seq && s.sequence.useAnchor ? s.sequence.anchor : null,
    failsafe: s.settings.failsafe,
  };
}

export const isLive = (e: EngineState) => e === "running" || e === "countdown";
