import clsx from "clsx";
import { useEffect, useRef, useState } from "react";
import { fmtCount, fmtCps, fmtElapsed } from "../lib/format";
import { isLive, useStore } from "../lib/store";
import { useAnimatedNumber } from "./ui";

/** Big monospace numbers: clicks, live CPS, elapsed — plus a tiny CPS sparkline. */
export function Readout({ compact }: { compact?: boolean }) {
  const tick = useStore((s) => s.tick);
  const engine = useStore((s) => s.engine);
  const mode = useStore((s) => s.mode);
  const live = isLive(engine);
  const cps = useAnimatedNumber(tick.cps, 300);

  const [hist, setHist] = useState<number[]>([]);
  const last = useRef(0);
  useEffect(() => {
    if (engine !== "running") return;
    const now = performance.now();
    if (now - last.current < 120) return;
    last.current = now;
    setHist((h) => [...h.slice(-59), tick.cps]);
  }, [tick, engine]);
  useEffect(() => {
    if (engine === "countdown") setHist([]);
  }, [engine]);

  const cells = [
    { k: "Clicks", v: fmtCount(tick.clicks) },
    mode === "sequence" ? { k: "Loops", v: fmtCount(tick.cycles) } : { k: "Clicks / s", v: fmtCps(cps) },
    { k: "Elapsed", v: fmtElapsed(tick.elapsedMs) },
  ];

  return (
    <div className={clsx("panel w-full", compact ? "p-3" : "p-4")}>
      <div className="grid grid-cols-3 divide-x divide-hairline">
        {cells.map((c) => (
          <div key={c.k} className="flex flex-col items-center gap-0.5 px-2">
            <span className="label">{c.k}</span>
            <span
              className={clsx(
                "num font-medium tracking-tight transition-colors duration-300",
                compact ? "text-[20px]" : "text-[26px]",
                live ? "text-text" : "text-text/80",
              )}
            >
              {c.v}
            </span>
          </div>
        ))}
      </div>
      {!compact && <Spark data={hist} live={live} />}
    </div>
  );
}

function Spark({ data, live }: { data: number[]; live: boolean }) {
  const w = 300;
  const h = 34;
  const max = Math.max(1, ...data) * 1.15;
  const pts = data.map((v, i) => [(i / 59) * w, h - (v / max) * (h - 4) - 2] as const);
  const d = pts.map(([x, y], i) => `${i ? "L" : "M"}${x.toFixed(1)},${y.toFixed(1)}`).join(" ");
  return (
    <svg viewBox={`0 0 ${w} ${h}`} className="mt-3 h-[34px] w-full" preserveAspectRatio="none" aria-hidden>
      <defs>
        <linearGradient id="spark" x1="0" x2="1">
          <stop offset="0" stopColor="#7B5CF0" />
          <stop offset="1" stopColor={live ? "#FF8A36" : "#AE63F0"} />
        </linearGradient>
        <linearGradient id="sparkfill" x1="0" x2="0" y1="0" y2="1">
          <stop offset="0" stopColor="#7B5CF0" stopOpacity="0.25" />
          <stop offset="1" stopColor="#7B5CF0" stopOpacity="0" />
        </linearGradient>
      </defs>
      <line x1="0" x2={w} y1={h - 1} y2={h - 1} stroke="rgba(255,255,255,0.06)" />
      {pts.length > 1 && (
        <>
          <path d={`${d} L${pts[pts.length - 1][0]},${h} L0,${h} Z`} fill="url(#sparkfill)" />
          <path d={d} fill="none" stroke="url(#spark)" strokeWidth="1.6" vectorEffect="non-scaling-stroke" />
        </>
      )}
    </svg>
  );
}
