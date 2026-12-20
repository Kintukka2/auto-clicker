import * as Dialog from "@radix-ui/react-dialog";
import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { ArrowDownToLine, ArrowUpToLine, ListPlus, RotateCcw, X } from "lucide-react";
import { useEffect, useState, type ReactNode } from "react";
import { startRecording } from "../lib/actions";
import { nextAutoName, useStore } from "../lib/store";
import { Kbd } from "./ui";

export function Modal({ open, onOpenChange, title, description, children, width = 460 }: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  title: string;
  description?: ReactNode;
  children: ReactNode;
  width?: number;
}) {
  return (
    <Dialog.Root open={open} onOpenChange={onOpenChange}>
      <AnimatePresence>
        {open && (
          <Dialog.Portal forceMount>
            <Dialog.Overlay asChild forceMount>
              <motion.div
                className="fixed inset-0 z-50 bg-black/55 backdrop-blur-[2px]"
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.12 }}
              />
            </Dialog.Overlay>
            <Dialog.Content asChild forceMount>
              <motion.div
                initial={{ opacity: 0, y: -8, scale: 0.98, x: "-50%" }}
                animate={{ opacity: 1, y: 0, scale: 1, x: "-50%" }}
                exit={{ opacity: 0, y: -6, scale: 0.98, x: "-50%" }}
                transition={{ type: "spring", stiffness: 500, damping: 36 }}
                style={{ width }}
                className="panel fixed top-[16vh] left-1/2 z-50 !bg-[#141119]/95 p-5 focus:outline-none"
              >
                <div className="mb-4 flex items-start justify-between gap-4">
                  <div>
                    <Dialog.Title className="text-[16px] font-semibold tracking-tight">{title}</Dialog.Title>
                    {description && <Dialog.Description className="mt-1 text-[12px] text-muted">{description}</Dialog.Description>}
                  </div>
                  <Dialog.Close aria-label="Close" className="grid size-8 cursor-pointer place-items-center rounded-[9px] text-muted transition-colors hover:bg-white/[0.06] hover:text-text">
                    <X className="size-4" />
                  </Dialog.Close>
                </div>
                {children}
              </motion.div>
            </Dialog.Content>
          </Dialog.Portal>
        )}
      </AnimatePresence>
    </Dialog.Root>
  );
}

function Choice({ icon, title, desc, onClick, autoFocus, children }: {
  icon: ReactNode;
  title: string;
  desc: ReactNode;
  onClick: () => void;
  autoFocus?: boolean;
  children?: ReactNode;
}) {
  return (
    <div className="group flex items-center gap-3 rounded-[12px] border border-hairline bg-surface-2/50 p-3 transition-colors duration-150 focus-within:border-violet-500/60 hover:border-violet-500/50 hover:bg-violet-500/[0.06]">
      <button autoFocus={autoFocus} onClick={onClick} className="flex min-w-0 flex-1 cursor-pointer items-center gap-3 text-left focus-visible:outline-none">
        <span className="grid size-9 shrink-0 place-items-center rounded-[10px] bg-violet-500/15 text-violet-300">{icon}</span>
        <span className="min-w-0">
          <span className="block text-[13px] font-medium">{title}</span>
          <span className="block text-[12px] text-muted">{desc}</span>
        </span>
      </button>
      {children}
    </div>
  );
}

/** Asked when you record while a sequence already has steps. */
export function RecordAskDialog() {
  const open = useStore((s) => s.recordAskOpen);
  const set = useStore((s) => s.set);
  const steps = useStore((s) => s.sequence.steps.length);
  const name = useStore((s) => s.sequence.name);
  const library = useStore((s) => s.library);
  const recKey = useStore((s) => s.settings.hotkeys.record);
  const [after, setAfter] = useState(1);
  useEffect(() => {
    if (open) setAfter(Math.max(1, Math.min(steps, after)));
  }, [open, steps]); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <Modal
      open={open}
      onOpenChange={(o) => set({ recordAskOpen: o })}
      title="Where should the new steps go?"
      description={
        <>
          “{name}” has {steps} step{steps === 1 ? "" : "s"}. Press <Kbd>{recKey}</Kbd> again when you're done recording.
        </>
      }
    >
      <div className="flex flex-col gap-2">
        <Choice autoFocus icon={<ArrowDownToLine className="size-4" />} title="Add to the end" desc={`New steps start at ${steps + 1}.`} onClick={() => startRecording({ kind: "append" })} />
        <Choice icon={<ArrowUpToLine className="size-4" />} title="Add to the start" desc="New steps run before step 1." onClick={() => startRecording({ kind: "insert", index: 0 })} />
        {steps > 1 && (
          <Choice icon={<ListPlus className="size-4" />} title={`Insert after step ${after}`} desc="Pick the step to record after." onClick={() => startRecording({ kind: "insert", index: after })}>
            <label className="flex items-center gap-1.5 text-[12px] text-muted">
              Step
              <select
                aria-label="Insert after step"
                value={after}
                onChange={(e) => setAfter(+e.target.value)}
                className="num h-8 cursor-pointer rounded-[8px] border border-hairline bg-bg px-2 text-[12px] text-violet-300 outline-none focus:border-violet-500/60"
              >
                {Array.from({ length: steps - 1 }, (_, i) => i + 1).map((n) => (
                  <option key={n} value={n}>
                    {String(n).padStart(2, "0")}
                  </option>
                ))}
              </select>
            </label>
          </Choice>
        )}
        <Choice
          icon={<RotateCcw className="size-4" />}
          title="Start a new sequence"
          desc={`Records into ${nextAutoName(library, name)}. “${name}” stays saved.`}
          onClick={() => startRecording({ kind: "replace" })}
        />
      </div>
    </Modal>
  );
}

export function NameDialog({ open, onOpenChange, title, initial, confirm, onConfirm }: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  title: string;
  initial: string;
  confirm: string;
  onConfirm: (name: string) => void;
}) {
  const [name, setName] = useState(initial);
  useEffect(() => {
    if (open) setName(initial);
  }, [open, initial]);
  return (
    <Modal open={open} onOpenChange={onOpenChange} title={title} width={400}>
      <form
        className="flex flex-col gap-3"
        onSubmit={(e) => {
          e.preventDefault();
          onConfirm(name);
          onOpenChange(false);
        }}
      >
        <input
          autoFocus
          value={name}
          onFocus={(e) => e.target.select()}
          onChange={(e) => setName(e.target.value)}
          aria-label="Name"
          className="h-10 rounded-[10px] border border-hairline bg-surface-2/70 px-3 text-[14px] outline-none focus:border-violet-500/60"
        />
        <div className="flex justify-end gap-2">
          <button type="button" onClick={() => onOpenChange(false)} className="h-9 cursor-pointer rounded-[10px] px-3 text-[13px] text-muted hover:text-text">
            Cancel
          </button>
          <button
            type="submit"
            disabled={!name.trim()}
            className={clsx(
              "h-9 cursor-pointer rounded-[10px] bg-[linear-gradient(135deg,#7B5CF0,#AE63F0)] px-4 text-[13px] font-medium text-white transition-[filter] hover:brightness-110",
              !name.trim() && "opacity-50",
            )}
          >
            {confirm}
          </button>
        </div>
      </form>
    </Modal>
  );
}
