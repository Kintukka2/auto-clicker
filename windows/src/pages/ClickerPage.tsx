import { Crosshair, MousePointer2 } from "lucide-react";
import { useState } from "react";
import { pick } from "../lib/actions";
import { cpsOf, fmtCps } from "../lib/format";
import { useStore } from "../lib/store";
import type { Button, ClickType, StopRule } from "../lib/types";
import { ClickerHeader } from "../components/SequenceHeader";
import { Chip, Field, NumberField, Panel, Segmented, Slider } from "../components/ui";

const INTERVAL_PRESETS = [1000, 250, 100, 50, 20, 10];

export function ClickerPage() {
  const c = useStore((s) => s.clicker);
  const set = useStore((s) => s.setClicker);
  const [unit, setUnit] = useState<"ms" | "cps">("ms");
  const cps = cpsOf(c.intervalMs);

  return (
    <div className="flex flex-col gap-3">
      <ClickerHeader />
      <Panel
        title="Interval"
        right={
          <Segmented
            size="sm"
            label="Interval unit"
            value={unit}
            onChange={setUnit}
            options={[
              { value: "ms", label: "ms" },
              { value: "cps", label: "per second" },
            ]}
          />
        }
      >
        {unit === "ms" ? (
          <NumberField big value={c.intervalMs} min={1} max={3_600_000} step={1} suffix="ms" onChange={(v) => set({ intervalMs: v })} />
        ) : (
          <NumberField
            big
            value={+cps.toFixed(2)}
            min={0.01}
            max={1000}
            step={0.01}
            suffix="clicks / s"
            onChange={(v) => set({ intervalMs: Math.max(1, Math.round(1000 / v)) })}
          />
        )}
        <div className="mt-3 flex flex-wrap items-center gap-1.5">
          {INTERVAL_PRESETS.map((ms) => (
            <Chip key={ms} active={c.intervalMs === ms} onClick={() => set({ intervalMs: ms })}>
              {ms >= 1000 ? `${ms / 1000} s` : `${ms} ms`}
            </Chip>
          ))}
          <span className="ml-auto text-[12px] text-muted">
            {unit === "ms" ? (
              <>
                <span className="num text-text">{fmtCps(cps)}</span> clicks per second
              </>
            ) : (
              <>
                one click every <span className="num text-text">{c.intervalMs}</span> ms
              </>
            )}
          </span>
        </div>
        {c.intervalMs < 10 && (
          <p className="mt-2 text-[12px] text-ember">
            Below 10 ms many apps drop clicks. Cadence will try, but expect the real rate to be lower.
          </p>
        )}
      </Panel>

      <Panel title="Click">
        <div className="grid grid-cols-2 gap-3">
          <Field label="Button">
            <Segmented<Button>
              label="Mouse button"
              value={c.button}
              onChange={(button) => set({ button })}
              options={[
                { value: "left", label: "Left" },
                { value: "right", label: "Right" },
                { value: "middle", label: "Middle" },
              ]}
            />
          </Field>
          <Field label="Type">
            <Segmented<ClickType>
              label="Click type"
              value={c.clickType}
              onChange={(clickType) => set({ clickType })}
              options={[
                { value: "single", label: "Single" },
                { value: "double", label: "Double" },
                { value: "hold", label: "Hold" },
              ]}
            />
          </Field>
        </div>
        {c.clickType === "hold" && (
          <div className="mt-3 w-40">
            <NumberField label="Hold for" value={c.holdMs} min={1} max={600_000} suffix="ms" onChange={(holdMs) => set({ holdMs })} />
          </div>
        )}
      </Panel>

      <Panel title="Where">
        <Segmented
          label="Click location"
          value={c.target.kind}
          onChange={(k) =>
            set({ target: k === "cursor" ? { kind: "cursor" } : { kind: "point", x: 960, y: 540, ...(c.target.kind === "point" ? c.target : {}) } })
          }
          options={[
            { value: "cursor", label: <><MousePointer2 className="size-3.5" /> Wherever the cursor is</> },
            { value: "point", label: <><Crosshair className="size-3.5" /> A fixed point</> },
          ]}
        />
        {c.target.kind === "point" ? (
          <div className="mt-3 flex items-end gap-2">
            <NumberField label="X" width="w-28" value={c.target.x} min={-32000} max={32000} suffix="px" onChange={(x) => set({ target: { ...(c.target as { kind: "point"; x: number; y: number }), x } })} />
            <NumberField label="Y" width="w-28" value={c.target.y} min={-32000} max={32000} suffix="px" onChange={(y) => set({ target: { ...(c.target as { kind: "point"; x: number; y: number }), y } })} />
            <button
              onClick={() => pick({ kind: "clicker" })}
              className="flex h-9 cursor-pointer items-center gap-2 rounded-[10px] border border-violet-500/50 bg-violet-500/15 px-3 text-[13px] font-medium text-violet-300 transition-colors duration-150 hover:bg-violet-500/25"
            >
              <Crosshair className="size-4" /> Pick on screen
            </button>
          </div>
        ) : (
          <p className="mt-3 text-[12px] text-muted">Clicks land under the mouse. Move it while running to click somewhere else.</p>
        )}
      </Panel>

      <StopPanel stop={c.stop} onChange={(stop) => set({ stop })} countLabel="clicks" />
      <FeelPanel />
    </div>
  );
}

export function StopPanel({ stop, onChange, countLabel }: { stop: StopRule; onChange: (s: StopRule) => void; countLabel: string }) {
  return (
    <Panel title="Stop after">
      <div className="flex items-center gap-3">
        <div className="w-[260px]">
          <Segmented
            label="Stop condition"
            value={stop.kind}
            onChange={(k) =>
              onChange(k === "never" ? { kind: "never" } : k === "count" ? { kind: "count", n: 100 } : { kind: "time", ms: 60_000 })
            }
            options={[
              { value: "never", label: "Never" },
              { value: "count", label: countLabel[0].toUpperCase() + countLabel.slice(1) },
              { value: "time", label: "Time" },
            ]}
          />
        </div>
        {stop.kind === "count" && (
          <div className="w-36">
            <NumberField value={stop.n} min={1} max={1e9} suffix={countLabel} onChange={(n) => onChange({ kind: "count", n })} />
          </div>
        )}
        {stop.kind === "time" && (
          <div className="w-36">
            <NumberField value={+(stop.ms / 1000).toFixed(1)} min={0.1} max={86_400} step={0.1} suffix="s" onChange={(v) => onChange({ kind: "time", ms: Math.round(v * 1000) })} />
          </div>
        )}
        {stop.kind === "never" && <span className="text-[12px] text-muted">Runs until you stop it.</span>}
      </div>
    </Panel>
  );
}

export function FeelPanel() {
  const timing = useStore((s) => s.timing);
  const drift = useStore((s) => s.drift);
  const countdownMs = useStore((s) => s.countdownMs);
  const setAll = useStore((s) => s.set);
  const pct = Math.round(timing * 100);
  return (
    <Panel title="Feel" hint="Make runs less mechanical">
      <div className="grid grid-cols-2 gap-6">
        <div className="flex flex-col gap-2">
          <div className="flex items-center justify-between">
            <span className="label">Timing variation</span>
            <span className="num text-[13px] text-violet-300">{pct === 0 ? "Exact" : `±${pct}%`}</span>
          </div>
          <Slider label="Timing variation" value={timing} min={0} max={0.5} step={0.01} onChange={(v) => setAll({ timing: v })} />
          <p className="text-[12px] text-muted">
            {pct === 0 ? "Every delay is exactly as set." : `Each delay lands within ${pct}% either side of its value.`}
          </p>
        </div>
        <div className="flex flex-col gap-2">
          <div className="flex items-center justify-between">
            <span className="label">Position drift</span>
            <span className="num text-[13px] text-violet-300">{drift === 0 ? "Exact" : `${drift} px`}</span>
          </div>
          <Slider label="Position drift" value={drift} min={0} max={20} step={1} onChange={(v) => setAll({ drift: v })} />
          <p className="text-[12px] text-muted">
            {drift === 0 ? "Every click hits the exact pixel." : `Clicks land up to ${drift} px from the point.`}
          </p>
        </div>
      </div>
      <div className="mt-4 flex items-center justify-between gap-4 border-t border-hairline pt-3">
        <div>
          <span className="label">Start delay</span>
          <p className="text-[12px] text-muted">Time to switch to the target window.</p>
        </div>
        <div className="flex gap-1.5">
          {[0, 3, 5, 10].map((s) => (
            <Chip key={s} active={countdownMs === s * 1000} onClick={() => setAll({ countdownMs: s * 1000 })}>
              {s === 0 ? "None" : `${s} s`}
            </Chip>
          ))}
        </div>
      </div>
    </Panel>
  );
}
