import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { Play, Square } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useStore } from "../lib/store";
import { Kbd } from "./ui";

/**
 * The Core: the big round start/stop control. Breathes when idle, counts down when
 * armed, and sends out one ring per click while running (throttled).
 */
export function Core({ onToggle, size = 232 }: { onToggle: () => void; size?: number }) {
  const engine = useStore((s) => s.engine);
  const remaining = useStore((s) => s.remainingMs);
  const clicks = useStore((s) => s.tick.clicks);
  const hotkey = useStore((s) => s.settings.hotkeys.toggle);
  const running = engine === "running";
  const armed = engine === "countdown";
  const live = running || armed;

  // Ripple rings, throttled to ~12/s so very fast clickers stay calm.
  const [rings, setRings] = useState<number[]>([]);
  const lastRing = useRef(0);
  const lastClicks = useRef(clicks);
  useEffect(() => {
    if (!running) {
      lastClicks.current = clicks;
      return;
    }
    if (clicks === lastClicks.current) return;
    lastClicks.current = clicks;
    const now = performance.now();
    if (now - lastRing.current < 83) return;
    lastRing.current = now;
    const id = now;
    setRings((r) => [...r.slice(-6), id]);
    const t = setTimeout(() => setRings((r) => r.filter((x) => x !== id)), 900);
    return () => clearTimeout(t);
  }, [clicks, running]);

  const secs = Math.ceil(remaining / 1000);

  return (
    <div className="relative grid place-items-center" style={{ width: size * 1.5, height: size * 1.5 }}>
      {/* halo */}
      <div
        className={clsx(
          "pointer-events-none absolute rounded-full blur-3xl transition-[background,opacity] duration-500",
          live ? "opacity-100" : "opacity-70",
        )}
        style={{
          width: size * 1.25,
          height: size * 1.25,
          background: live
            ? "radial-gradient(circle, rgba(255,138,54,0.45), rgba(174,99,240,0.28) 45%, transparent 70%)"
            : "radial-gradient(circle, rgba(123,92,240,0.42), rgba(53,35,114,0.25) 50%, transparent 72%)",
          animation: live ? undefined : "breathe 5.5s ease-in-out infinite",
        }}
      />
      {/* orbit track */}
      <div
        className="pointer-events-none absolute rounded-full border border-dashed border-white/[0.07]"
        style={{ width: size * 1.32, height: size * 1.32, animation: "spin-slow 60s linear infinite" }}
      >
        <span
          className={clsx(
            "absolute top-1/2 -right-[5px] size-[9px] -translate-y-1/2 rounded-full transition-colors duration-300",
            live ? "bg-ember shadow-[0_0_12px_#FF8A36]" : "bg-violet-300/70",
          )}
        />
      </div>
      {/* ripples */}
      <AnimatePresence>
        {rings.map((id) => (
          <span
            key={id}
            className="pointer-events-none absolute rounded-full border border-ember/70"
            style={{ width: size, height: size, animation: "ripple 900ms cubic-bezier(.2,.8,.2,1) forwards" }}
          />
        ))}
      </AnimatePresence>

      <motion.button
        onClick={onToggle}
        whileTap={{ scale: 0.97 }}
        aria-label={live ? "Stop" : "Start"}
        className={clsx(
          "group relative z-10 grid cursor-pointer place-items-center rounded-full transition-[box-shadow,background] duration-300",
        )}
        style={{
          width: size,
          height: size,
          background: live
            ? "radial-gradient(120% 120% at 30% 20%, #3a2140 0%, #1b1220 55%, #120d16 100%)"
            : "radial-gradient(120% 120% at 30% 20%, #2b2058 0%, #17122a 55%, #0f0b17 100%)",
          boxShadow: live
            ? "inset 0 0 0 1.5px rgba(255,138,54,0.55), inset 0 0 40px rgba(255,138,54,0.18), 0 20px 60px -20px rgba(255,138,54,0.55)"
            : "inset 0 0 0 1.5px rgba(173,160,245,0.35), inset 0 0 40px rgba(123,92,240,0.18), 0 20px 60px -20px rgba(123,92,240,0.6)",
        }}
      >
        {/* inner ring */}
        <span
          className={clsx(
            "absolute rounded-full border transition-colors duration-300",
            live ? "border-ember/25" : "border-violet-300/15",
          )}
          style={{ inset: size * 0.09 }}
        />
        <AnimatePresence mode="wait" initial={false}>
          {armed ? (
            <motion.span
              key={`c${secs}`}
              initial={{ scale: 1.4, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.7, opacity: 0 }}
              transition={{ duration: 0.25 }}
              className="num text-[64px] font-medium text-ember"
            >
              {secs}
            </motion.span>
          ) : (
            <motion.span
              key={running ? "stop" : "play"}
              initial={{ scale: 0.6, opacity: 0, rotate: running ? -45 : 45 }}
              animate={{ scale: 1, opacity: 1, rotate: 0 }}
              exit={{ scale: 0.6, opacity: 0 }}
              transition={{ type: "spring", stiffness: 420, damping: 26 }}
              className="flex flex-col items-center gap-2"
            >
              {running ? (
                <Square className="size-11 fill-ember text-ember" strokeWidth={1.5} />
              ) : (
                <Play className="ml-1.5 size-12 fill-violet-300 text-violet-300 transition-transform duration-200 group-hover:scale-110" strokeWidth={1.5} />
              )}
            </motion.span>
          )}
        </AnimatePresence>
        <span className="absolute bottom-[19%] flex items-center gap-1.5 text-[12px] text-muted">
          <Kbd>{hotkey}</Kbd>
          {live ? "to stop" : "to start"}
        </span>
      </motion.button>
    </div>
  );
}

export function StatusPill() {
  const engine = useStore((s) => s.engine);
  const remaining = useStore((s) => s.remainingMs);
  const rec = useStore((s) => s.recordCount);
  const map = {
    idle: { text: "Ready", color: "text-lime", dot: "bg-lime" },
    countdown: { text: `Starting in ${Math.ceil(remaining / 1000)}`, color: "text-ember", dot: "bg-ember" },
    running: { text: "Running", color: "text-ember", dot: "bg-ember" },
    recording: { text: `Recording · ${rec} ${rec === 1 ? "event" : "events"}`, color: "text-danger", dot: "bg-danger" },
  } as const;
  const m = map[engine];
  return (
    <div
      role="status"
      aria-live="polite"
      className="flex h-7 items-center gap-2 rounded-full border border-hairline bg-white/[0.03] pr-3 pl-2.5 text-[12px] font-medium"
    >
      <span className={clsx("relative size-2 rounded-full", m.dot)}>
        {engine !== "idle" && <span className={clsx("absolute inset-0 animate-ping rounded-full opacity-60", m.dot)} />}
      </span>
      <span className={m.color}>{m.text}</span>
    </div>
  );
}
