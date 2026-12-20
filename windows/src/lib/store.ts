import { create } from "zustand";
import { persist } from "zustand/middleware";
import type {
  ClickerSettings,
  EditorStep,
  EngineState,
  Hotkeys,
  ClickerDoc,
  LegacyPreset,
  Mode,
  RunConfig,
  SavedClicker,
  SavedSequence,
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
  /** Subtle glow over every screen while recording or running. */
  overlay: boolean;
};

type LastRun = { clicks: number; cycles: number; elapsedMs: number; reason: string | null; mode: Mode } | null;

type Store = {
  page: Page;
  mode: Mode;
  clicker: ClickerSettings;
  sequence: SequenceSettings;
  /** Saved sequences, newest first. */
  library: SavedSequence[];
  /** Timing variation, 0 – 0.5 (fraction of each delay). */
  timing: number;
  /** Position drift in px, 0 – 20. */
  drift: number;
  countdownMs: number;
  /** Name/save state of the open clicker. */
  clickerDoc: ClickerDoc;
  /** Saved clickers, newest first. */
  clickerLibrary: SavedClicker[];
  settings: Settings;

  // runtime
  engine: EngineState;
  remainingMs: number;
  tick: TickPayload;
  lastRun: LastRun;
  recordCount: number;
  mini: boolean;
  paletteOpen: boolean;
  recordAskOpen: boolean;
  /** Steps added by the last recording into an existing sequence (shown as NEW). */
  newStepIds: string[];

  setPage: (p: Page) => void;
  setClicker: (patch: Partial<ClickerSettings>) => void;
  /** Edit the current sequence; marks it as having unsaved changes. */
  setSequence: (patch: Partial<SequenceSettings>) => void;
  setSteps: (fn: (s: EditorStep[]) => EditorStep[]) => void;
  set: (patch: Partial<Store>) => void;
  setSettings: (patch: Partial<Settings>) => void;

  saveSequence: () => SavedSequence;
  saveSequenceAs: (name: string) => SavedSequence;
  loadSequence: (id: string) => void;
  newSequence: () => void;
  duplicateSequence: (id: string) => SavedSequence | null;
  deleteSequence: (id: string) => void;

  saveClicker: () => SavedClicker;
  saveClickerAs: (name: string) => SavedClicker;
  loadClicker: (id: string) => void;
  newClicker: () => void;
  duplicateClicker: (id: string) => SavedClicker | null;
  deleteClicker: (id: string) => void;
  renameSaved: (kind: Mode, id: string, name: string) => void;
};

const zeroTick: TickPayload = { clicks: 0, cycles: 0, elapsedMs: 0, cps: 0, step: null };

/** Next free "New-SequenceN": one more than the highest N already saved. */
export function nextAutoName(library: { name: string }[], current?: string) {
  let max = 0;
  for (const n of [...library.map((s) => s.name), current ?? ""]) {
    const m = /^New-Sequence(\d+)$/.exec(n.trim());
    if (m) max = Math.max(max, +m[1]);
  }
  return `New-Sequence${max + 1}`;
}

/** Next free "New-ClickerN". */
export function nextClickerName(library: { name: string }[], current?: string) {
  let max = 0;
  for (const n of [...library.map((s) => s.name), current ?? ""]) {
    const m = /^New-Clicker(\d+)$/.exec(n.trim());
    if (m) max = Math.max(max, +m[1]);
  }
  return `New-Clicker${max + 1}`;
}

/** "Name", "Name (2)", "Name (3)"… whichever is free. */
export function uniqueName(library: { name: string }[], base: string) {
  const names = new Set(library.map((s) => s.name));
  if (!names.has(base)) return base;
  const stem = base.replace(/ \(\d+\)$/, "");
  for (let i = 2; ; i++) if (!names.has(`${stem} (${i})`)) return `${stem} (${i})`;
}

const withIds = (steps: (Step | EditorStep)[]): EditorStep[] => steps.map((s) => ({ ...s, id: uid() }) as EditorStep);

const emptySequence = (name: string): SequenceSettings => ({
  name,
  savedId: null,
  dirty: false,
  steps: [],
  anchor: null,
  useAnchor: false,
  stop: { kind: "never" },
});

function toSaved(seq: SequenceSettings, id: string, name: string): SavedSequence {
  return {
    id,
    name,
    steps: structuredClone(seq.steps),
    anchor: seq.anchor ? { ...seq.anchor } : null,
    useAnchor: seq.useAnchor,
    stop: { ...seq.stop },
    updatedAt: Date.now(),
  };
}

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
      sequence: emptySequence("New-Sequence1"),
      library: [],
      timing: 0.1,
      drift: 0,
      countdownMs: 0,
      clickerDoc: { name: "New-Clicker1", savedId: null, dirty: false },
      clickerLibrary: [],
      settings: {
        sound: true,
        volume: 0.5,
        hotkeys: { toggle: "F6", record: "F9" },
        alwaysOnTop: false,
        reduceMotion: false,
        failsafe: true,
        overlay: true,
      },

      engine: "idle",
      remainingMs: 0,
      tick: zeroTick,
      lastRun: null,
      recordCount: 0,
      mini: false,
      paletteOpen: false,
      recordAskOpen: false,
      newStepIds: [],

      setPage: (page) =>
        set((s) => ({
          page,
          mode: page === "clicker" || page === "sequence" ? page : s.mode,
          // NEW marks last until you leave the sequence screen.
          newStepIds: page === "sequence" ? s.newStepIds : [],
        })),
      setClicker: (patch) => set((s) => ({ clicker: { ...s.clicker, ...patch }, clickerDoc: { ...s.clickerDoc, dirty: true } })),
      setSequence: (patch) =>
        set((s) => ({ sequence: { ...s.sequence, dirty: true, ...patch } })),
      setSteps: (fn) =>
        set((s) => ({ sequence: { ...s.sequence, steps: fn(s.sequence.steps), dirty: true } })),
      set: (patch) => set(patch),
      setSettings: (patch) => set((s) => ({ settings: { ...s.settings, ...patch } })),

      saveSequence: () => {
        const s = get();
        const seq = s.sequence;
        const exists = seq.savedId && s.library.some((x) => x.id === seq.savedId);
        if (exists) {
          const saved = toSaved(seq, seq.savedId!, seq.name.trim() || nextAutoName(s.library));
          set({
            library: s.library.map((x) => (x.id === saved.id ? saved : x)),
            sequence: { ...seq, name: saved.name, dirty: false },
            newStepIds: [],
          });
          return saved;
        }
        const name = uniqueName(s.library, seq.name.trim() || nextAutoName(s.library));
        const saved = toSaved(seq, uid(), name);
        set({ library: [saved, ...s.library], sequence: { ...seq, name, savedId: saved.id, dirty: false }, newStepIds: [] });
        return saved;
      },
      saveSequenceAs: (name) => {
        const s = get();
        const saved = toSaved(s.sequence, uid(), uniqueName(s.library, name.trim() || nextAutoName(s.library)));
        set({
          library: [saved, ...s.library],
          sequence: { ...s.sequence, name: saved.name, savedId: saved.id, dirty: false },
          newStepIds: [],
        });
        return saved;
      },
      loadSequence: (id) => {
        const x = get().library.find((l) => l.id === id);
        if (!x) return;
        set({
          sequence: {
            name: x.name,
            savedId: x.id,
            dirty: false,
            steps: withIds(x.steps),
            anchor: x.anchor ? { ...x.anchor } : null,
            useAnchor: x.useAnchor,
            stop: { ...x.stop },
          },
          mode: "sequence",
          newStepIds: [],
        });
      },
      newSequence: () =>
        set((s) => ({ sequence: emptySequence(nextAutoName(s.library, s.sequence.name)), mode: "sequence", newStepIds: [] })),
      duplicateSequence: (id) => {
        const s = get();
        const x = s.library.find((l) => l.id === id);
        if (!x) return null;
        const copy: SavedSequence = { ...structuredClone(x), id: uid(), name: uniqueName(s.library, `${x.name} copy`), updatedAt: Date.now() };
        set({ library: [copy, ...s.library] });
        return copy;
      },
      deleteSequence: (id) =>
        set((s) => ({
          library: s.library.filter((l) => l.id !== id),
          // The open sequence stays on screen; it just isn't linked to a saved copy any more.
          sequence: s.sequence.savedId === id ? { ...s.sequence, savedId: null, dirty: true } : s.sequence,
        })),

      saveClicker: () => {
        const s = get();
        const doc = s.clickerDoc;
        const exists = doc.savedId && s.clickerLibrary.some((x) => x.id === doc.savedId);
        const name = doc.name.trim() || nextClickerName(s.clickerLibrary);
        if (exists) {
          const saved: SavedClicker = { id: doc.savedId!, name, clicker: structuredClone(s.clicker), updatedAt: Date.now() };
          set({ clickerLibrary: s.clickerLibrary.map((x) => (x.id === saved.id ? saved : x)), clickerDoc: { name, savedId: saved.id, dirty: false } });
          return saved;
        }
        const saved: SavedClicker = { id: uid(), name: uniqueName(s.clickerLibrary, name), clicker: structuredClone(s.clicker), updatedAt: Date.now() };
        set({ clickerLibrary: [saved, ...s.clickerLibrary], clickerDoc: { name: saved.name, savedId: saved.id, dirty: false } });
        return saved;
      },
      saveClickerAs: (name) => {
        const s = get();
        const saved: SavedClicker = {
          id: uid(),
          name: uniqueName(s.clickerLibrary, name.trim() || nextClickerName(s.clickerLibrary)),
          clicker: structuredClone(s.clicker),
          updatedAt: Date.now(),
        };
        set({ clickerLibrary: [saved, ...s.clickerLibrary], clickerDoc: { name: saved.name, savedId: saved.id, dirty: false } });
        return saved;
      },
      loadClicker: (id) => {
        const x = get().clickerLibrary.find((l) => l.id === id);
        if (!x) return;
        set({ clicker: structuredClone(x.clicker), clickerDoc: { name: x.name, savedId: x.id, dirty: false }, mode: "clicker" });
      },
      newClicker: () =>
        set((s) => ({ clickerDoc: { name: nextClickerName(s.clickerLibrary, s.clickerDoc.name), savedId: null, dirty: false }, mode: "clicker" })),
      duplicateClicker: (id) => {
        const s = get();
        const x = s.clickerLibrary.find((l) => l.id === id);
        if (!x) return null;
        const copy: SavedClicker = { ...structuredClone(x), id: uid(), name: uniqueName(s.clickerLibrary, `${x.name} copy`), updatedAt: Date.now() };
        set({ clickerLibrary: [copy, ...s.clickerLibrary] });
        return copy;
      },
      deleteClicker: (id) =>
        set((s) => ({
          clickerLibrary: s.clickerLibrary.filter((l) => l.id !== id),
          clickerDoc: s.clickerDoc.savedId === id ? { ...s.clickerDoc, savedId: null, dirty: true } : s.clickerDoc,
        })),
      renameSaved: (kind, id, name) =>
        set((s) => {
          const n = name.trim();
          if (!n) return {};
          if (kind === "clicker")
            return {
              clickerLibrary: s.clickerLibrary.map((x) => (x.id === id ? { ...x, name: n } : x)),
              clickerDoc: s.clickerDoc.savedId === id ? { ...s.clickerDoc, name: n } : s.clickerDoc,
            };
          return {
            library: s.library.map((x) => (x.id === id ? { ...x, name: n } : x)),
            sequence: s.sequence.savedId === id ? { ...s.sequence, name: n } : s.sequence,
          };
        }),
    }),
    {
      name: "cadence",
      version: 3,
      // v1 had one "humanize" slider and no sequence library.
      // v2 kept a separate preset list; v3 folds it into the clicker/sequence libraries.
      migrate: (old, version) => {
        const s = (old ?? {}) as Record<string, unknown>;
        if (version < 2) {
          const h = typeof s.humanize === "number" ? s.humanize : 0.25;
          s.timing = +(h * 0.4).toFixed(2);
          s.drift = Math.round(h * 6);
          delete s.humanize;
          const seq = (s.sequence ?? {}) as Partial<SequenceSettings>;
          const steps = seq.steps ?? [];
          const current = { ...emptySequence("New-Sequence1"), ...seq, dirty: false, savedId: null } as SequenceSettings;
          // Keep whatever was on screen: save it as the first library entry.
          if (steps.length > 0) {
            const saved = toSaved(current, uid(), "New-Sequence1");
            current.savedId = saved.id;
            s.library = [saved];
          } else {
            s.library = [];
          }
          s.sequence = current;
        }
        if (version < 3) {
          const presets = (s.presets ?? []) as LegacyPreset[];
          const lib = (s.library ?? []) as SavedSequence[];
          const clib: SavedClicker[] = [];
          for (const p of presets) {
            if (p.mode === "sequence" && p.sequence?.steps?.length) {
              lib.push({
                id: uid(),
                name: uniqueName(lib, p.name),
                steps: withIds(p.sequence.steps),
                anchor: p.sequence.anchor ?? null,
                useAnchor: !!p.sequence.useAnchor,
                stop: p.sequence.stop ?? { kind: "never" },
                updatedAt: p.createdAt || Date.now(),
              });
            } else if (p.clicker) {
              clib.push({ id: uid(), name: uniqueName(clib, p.name), clicker: p.clicker, updatedAt: p.createdAt || Date.now() });
            }
          }
          s.library = lib;
          s.clickerLibrary = clib;
          s.clickerDoc = { name: nextClickerName(clib), savedId: null, dirty: false };
          delete s.presets;
          delete s.activePresetId;
        }
        return s as unknown as Store;
      },
      partialize: (s) => ({
        page: s.page,
        mode: s.mode,
        clicker: s.clicker,
        sequence: s.sequence,
        library: s.library,
        timing: s.timing,
        drift: s.drift,
        countdownMs: s.countdownMs,
        clickerDoc: s.clickerDoc,
        clickerLibrary: s.clickerLibrary,
        settings: s.settings,
      }),
    },
  ),
);

export function buildConfig(
  s: Pick<Store, "mode" | "clicker" | "sequence" | "timing" | "drift" | "countdownMs" | "settings">,
): RunConfig {
  const seq = s.mode === "sequence";
  return {
    mode: s.mode,
    intervalMs: s.clicker.intervalMs,
    button: s.clicker.button,
    clickType: s.clicker.clickType,
    holdMs: s.clicker.holdMs,
    target: s.clicker.target,
    timingJitter: s.timing,
    driftPx: s.drift,
    stop: seq ? s.sequence.stop : s.clicker.stop,
    countdownMs: s.countdownMs,
    steps: s.sequence.steps.map(({ id: _id, ...rest }) => rest as Step),
    // Always sent, so recordings can be merged in the same window frame.
    anchor: s.sequence.anchor,
    useAnchor: s.sequence.useAnchor,
    failsafe: s.settings.failsafe,
  };
}

export const isLive = (e: EngineState) => e === "running" || e === "countdown";
export { withIds };
