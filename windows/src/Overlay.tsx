import { useEffect, useState } from "react";
import { on } from "./lib/bridge";
import { fmtCount, fmtElapsed } from "./lib/format";

type Mode = "recording" | "running";

/**
 * Click-through window over one monitor while recording or running: a soft glow on the
 * screen edges and a small status pill at the top. Never takes focus or clicks.
 */
export function Overlay() {
  const params = new URLSearchParams(location.hash.split("?")[1] ?? "");
  const [mode, setMode] = useState<Mode>((params.get("mode") as Mode) || "running");
  const [count, setCount] = useState(0);
  const [elapsed, setElapsed] = useState(0);
  const [countdown, setCountdown] = useState(0);
  const toggleKey = params.get("toggle") || "F6";
  const recordKey = params.get("record") || "F9";

  useEffect(() => {
    document.documentElement.classList.add("picker"); // transparent page
    const offs = [
      on("cadence://overlay", (m) => setMode(m as Mode)),
      on("cadence://record-progress", (n) => setCount(n)),
      on("cadence://tick", (t) => {
        setCount(t.clicks);
        setElapsed(t.elapsedMs);
      }),
      on("cadence://state", (p) => setCountdown(p.state === "countdown" ? Math.ceil(p.remainingMs / 1000) : 0)),
    ];
    return () => offs.forEach((p) => p.then((off) => off()));
  }, []);

  const rec = mode === "recording";
  const rgb = rec ? "255,90,110" : "255,138,54";

  return (
    <div className="pointer-events-none fixed inset-0 select-none">
      {/* edge glow */}
      <div
        className="absolute inset-0"
        style={{
          boxShadow: `inset 0 0 0 2px rgba(${rgb},0.55), inset 0 0 48px rgba(${rgb},0.20), inset 0 0 160px rgba(${rgb},0.07)`,
          animation: "overlay-breathe 2.8s ease-in-out infinite",
        }}
      />
      {/* status pill */}
      <div className="absolute top-3 left-1/2 flex -translate-x-1/2 items-center gap-2.5 rounded-full border border-white/10 bg-[#120f17]/80 py-1.5 pr-3.5 pl-3 text-[12px] text-[#F5F4F4] shadow-[0_8px_30px_-10px_rgba(0,0,0,0.8)] backdrop-blur-md">
        <span className="relative size-2 rounded-full" style={{ background: `rgb(${rgb})`, boxShadow: `0 0 10px rgb(${rgb})` }}>
          <span className="absolute inset-0 animate-ping rounded-full opacity-60" style={{ background: `rgb(${rgb})` }} />
        </span>
        <span className="font-medium">{rec ? "Recording" : countdown > 0 ? `Starting in ${countdown}` : "Running"}</span>
        <span className="num text-[#9A93AD]">
          {rec ? `${fmtCount(count)} ${count === 1 ? "event" : "events"}` : `${fmtCount(count)} clicks · ${fmtElapsed(elapsed)}`}
        </span>
        <span className="text-[#6B6480]">·</span>
        <span className="text-[#9A93AD]">
          <kbd className="num rounded-[5px] border border-white/15 bg-white/[0.06] px-1 text-[11px] text-[#ADA0F5]">{rec ? recordKey : toggleKey}</kbd> to stop
        </span>
      </div>
    </div>
  );
}
