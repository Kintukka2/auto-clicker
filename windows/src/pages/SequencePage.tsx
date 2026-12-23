import { DndContext, PointerSensor, KeyboardSensor, closestCenter, useSensor, useSensors, type DragEndEvent } from "@dnd-kit/core";
import { SortableContext, arrayMove, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { AppWindow, ChevronDown, Clock, Copy, Crosshair, GripVertical, Keyboard, MousePointerClick, Circle, Trash2, Type } from "lucide-react";
import { useEffect, useState } from "react";
import { beginRecord, pick, stopRecording } from "../lib/actions";
import { api } from "../lib/bridge";
import { fmtMs } from "../lib/format";
import { uid, useStore } from "../lib/store";
import type { Button, EditorStep, WindowInfo } from "../lib/types";
import { IconButton, Kbd, Panel, Switch } from "../components/ui";
import { RunSettings } from "../components/RunSettings";
import { SequenceHeader } from "../components/SequenceHeader";

export function SequencePage() {
  const seq = useStore((s) => s.sequence);
  const setSeq = useStore((s) => s.setSequence);
  const setSteps = useStore((s) => s.setSteps);
  const recKey = useStore((s) => s.settings.hotkeys.record);
  const recording = useStore((s) => s.engine === "recording");
  const [openStep, setOpenStep] = useState<string | null>(null);
  const sensors = useSensors(useSensor(PointerSensor, { activationConstraint: { distance: 4 } }), useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }));

  const onDragEnd = (e: DragEndEvent) => {
    if (!e.over || e.active.id === e.over.id) return;
    setSteps((steps) => {
      const from = steps.findIndex((s) => s.id === e.active.id);
      const to = steps.findIndex((s) => s.id === e.over!.id);
      return arrayMove(steps, from, to);
    });
  };

  const add = (step: EditorStep) => setSteps((s) => [...s, step]);
  const total = seq.steps.reduce((t, s) => t + (s.kind === "wait" ? s.ms : s.delayMs) + (s.kind === "click" ? s.holdMs : 0), 0);

  return (
    <div className="flex flex-col gap-3">
      <SequenceHeader />
      <Panel
        title="Steps"
        hint={seq.steps.length ? `${seq.steps.length} steps · one loop ≈ ${fmtMs(total)}` : undefined}
        right={
          <button
            onClick={recording ? stopRecording : beginRecord}
            className="flex h-8 cursor-pointer items-center gap-2 rounded-[9px] border border-danger/40 bg-danger/10 px-3 text-[12px] font-medium text-danger transition-colors duration-150 hover:bg-danger/20"
          >
            {recording ? <span className="size-2.5 rounded-[2px] bg-danger" /> : <Circle className="size-3 fill-danger" />}
            {recording ? "Stop recording" : "Record"} <Kbd>{recKey}</Kbd>
          </button>
        }
      >
        {seq.steps.length === 0 ? (
          <EmptySteps recKey={recKey} />
        ) : (
          <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={onDragEnd}>
            <SortableContext items={seq.steps.map((s) => s.id)} strategy={verticalListSortingStrategy}>
              <ol className="flex flex-col gap-1.5">
                <AnimatePresence initial={false}>
                  {seq.steps.map((s, i) => (
                    <StepRow key={s.id} step={s} index={i} expanded={openStep === s.id} onToggle={() => setOpenStep((o) => (o === s.id ? null : s.id))} />
                  ))}
                </AnimatePresence>
              </ol>
            </SortableContext>
          </DndContext>
        )}
        <div className="mt-3 flex flex-wrap gap-1.5">
          <AddButton icon={<Crosshair className="size-3.5" />} onClick={() => pick({ kind: "new-step" })}>Click (pick)</AddButton>
          <AddButton icon={<MousePointerClick className="size-3.5" />} onClick={() => add({ id: uid(), kind: "click", x: 960, y: 540, button: "left", count: 1, holdMs: 0, delayMs: 250 })}>Click</AddButton>
          <AddButton icon={<Clock className="size-3.5" />} onClick={() => add({ id: uid(), kind: "wait", ms: 500 })}>Wait</AddButton>
          <AddButton icon={<Keyboard className="size-3.5" />} onClick={() => add({ id: uid(), kind: "key", combo: "Enter", delayMs: 100 })}>Key</AddButton>
          <AddButton icon={<Type className="size-3.5" />} onClick={() => add({ id: uid(), kind: "text", text: "", delayMs: 100 })}>Text</AddButton>
          {seq.steps.length > 0 && (
            <button onClick={() => setSeq({ steps: [] })} className="ml-auto h-8 cursor-pointer rounded-[9px] px-3 text-[12px] text-faint transition-colors hover:text-danger">
              Clear all
            </button>
          )}
        </div>
      </Panel>

      <AnchorPanel />
      <RunSettings stop={seq.stop} onStop={(stop) => setSeq({ stop })} countLabel="loops" />
    </div>
  );
}

function EmptySteps({ recKey }: { recKey: string }) {
  return (
    <div className="flex flex-col items-center gap-2 rounded-[12px] border border-dashed border-hairline py-8 text-center">
      <MousePointerClick className="size-6 text-violet-300" />
      <p className="text-[13px] text-text">No steps yet</p>
      <p className="max-w-[340px] text-[12px] text-muted">
        Press <Kbd>{recKey}</Kbd> to record what you do, then press it again to stop. Or add steps by hand below.
      </p>
    </div>
  );
}

function AddButton({ icon, children, onClick }: { icon: React.ReactNode; children: React.ReactNode; onClick: () => void }) {
  return (
    <button
      onClick={onClick}
      className="flex h-8 cursor-pointer items-center gap-1.5 rounded-[9px] border border-hairline px-2.5 text-[12px] text-muted transition-colors duration-150 hover:border-violet-500/50 hover:text-text"
    >
      <span className="text-violet-300">{icon}</span>
      {children}
    </button>
  );
}

const KIND_META = {
  click: { icon: MousePointerClick, label: "Click" },
  wait: { icon: Clock, label: "Wait" },
  key: { icon: Keyboard, label: "Key" },
  text: { icon: Type, label: "Text" },
} as const;

function stepTitle(step: EditorStep) {
  switch (step.kind) {
    case "click": {
      const t = step.holdMs > 0 ? "Hold" : step.count >= 2 ? "Double-click" : "Click";
      return step.button === "left" ? t : `${t} · ${step.button}`;
    }
    case "wait":
      return "Wait";
    case "key":
      return "Key";
    case "text":
      return "Type";
  }
}

function stepDetail(step: EditorStep) {
  switch (step.kind) {
    case "click":
      return `${step.x}, ${step.y}${step.holdMs > 0 ? ` · ${fmtMs(step.holdMs)}` : ""}`;
    case "wait":
      return fmtMs(step.ms);
    case "key":
      return step.combo || "—";
    case "text":
      return step.text ? `“${step.text}”` : "—";
  }
}

function StepRow({ step, index, expanded, onToggle }: { step: EditorStep; index: number; expanded: boolean; onToggle: () => void }) {
  const setSteps = useStore((s) => s.setSteps);
  const engine = useStore((s) => s.engine);
  const current = useStore((s) => s.tick.step);
  const active = engine === "running" && current === index;
  const isNew = useStore((s) => s.newStepIds.includes(step.id));
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id: step.id });
  const update = (patch: Partial<EditorStep>) =>
    setSteps((steps) => steps.map((s) => (s.id === step.id ? ({ ...s, ...patch } as EditorStep) : s)));
  const Icon = KIND_META[step.kind].icon;

  return (
    <motion.li
      ref={setNodeRef}
      layout="position"
      initial={{ opacity: 0, y: -6 }}
      animate={{ opacity: 1, y: 0 }}
      exit={{ opacity: 0, x: -12, transition: { duration: 0.15 } }}
      style={{ transform: CSS.Transform.toString(transform), transition, zIndex: isDragging ? 10 : undefined }}
      className={clsx(
        "group relative rounded-[12px] border bg-surface-2/60 transition-[border-color,background,box-shadow] duration-150",
        isDragging
          ? "border-violet-500/60 shadow-[0_12px_30px_-10px_rgba(123,92,240,0.6)]"
          : active
            ? "border-ember/60 bg-ember/[0.06]"
            : isNew
              ? "border-ember/45 bg-ember/[0.035] shadow-[inset_0_0_0_1px_rgba(255,138,54,0.12)]"
              : expanded
                ? "border-violet-500/40"
                : "border-hairline hover:border-hairline-strong",
      )}
    >
      {isNew && (
        <span className="pointer-events-none absolute -top-[7px] right-3 z-10 rounded-full border border-ember/50 bg-[#1f140f] px-1.5 text-[9.5px] leading-[14px] font-semibold tracking-[0.1em] text-ember">
          NEW
        </span>
      )}
      {active && <span className="absolute top-2 bottom-2 left-0 w-[3px] rounded-full bg-ember shadow-[0_0_10px_#FF8A36]" />}

      {/* Summary row */}
      <div className="flex h-12 items-center gap-2 pr-3 pl-1">
        <button {...attributes} {...listeners} aria-label="Drag to reorder" className="grid h-8 w-5 shrink-0 cursor-grab place-items-center text-faint hover:text-muted active:cursor-grabbing">
          <GripVertical className="size-4" />
        </button>
        <button onClick={onToggle} aria-expanded={expanded} className="flex h-full min-w-0 flex-1 cursor-pointer items-center gap-2.5 text-left">
          <span className="num w-5 shrink-0 text-center text-[12px] text-faint">{String(index + 1).padStart(2, "0")}</span>
          <span className={clsx("grid size-7 shrink-0 place-items-center rounded-[8px]", step.kind === "click" ? "bg-violet-500/15 text-violet-300" : step.kind === "wait" ? "bg-white/[0.05] text-muted" : "bg-orchid/15 text-orchid")}>
            <Icon className="size-3.5" />
          </span>
          <span className="w-[96px] shrink-0 truncate text-[13px] font-medium">{stepTitle(step)}</span>
          <span className="num min-w-0 flex-1 truncate text-[12px] text-muted">{stepDetail(step)}</span>
          {step.kind !== "wait" && (
            <span className="shrink-0 text-[12px] text-faint">
              then <span className="num text-muted">{fmtMs(step.delayMs)}</span>
            </span>
          )}
          <ChevronDown className={clsx("size-4 shrink-0 text-faint transition-transform duration-200", expanded && "rotate-180")} />
        </button>
      </div>

      {/* Editor */}
      <AnimatePresence initial={false}>
        {expanded && (
          <motion.div
            initial={{ height: 0, opacity: 0 }}
            animate={{ height: "auto", opacity: 1 }}
            exit={{ height: 0, opacity: 0 }}
            transition={{ duration: 0.18, ease: [0.2, 0.8, 0.2, 1] }}
            className="overflow-hidden"
          >
            <div className="flex flex-wrap items-center gap-2 border-t border-hairline px-3 py-3 pl-[60px]">
              {step.kind === "click" && (
                <>
                  <Mini label="x" value={step.x} onChange={(x) => update({ x })} />
                  <Mini label="y" value={step.y} onChange={(y) => update({ y })} />
                  <IconButton label="Pick on screen" onClick={() => pick({ kind: "step", id: step.id })}>
                    <Crosshair className="size-4" />
                  </IconButton>
                  <MiniSeg value={step.button} options={[["left", "L"], ["right", "R"], ["middle", "M"]]} onChange={(button) => update({ button: button as Button })} label="Button" />
                  <MiniSeg
                    value={step.holdMs > 0 ? "hold" : step.count >= 2 ? "double" : "single"}
                    options={[["single", "1×"], ["double", "2×"], ["hold", "Hold"]]}
                    onChange={(t) => update(t === "hold" ? { holdMs: step.holdMs || 400, count: 1 } : { holdMs: 0, count: t === "double" ? 2 : 1 })}
                    label="Click type"
                  />
                  {step.holdMs > 0 && <Mini label="hold" value={step.holdMs} suffix="ms" onChange={(holdMs) => update({ holdMs: Math.max(1, holdMs) })} />}
                </>
              )}
              {step.kind === "wait" && (
                <>
                  <span className="text-[12px] text-muted">Wait for</span>
                  <Mini label="" value={step.ms} suffix="ms" wide onChange={(ms) => update({ ms })} />
                </>
              )}
              {step.kind === "key" && (
                <input
                  value={step.combo}
                  onChange={(e) => update({ combo: e.target.value })}
                  placeholder="Ctrl+C"
                  aria-label="Key combination"
                  className="num h-8 w-44 rounded-[8px] border border-hairline bg-bg/60 px-2 text-[12px] text-text outline-none focus:border-violet-500/60"
                />
              )}
              {step.kind === "text" && (
                <input
                  value={step.text}
                  onChange={(e) => update({ text: e.target.value })}
                  placeholder="Text to type"
                  aria-label="Text to type"
                  className="h-8 min-w-[200px] flex-1 rounded-[8px] border border-hairline bg-bg/60 px-2 text-[12px] text-text outline-none focus:border-violet-500/60"
                />
              )}
              {step.kind !== "wait" && (
                <label className="flex items-center gap-1.5 text-[12px] text-muted">
                  then wait
                  <Mini label="" value={step.delayMs} suffix="ms" onChange={(delayMs) => update({ delayMs })} />
                </label>
              )}
              <div className="ml-auto flex">
                <IconButton label="Duplicate step" onClick={() => setSteps((s) => { const i = s.findIndex((x) => x.id === step.id); const c = [...s]; c.splice(i + 1, 0, { ...step, id: uid() }); return c; })}>
                  <Copy className="size-3.5" />
                </IconButton>
                <IconButton label="Delete step" danger onClick={() => setSteps((s) => s.filter((x) => x.id !== step.id))}>
                  <Trash2 className="size-3.5" />
                </IconButton>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </motion.li>
  );
}

function Mini({ label, value, onChange, suffix, wide }: { label: string; value: number; onChange: (v: number) => void; suffix?: string; wide?: boolean }) {
  const [draft, setDraft] = useState<string | null>(null);
  return (
    <label className="flex h-8 items-center gap-1 rounded-[8px] border border-hairline bg-bg/60 px-2 focus-within:border-violet-500/60">
      {label && <span className="num text-[11px] text-faint">{label}</span>}
      <input
        value={draft ?? String(value)}
        onChange={(e) => setDraft(e.target.value)}
        onBlur={(e) => {
          const n = parseInt(e.target.value, 10);
          if (Number.isFinite(n)) onChange(n);
          setDraft(null);
        }}
        onKeyDown={(e) => {
          if (e.key === "Enter") (e.target as HTMLInputElement).blur();
          if (e.key === "ArrowUp" || e.key === "ArrowDown") {
            e.preventDefault();
            onChange(value + (e.key === "ArrowUp" ? 1 : -1) * (e.shiftKey ? 10 : 1));
          }
        }}
        className={clsx("num bg-transparent text-[12px] text-text outline-none", wide ? "w-16" : "w-11")}
        inputMode="numeric"
      />
      {suffix && <span className="num text-[11px] text-faint">{suffix}</span>}
    </label>
  );
}

function MiniSeg({ value, options, onChange, label }: { value: string; options: [string, string][]; onChange: (v: string) => void; label: string }) {
  return (
    <div role="radiogroup" aria-label={label} className="flex h-8 rounded-[8px] border border-hairline bg-bg/60 p-[2px]">
      {options.map(([v, l]) => (
        <button
          key={v}
          role="radio"
          aria-checked={v === value}
          onClick={() => onChange(v)}
          className={clsx(
            "num cursor-pointer rounded-[6px] px-2 text-[11px] transition-colors duration-150",
            v === value ? "bg-violet-500/25 text-violet-300" : "text-faint hover:text-text",
          )}
        >
          {l}
        </button>
      ))}
    </div>
  );
}

function AnchorPanel() {
  const seq = useStore((s) => s.sequence);
  const setSeq = useStore((s) => s.setSequence);
  const [open, setOpen] = useState(false);
  const [wins, setWins] = useState<WindowInfo[]>([]);
  useEffect(() => {
    if (open) api.listWindows().then(setWins).catch(() => setWins([]));
  }, [open]);

  return (
    <Panel
      title="Follow a window"
      right={<Switch label="Follow a window" checked={seq.useAnchor} onChange={(useAnchor) => { setSeq({ useAnchor }); if (useAnchor && !seq.anchor) setOpen(true); }} />}
    >
      <p className="text-[12px] text-muted">
        Points move with the window. If its title changes, Cadence finds the same program instead. Keep its size and zoom the same.
      </p>
      <div className="mt-3 flex items-center gap-2">
        <div className={clsx("flex h-9 min-w-0 flex-1 items-center gap-2 rounded-[10px] border px-3", seq.useAnchor && seq.anchor ? "border-violet-500/40 bg-violet-500/10" : "border-hairline bg-surface-2/60")}>
          <AppWindow className="size-4 shrink-0 text-violet-300" />
          <span className="truncate text-[13px]">{seq.anchor?.title ?? "No window chosen"}</span>
          {seq.anchor?.process && <span className="shrink-0 text-[11px] text-faint">{seq.anchor.process}</span>}
          {seq.anchor && <span className="num ml-auto shrink-0 text-[11px] text-faint">@ {seq.anchor.left}, {seq.anchor.top}</span>}
        </div>
        <button onClick={() => setOpen((o) => !o)} className="h-9 cursor-pointer rounded-[10px] border border-hairline px-3 text-[12px] text-muted transition-colors hover:border-hairline-strong hover:text-text">
          {open ? "Close" : "Choose…"}
        </button>
      </div>
      <AnimatePresence>
        {open && (
          <motion.ul initial={{ height: 0, opacity: 0 }} animate={{ height: "auto", opacity: 1 }} exit={{ height: 0, opacity: 0 }} className="mt-2 max-h-48 overflow-auto rounded-[10px] border border-hairline">
            {wins.length === 0 && <li className="px-3 py-2 text-[12px] text-faint">No windows found.</li>}
            {wins.map((w) => (
              <li key={w.title + w.rect.left}>
                <button
                  onClick={() => { setSeq({ anchor: { title: w.title, left: w.rect.left, top: w.rect.top, process: w.process }, useAnchor: true }); setOpen(false); }}
                  className="flex w-full cursor-pointer items-center gap-2 px-3 py-2 text-left text-[12px] text-muted transition-colors hover:bg-white/[0.04] hover:text-text"
                >
                  <AppWindow className="size-3.5 shrink-0" />
                  <span className="truncate">{w.title}</span>
                  {w.process && <span className="shrink-0 text-[11px] text-faint">{w.process}</span>}
                  <span className="num ml-auto text-[11px] text-faint">{w.rect.right - w.rect.left}×{w.rect.bottom - w.rect.top}</span>
                </button>
              </li>
            ))}
          </motion.ul>
        )}
      </AnimatePresence>
    </Panel>
  );
}
