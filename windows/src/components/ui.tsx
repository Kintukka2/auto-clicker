import * as RSlider from "@radix-ui/react-slider";
import * as RSwitch from "@radix-ui/react-switch";
import * as Tooltip from "@radix-ui/react-tooltip";
import clsx from "clsx";
import { motion } from "motion/react";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";

export function Panel({ title, hint, right, children, className }: {
  title?: ReactNode;
  hint?: ReactNode;
  right?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section className={clsx("panel p-4", className)}>
      {(title || right) && (
        <header className="mb-3 flex items-center justify-between gap-3">
          <div className="flex items-baseline gap-2">
            {title && <h2 className="label">{title}</h2>}
            {hint && <span className="text-[12px] text-faint">{hint}</span>}
          </div>
          {right}
        </header>
      )}
      {children}
    </section>
  );
}

export function Segmented<T extends string>({ value, onChange, options, size = "md", label }: {
  value: T;
  onChange: (v: T) => void;
  options: { value: T; label: ReactNode; title?: string }[];
  size?: "sm" | "md";
  label: string;
}) {
  const id = useId();
  return (
    <div
      role="radiogroup"
      aria-label={label}
      className="relative flex rounded-[10px] border border-hairline bg-surface-2/70 p-[3px]"
    >
      {options.map((o) => {
        const active = o.value === value;
        return (
          <button
            key={o.value}
            role="radio"
            aria-checked={active}
            title={o.title}
            onClick={() => onChange(o.value)}
            className={clsx(
              "relative z-0 flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-[8px] px-3 font-medium whitespace-nowrap transition-colors duration-150",
              size === "sm" ? "h-7 text-[12px]" : "h-8 text-[13px]",
              active ? "text-text" : "text-muted hover:text-text",
            )}
          >
            {active && (
              <motion.span
                layoutId={`seg-${id}`}
                transition={{ type: "spring", stiffness: 520, damping: 40 }}
                className="absolute inset-0 -z-10 rounded-[8px] border border-hairline-strong bg-[linear-gradient(180deg,rgba(123,92,240,0.28),rgba(73,50,160,0.22))] shadow-[0_0_18px_-6px_rgba(123,92,240,0.7)]"
              />
            )}
            {o.label}
          </button>
        );
      })}
    </div>
  );
}

export function Chip({ active, onClick, children, title }: {
  active?: boolean;
  onClick?: () => void;
  children: ReactNode;
  title?: string;
}) {
  return (
    <button
      onClick={onClick}
      title={title}
      className={clsx(
        "num h-7 cursor-pointer rounded-full border px-2.5 text-[12px] transition-colors duration-150",
        active
          ? "border-violet-500/60 bg-violet-500/15 text-violet-300"
          : "border-hairline text-muted hover:border-hairline-strong hover:text-text",
      )}
    >
      {children}
    </button>
  );
}

/**
 * Numeric field. Drag horizontally on the label to scrub the value (Shift = fine),
 * arrow keys step it, and typing commits on blur/Enter.
 */
export function NumberField({ label, value, onChange, min = 0, max = 1e9, step = 1, suffix, width = "w-full", big }: {
  label?: string;
  value: number;
  onChange: (v: number) => void;
  min?: number;
  max?: number;
  step?: number;
  suffix?: string;
  width?: string;
  big?: boolean;
}) {
  const [draft, setDraft] = useState<string | null>(null);
  const clamp = (v: number) => Math.min(max, Math.max(min, v));
  const drag = useRef<{ x: number; v: number } | null>(null);
  const id = useId();

  const commit = (s: string) => {
    const n = Number(s.replace(/[^0-9.\-]/g, ""));
    if (Number.isFinite(n) && s.trim() !== "") onChange(clamp(Math.round(n / step) * step));
    setDraft(null);
  };

  return (
    <div className={clsx("flex flex-col gap-1", width)}>
      {label && (
        <label
          htmlFor={id}
          className="label cursor-ew-resize select-none"
          title="Drag to adjust"
          onPointerDown={(e) => {
            drag.current = { x: e.clientX, v: value };
            (e.target as HTMLElement).setPointerCapture(e.pointerId);
          }}
          onPointerMove={(e) => {
            if (!drag.current) return;
            const dx = e.clientX - drag.current.x;
            const k = e.shiftKey ? 0.1 : 1;
            const mag = Math.max(step, Math.abs(drag.current.v) * 0.01);
            onChange(clamp(Math.round((drag.current.v + dx * mag * k) / step) * step));
          }}
          onPointerUp={() => (drag.current = null)}
        >
          {label}
        </label>
      )}
      <div
        className={clsx(
          "group flex items-center rounded-[10px] border border-hairline bg-surface-2/70 px-3 transition-colors duration-150 focus-within:border-violet-500/60 hover:border-hairline-strong",
          big ? "h-14" : "h-9",
        )}
      >
        <input
          id={id}
          type="text"
          inputMode="decimal"
          value={draft ?? String(value)}
          onChange={(e) => setDraft(e.target.value)}
          onBlur={(e) => commit(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter") (e.target as HTMLInputElement).blur();
            if (e.key === "ArrowUp" || e.key === "ArrowDown") {
              e.preventDefault();
              const d = (e.key === "ArrowUp" ? 1 : -1) * step * (e.shiftKey ? 10 : 1);
              onChange(clamp(value + d));
              setDraft(null);
            }
          }}
          className={clsx(
            "num w-full min-w-0 bg-transparent text-text outline-none",
            big ? "text-[28px] font-medium tracking-tight" : "text-[13px]",
          )}
        />
        {suffix && <span className={clsx("num ml-2 shrink-0 text-faint", big ? "text-[14px]" : "text-[12px]")}>{suffix}</span>}
      </div>
    </div>
  );
}

export function Slider({ value, onChange, label, min = 0, max = 1, step = 0.01 }: {
  value: number;
  onChange: (v: number) => void;
  label: string;
  min?: number;
  max?: number;
  step?: number;
}) {
  return (
    <RSlider.Root
      aria-label={label}
      className="relative flex h-6 w-full cursor-pointer touch-none items-center select-none"
      value={[value]}
      min={min}
      max={max}
      step={step}
      onValueChange={(v) => onChange(v[0])}
    >
      <RSlider.Track className="relative h-[6px] grow overflow-hidden rounded-full bg-surface-2 ring-1 ring-hairline">
        <RSlider.Range className="absolute h-full rounded-full bg-[linear-gradient(90deg,#4932A0,#7B5CF0,#AE63F0)]" />
      </RSlider.Track>
      <RSlider.Thumb className="block size-[18px] rounded-full border-2 border-violet-300 bg-bg shadow-[0_0_0_4px_rgba(123,92,240,0.18),0_0_16px_rgba(123,92,240,0.6)] transition-transform duration-150 hover:scale-110 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-300" />
    </RSlider.Root>
  );
}

export function Switch({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <RSwitch.Root
      aria-label={label}
      checked={checked}
      onCheckedChange={onChange}
      className="relative h-[22px] w-[38px] shrink-0 cursor-pointer rounded-full border border-hairline bg-surface-2 transition-colors duration-200 data-[state=checked]:border-violet-500/60 data-[state=checked]:bg-violet-500/40"
    >
      <RSwitch.Thumb className="block size-4 translate-x-[2px] rounded-full bg-muted transition-transform duration-200 ease-out-soft data-[state=checked]:translate-x-[18px] data-[state=checked]:bg-text data-[state=checked]:shadow-[0_0_10px_rgba(173,160,245,0.8)]" />
    </RSwitch.Root>
  );
}

export function Kbd({ children }: { children: ReactNode }) {
  return (
    <kbd className="num inline-flex h-[20px] min-w-[20px] items-center justify-center rounded-[6px] border border-hairline-strong border-b-2 bg-surface-2 px-1.5 text-[11px] text-violet-300">
      {children}
    </kbd>
  );
}

export function IconButton({ label, onClick, children, active, danger, className, shortcut }: {
  label: string;
  onClick?: () => void;
  children: ReactNode;
  active?: boolean;
  danger?: boolean;
  className?: string;
  shortcut?: string;
}) {
  return (
    <Tooltip.Root delayDuration={350}>
      <Tooltip.Trigger asChild>
        <button
          aria-label={label}
          onClick={onClick}
          className={clsx(
            "grid size-8 cursor-pointer place-items-center rounded-[9px] text-muted transition-colors duration-150",
            danger ? "hover:bg-danger/15 hover:text-danger" : "hover:bg-white/[0.06] hover:text-text",
            active && "bg-violet-500/15 text-violet-300",
            className,
          )}
        >
          {children}
        </button>
      </Tooltip.Trigger>
      <Tooltip.Portal>
        <Tooltip.Content
          sideOffset={6}
          className="z-50 flex items-center gap-2 rounded-[8px] border border-hairline-strong bg-surface-2 px-2 py-1 text-[12px] text-text shadow-xl"
        >
          {label}
          {shortcut && <Kbd>{shortcut}</Kbd>}
        </Tooltip.Content>
      </Tooltip.Portal>
    </Tooltip.Root>
  );
}

export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: ReactNode }) {
  return (
    <div className="flex flex-col gap-1.5">
      <span className="label">{label}</span>
      {children}
      {hint && <p className="text-[12px] text-muted">{hint}</p>}
    </div>
  );
}

/** Smoothly counts toward a target number (used by the readout). */
export function useAnimatedNumber(target: number, ms = 220) {
  const [v, setV] = useState(target);
  const from = useRef(target);
  useEffect(() => {
    const start = performance.now();
    const a = from.current;
    let raf = 0;
    const step = (t: number) => {
      const k = Math.min(1, (t - start) / ms);
      const e = 1 - Math.pow(1 - k, 3);
      const cur = a + (target - a) * e;
      setV(cur);
      from.current = cur;
      if (k < 1) raf = requestAnimationFrame(step);
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [target, ms]);
  return v;
}
