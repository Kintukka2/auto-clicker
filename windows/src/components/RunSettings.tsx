import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { ChevronDown } from "lucide-react";
import { useState, type ReactNode } from "react";
import { useStore } from "../lib/store";
import type { StopRule } from "../lib/types";
import { Chip, NumberField, Panel, Segmented, Slider } from "./ui";

type RowKey = "stop" | "delay" | "timing" | "drift";

function stopLabel(stop: StopRule, countLabel: string) {
  if (stop.kind === "never") return "Never";
  if (stop.kind === "count") return `${stop.n.toLocaleString("en-US")} ${countLabel}`;
  const s = stop.ms / 1000;
  return s >= 60 ? `${+(s / 60).toFixed(1)} min` : `${+s.toFixed(1)} s`;
}

/**
 * One card for everything about how a run behaves. Each row shows its value; click a row
 * to open its control. Same layout as the Android app.
 */
export function RunSettings({ stop, onStop, countLabel }: { stop: StopRule; onStop: (s: StopRule) => void; countLabel: string }) {
  const timing = useStore((s) => s.timing);
  const drift = useStore((s) => s.drift);
  const countdownMs = useStore((s) => s.countdownMs);
  const setAll = useStore((s) => s.set);
  const [open, setOpen] = useState<RowKey | null>(null);
  const pct = Math.round(timing * 100);
  const toggle = (k: RowKey) => setOpen((o) => (o === k ? null : k));

  return (
    <Panel title="Run settings">
      <div className="-mx-1 flex flex-col divide-y divide-hairline">
        <Row label="Stop after" value={stopLabel(stop, countLabel)} open={open === "stop"} onToggle={() => toggle("stop")}>
          <div className="flex items-center gap-3">
            <div className="w-[260px]">
              <Segmented
                label="Stop condition"
                value={stop.kind}
                onChange={(k) => onStop(k === "never" ? { kind: "never" } : k === "count" ? { kind: "count", n: 100 } : { kind: "time", ms: 60_000 })}
                options={[
                  { value: "never", label: "Never" },
                  { value: "count", label: countLabel[0].toUpperCase() + countLabel.slice(1) },
                  { value: "time", label: "Time" },
                ]}
              />
            </div>
            {stop.kind === "count" && (
              <div className="w-36">
                <NumberField value={stop.n} min={1} max={1e9} suffix={countLabel} onChange={(n) => onStop({ kind: "count", n })} />
              </div>
            )}
            {stop.kind === "time" && (
              <div className="w-36">
                <NumberField value={+(stop.ms / 1000).toFixed(1)} min={0.1} max={86_400} step={0.1} suffix="s" onChange={(v) => onStop({ kind: "time", ms: Math.round(v * 1000) })} />
              </div>
            )}
          </div>
        </Row>

        <Row label="Start delay" value={countdownMs === 0 ? "None" : `${countdownMs / 1000} s`} open={open === "delay"} onToggle={() => toggle("delay")}>
          <div className="flex items-center gap-3">
            <div className="flex gap-1.5">
              {[0, 3, 5, 10].map((s) => (
                <Chip key={s} active={countdownMs === s * 1000} onClick={() => setAll({ countdownMs: s * 1000 })}>
                  {s === 0 ? "None" : `${s} s`}
                </Chip>
              ))}
            </div>
            <span className="text-[12px] text-muted">Time to switch to the target window.</span>
          </div>
        </Row>

        <Row label="Timing variation" value={pct === 0 ? "Exact" : `±${pct}%`} open={open === "timing"} onToggle={() => toggle("timing")}>
          <Slider label="Timing variation" value={timing} min={0} max={0.5} step={0.01} onChange={(v) => setAll({ timing: v })} />
          <p className="mt-2 text-[12px] text-muted">
            {pct === 0 ? "Every delay is exactly as set." : `Each delay lands within ${pct}% either side of its value.`}
          </p>
        </Row>

        <Row label="Position drift" value={drift === 0 ? "Exact" : `${drift} px`} open={open === "drift"} onToggle={() => toggle("drift")}>
          <Slider label="Position drift" value={drift} min={0} max={20} step={1} onChange={(v) => setAll({ drift: v })} />
          <p className="mt-2 text-[12px] text-muted">{drift === 0 ? "Every click hits the exact pixel." : `Clicks land up to ${drift} px from the point.`}</p>
        </Row>
      </div>
    </Panel>
  );
}

function Row({ label, value, open, onToggle, children }: { label: string; value: string; open: boolean; onToggle: () => void; children: ReactNode }) {
  return (
    <div>
      <button
        onClick={onToggle}
        aria-expanded={open}
        className="flex h-11 w-full cursor-pointer items-center gap-3 rounded-[10px] px-1 text-left transition-colors hover:bg-white/[0.02]"
      >
        <span className="flex-1 text-[13px] text-text">{label}</span>
        <span className="num text-[13px] text-violet-300">{value}</span>
        <ChevronDown className={clsx("size-4 text-faint transition-transform duration-200", open && "rotate-180")} />
      </button>
      <AnimatePresence initial={false}>
        {open && (
          <motion.div
            initial={{ height: 0, opacity: 0 }}
            animate={{ height: "auto", opacity: 1 }}
            exit={{ height: 0, opacity: 0 }}
            transition={{ duration: 0.18, ease: [0.2, 0.8, 0.2, 1] }}
            className="overflow-hidden"
          >
            <div className="px-1 pt-1 pb-3">{children}</div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}
