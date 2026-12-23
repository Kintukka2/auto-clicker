import * as Tooltip from "@radix-ui/react-tooltip";
import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { Maximize2, Play, Square } from "lucide-react";
import { useEffect } from "react";
import { toast, Toaster } from "sonner";
import { applyPick, applyRecording, beginRecord, pushConfig, toggle } from "./lib/actions";
import { api, appWindow, inTauri, on } from "./lib/bridge";
import { fmtCount, fmtCps, fmtElapsed } from "./lib/format";
import { play } from "./lib/sound";
import { isLive, useStore } from "./lib/store";
import { Core } from "./components/Core";
import { Palette } from "./components/Palette";
import { RecordAskDialog } from "./components/Dialogs";
import { Readout } from "./components/Readout";
import { Mark, Rail, TitleBar } from "./components/Shell";
import { Kbd } from "./components/ui";
import { ClickerPage } from "./pages/ClickerPage";
import { PresetsPage } from "./pages/PresetsPage";
import { SequencePage } from "./pages/SequencePage";
import { SettingsPage } from "./pages/SettingsPage";

async function setMini(mini: boolean) {
  useStore.getState().set({ mini });
  const w = await appWindow();
  if (!w) return;
  const { LogicalSize } = await import("@tauri-apps/api/dpi");
  if (mini) {
    await w.setMinSize(new LogicalSize(320, 108));
    await w.setSize(new LogicalSize(380, 116));
    await w.setAlwaysOnTop(true);
  } else {
    await w.setSize(new LogicalSize(1040, 700));
    await w.setMinSize(new LogicalSize(820, 600));
    await w.setAlwaysOnTop(useStore.getState().settings.alwaysOnTop);
  }
}

function useEngineEvents() {
  useEffect(() => {
    let lastSec = -1;
    const offs = [
      on("cadence://state", (p) => {
        const s = useStore.getState();
        const prev = s.engine;
        s.set({ engine: p.state, remainingMs: p.remainingMs });
        if (p.state === "countdown") {
          const sec = Math.ceil(p.remainingMs / 1000);
          if (sec !== lastSec) {
            lastSec = sec;
            play("tick");
          }
          if (prev === "idle") s.set({ tick: { clicks: 0, cycles: 0, elapsedMs: 0, cps: 0, step: null } });
        }
        if (p.state === "running" && prev !== "running") {
          lastSec = -1;
          play("start");
          if (prev === "idle") s.set({ tick: { clicks: 0, cycles: 0, elapsedMs: 0, cps: 0, step: null } });
        }
        if (p.state === "idle" && (prev === "running" || prev === "countdown")) {
          const t = useStore.getState().tick;
          s.set({ lastRun: { ...t, reason: p.reason, mode: s.mode } });
          if (p.reason === "error") {
            play("error");
            toast.error(p.message ?? "Something went wrong.");
          } else {
            play("stop");
            if (p.reason === "failsafe") toast.warning(p.message ?? "Stopped by the corner stop.");
            if (p.reason === "done") toast.success(`Done · ${fmtCount(t.clicks)} clicks in ${fmtElapsed(t.elapsedMs)}.`);
          }
        }
        if (p.state === "idle" && p.reason === "error" && prev === "idle") {
          play("error");
          toast.error(p.message ?? "Something went wrong.");
        }
      }),
      on("cadence://tick", (t) => useStore.getState().set({ tick: t })),
      on("cadence://picked", (p) => applyPick(p)),
      on("cadence://record-progress", (n) => useStore.getState().set({ recordCount: n })),
      on("cadence://recorded", (r) => applyRecording(r)),
      on("cadence://hotkey", (k) => {
        if (k === "record-ask") beginRecord();
      }),
    ];
    return () => {
      offs.forEach((p) => p.then((off) => off()));
    };
  }, []);
}

function useSync() {
  // Keep the engine's copy of the config fresh so the global hotkey runs what you see.
  useEffect(() => {
    // Pushed immediately (no timer): timers stall while the window is minimized, which
    // left the engine holding an old sequence after a recording.
    void pushConfig();
    const unsub = useStore.subscribe((s, p) => {
      if (
        s.clicker !== p.clicker ||
        s.sequence !== p.sequence ||
        s.mode !== p.mode ||
        s.timing !== p.timing ||
        s.drift !== p.drift ||
        s.countdownMs !== p.countdownMs ||
        s.settings.failsafe !== p.settings.failsafe
      )
        void pushConfig();
    });
    return unsub;
  }, []);

  const hotkeys = useStore((s) => s.settings.hotkeys);
  useEffect(() => {
    api.setHotkeys(hotkeys).catch((e) => toast.error(String(e)));
  }, [hotkeys]);

  const overlay = useStore((s) => s.settings.overlay !== false);
  useEffect(() => {
    api.setOverlayEnabled(overlay).catch(() => {});
  }, [overlay]);

  const pinned = useStore((s) => s.settings.alwaysOnTop);
  const mini = useStore((s) => s.mini);
  useEffect(() => {
    if (!mini) appWindow().then((w) => w?.setAlwaysOnTop(pinned));
  }, [pinned, mini]);

  const reduce = useStore((s) => s.settings.reduceMotion);
  useEffect(() => {
    document.documentElement.classList.toggle("reduce-motion", reduce);
  }, [reduce]);
}

function useKeys() {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const s = useStore.getState();
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        s.set({ paletteOpen: !s.paletteOpen });
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        if (s.page === "clicker" || s.page === "sequence") {
          const p = s.page === "sequence" ? s.saveSequence() : s.saveClicker();
          play("save");
          toast.success(`Saved “${p.name}” to Presets.`);
        }
      }
      if ((e.ctrlKey || e.metaKey) && ["1", "2", "3", "4"].includes(e.key)) {
        e.preventDefault();
        s.setPage((["clicker", "sequence", "presets", "settings"] as const)[+e.key - 1]);
      }
      // In the browser preview there is no global hotkey, so mirror it here.
      if (!inTauri && e.key === s.settings.hotkeys.toggle) {
        e.preventDefault();
        toggle();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
}

export default function App() {
  useEngineEvents();
  useSync();
  useKeys();
  const page = useStore((s) => s.page);
  const engine = useStore((s) => s.engine);
  const mini = useStore((s) => s.mini);
  const live = isLive(engine);

  return (
    <Tooltip.Provider>
      <div className={clsx("relative flex h-full flex-col overflow-hidden", live && "running")}>
        <div className="backdrop" />
        {mini ? (
          <MiniHud />
        ) : (
          <>
            <TitleBar onMini={() => setMini(true)} />
            <div className="relative flex min-h-0 flex-1">
              <Rail />
              <main className="min-w-0 flex-1 overflow-y-auto p-4">
                {/* No exit wait: the new page appears at once and fades in. */}
                <motion.div
                    key={page}
                    initial={{ opacity: 0, y: 4 }}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{ duration: 0.14, ease: [0.2, 0.8, 0.2, 1] }}
                  >
                    {page === "clicker" && <ClickerPage />}
                    {page === "sequence" && <SequencePage />}
                    {page === "presets" && <PresetsPage />}
                    {page === "settings" && <SettingsPage />}
                  </motion.div>
              </main>
              {(page === "clicker" || page === "sequence") && <RunColumn />}
            </div>
          </>
        )}
        <Palette onMini={() => setMini(true)} />
        <RecordAskDialog />
        <Toaster
          position="bottom-center"
          offset={20}
          theme="dark"
          toastOptions={{
            style: {
              background: "#1A1622",
              border: "1px solid rgba(255,255,255,0.1)",
              color: "#F5F4F4",
              fontFamily: "var(--font-sans)",
              fontSize: 13,
            },
          }}
        />
      </div>
    </Tooltip.Provider>
  );
}

function RunColumn() {
  const mode = useStore((s) => s.mode);
  const engine = useStore((s) => s.engine);
  const failsafe = useStore((s) => s.settings.failsafe);
  const lastRun = useStore((s) => s.lastRun);
  const steps = useStore((s) => s.sequence.steps.length);
  const interval = useStore((s) => s.clicker.intervalMs);
  const live = isLive(engine);

  return (
    <aside className="flex w-[340px] shrink-0 flex-col items-center gap-4 border-l border-hairline p-4">
      <div className="flex w-full items-center justify-between">
        <span className="label">Runs</span>
        <span className="text-[12px] text-muted">
          {mode === "clicker" ? (
            <>Clicker · <span className="num text-violet-300">{interval} ms</span></>
          ) : (
            <>Sequence · <span className="num text-violet-300">{steps} steps</span></>
          )}
        </span>
      </div>
      <div className="flex flex-1 flex-col items-center justify-center gap-3">
        <Core onToggle={toggle} size={176} />
        {/* Live numbers only while running; otherwise a one-line summary of the last run. */}
        {!live && engine !== "recording" && lastRun && lastRun.clicks > 0 && (
          <div className="flex h-8 items-center gap-2 rounded-full border border-hairline bg-white/[0.03] px-3.5 text-[12px] text-muted">
            Last run
            <span className="num text-text">
              {fmtCount(lastRun.clicks)} clicks · {fmtElapsed(lastRun.elapsedMs)}
            </span>
          </div>
        )}
      </div>
      <AnimatePresence initial={false}>
        {live && (
          <motion.div className="w-full" initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 8 }} transition={{ duration: 0.18 }}>
            <Readout />
          </motion.div>
        )}
      </AnimatePresence>
      <p className="text-center text-[12px] leading-relaxed text-faint">
        {engine === "recording"
          ? "Recording clicks and keys. Press the record key again to stop."
          : failsafe
            ? "Stop any time: press the hotkey or move the mouse to the top-left corner."
            : "Stop any time with the hotkey."}
      </p>
    </aside>
  );
}

function MiniHud() {
  const engine = useStore((s) => s.engine);
  const tick = useStore((s) => s.tick);
  const mode = useStore((s) => s.mode);
  const hotkey = useStore((s) => s.settings.hotkeys.toggle);
  const live = isLive(engine);
  return (
    <div data-tauri-drag-region className="relative flex h-full items-center gap-3 px-3">
      <button
        onClick={toggle}
        aria-label={live ? "Stop" : "Start"}
        className={clsx(
          "grid size-14 shrink-0 cursor-pointer place-items-center rounded-full transition-[box-shadow] duration-300",
          live
            ? "bg-[#1b1220] shadow-[inset_0_0_0_1.5px_rgba(255,138,54,0.6),0_0_30px_-6px_rgba(255,138,54,0.7)]"
            : "bg-[#17122a] shadow-[inset_0_0_0_1.5px_rgba(173,160,245,0.4),0_0_30px_-8px_rgba(123,92,240,0.8)]",
        )}
      >
        {live ? <Square className="size-5 fill-ember text-ember" /> : <Play className="ml-0.5 size-6 fill-violet-300 text-violet-300" />}
      </button>
      <div data-tauri-drag-region className="flex min-w-0 flex-1 flex-col">
        <div data-tauri-drag-region className="flex items-center gap-1.5 text-[11px] text-faint">
          <Mark className="size-3" />
          <span data-tauri-drag-region className="uppercase tracking-[0.09em]">{mode}</span>
          <span className="ml-auto flex items-center gap-1"><Kbd>{hotkey}</Kbd></span>
        </div>
        <div data-tauri-drag-region className="num flex items-baseline gap-3">
          <span className={clsx("text-[26px] font-medium tracking-tight", live ? "text-text" : "text-text/80")}>{fmtCount(tick.clicks)}</span>
          <span className="text-[12px] text-muted">{fmtCps(tick.cps)}/s</span>
          <span className="text-[12px] text-muted">{fmtElapsed(tick.elapsedMs)}</span>
        </div>
      </div>
      <button onClick={() => setMini(false)} aria-label="Exit mini mode" className="grid size-8 cursor-pointer place-items-center rounded-[9px] text-muted transition-colors hover:bg-white/[0.06] hover:text-text">
        <Maximize2 className="size-4" />
      </button>
    </div>
  );
}
