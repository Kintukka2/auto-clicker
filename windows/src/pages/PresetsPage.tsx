import clsx from "clsx";
import { AnimatePresence, motion } from "motion/react";
import { Bookmark, Copy, Download, ListOrdered, MousePointerClick, Plus, Trash2, Upload } from "lucide-react";
import { useRef, useState } from "react";
import { toast } from "sonner";
import { play } from "../lib/sound";
import { uid, useStore } from "../lib/store";
import type { Preset } from "../lib/types";
import { IconButton, Panel } from "../components/ui";

export function summary(p: Pick<Preset, "mode" | "clicker" | "sequence">) {
  if (p.mode === "sequence") {
    const n = p.sequence.steps.length;
    return `${n} step${n === 1 ? "" : "s"}${p.sequence.useAnchor && p.sequence.anchor ? ` · follows ${p.sequence.anchor.title}` : ""}`;
  }
  const c = p.clicker;
  const where = c.target.kind === "cursor" ? "at cursor" : `at ${c.target.x}, ${c.target.y}`;
  return `${c.intervalMs} ms · ${c.button} ${c.clickType} · ${where}`;
}

export function PresetsPage() {
  const presets = useStore((s) => s.presets);
  const active = useStore((s) => s.activePresetId);
  const { savePreset, loadPreset, deletePreset, duplicatePreset, renamePreset } = useStore.getState();
  const mode = useStore((s) => s.mode);
  const [name, setName] = useState("");
  const fileRef = useRef<HTMLInputElement>(null);

  const save = () => {
    const p = savePreset(name || (mode === "sequence" ? "Sequence" : "Clicker"));
    setName("");
    play("save");
    toast.success(`Saved “${p.name}”.`);
  };

  const exportAll = () => {
    const blob = new Blob([JSON.stringify({ app: "cadence", version: 1, presets }, null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "cadence-presets.json";
    a.click();
    URL.revokeObjectURL(a.href);
  };

  const importFile = async (f: File) => {
    try {
      const data = JSON.parse(await f.text());
      const list: Preset[] = (data.presets ?? []).map((p: Preset) => ({ ...p, id: uid() }));
      if (!list.length) throw new Error("No presets in that file.");
      useStore.setState((s) => ({ presets: [...list, ...s.presets] }));
      toast.success(`Imported ${list.length} preset${list.length === 1 ? "" : "s"}.`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn't read that file.");
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <Panel title="Save current setup" hint={`Saves the ${mode} settings`}>
        <form
          className="flex gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            save();
          }}
        >
          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder={mode === "sequence" ? "e.g. Daily report export" : "e.g. Idle game, 20 per second"}
            aria-label="Preset name"
            className="h-9 min-w-0 flex-1 rounded-[10px] border border-hairline bg-surface-2/70 px-3 text-[13px] outline-none placeholder:text-faint focus:border-violet-500/60"
          />
          <button type="submit" className="flex h-9 cursor-pointer items-center gap-1.5 rounded-[10px] bg-[linear-gradient(135deg,#7B5CF0,#AE63F0)] px-4 text-[13px] font-medium text-white shadow-[0_8px_24px_-10px_rgba(123,92,240,0.9)] transition-[filter] hover:brightness-110">
            <Plus className="size-4" /> Save preset
          </button>
        </form>
      </Panel>

      <Panel
        title="Presets"
        hint={presets.length ? `${presets.length}` : undefined}
        right={
          <div className="flex">
            <IconButton label="Import presets" onClick={() => fileRef.current?.click()}>
              <Upload className="size-4" />
            </IconButton>
            <IconButton label="Export presets" onClick={exportAll}>
              <Download className="size-4" />
            </IconButton>
            <input ref={fileRef} type="file" accept="application/json" hidden onChange={(e) => e.target.files?.[0] && importFile(e.target.files[0])} />
          </div>
        }
      >
        {presets.length === 0 ? (
          <div className="flex flex-col items-center gap-2 rounded-[12px] border border-dashed border-hairline py-10 text-center">
            <Bookmark className="size-6 text-violet-300" />
            <p className="text-[13px]">No presets yet</p>
            <p className="max-w-[320px] text-[12px] text-muted">Set things up the way you like, then save them here to load in one click.</p>
          </div>
        ) : (
          <ul className="grid grid-cols-1 gap-2 xl:grid-cols-2">
            <AnimatePresence initial={false}>
              {presets.map((p) => (
                <motion.li
                  key={p.id}
                  layout
                  initial={{ opacity: 0, scale: 0.97 }}
                  animate={{ opacity: 1, scale: 1 }}
                  exit={{ opacity: 0, scale: 0.97 }}
                  className={clsx(
                    "group flex items-center gap-3 rounded-[12px] border p-3 transition-colors duration-150",
                    active === p.id ? "border-violet-500/60 bg-violet-500/10" : "border-hairline bg-surface-2/50 hover:border-hairline-strong",
                  )}
                >
                  <span className="grid size-9 shrink-0 place-items-center rounded-[10px] bg-violet-500/15 text-violet-300">
                    {p.mode === "sequence" ? <ListOrdered className="size-4" /> : <MousePointerClick className="size-4" />}
                  </span>
                  <div className="min-w-0 flex-1">
                    <input
                      defaultValue={p.name}
                      aria-label="Preset name"
                      onBlur={(e) => e.target.value.trim() && renamePreset(p.id, e.target.value.trim())}
                      onKeyDown={(e) => e.key === "Enter" && (e.target as HTMLInputElement).blur()}
                      className="w-full truncate rounded bg-transparent text-[13px] font-medium outline-none focus:bg-white/[0.04]"
                    />
                    <p className="truncate text-[12px] text-muted">{summary(p)}</p>
                  </div>
                  <div className="flex opacity-50 transition-opacity group-hover:opacity-100">
                    <IconButton label="Duplicate" onClick={() => duplicatePreset(p.id)}>
                      <Copy className="size-3.5" />
                    </IconButton>
                    <IconButton label="Delete" danger onClick={() => deletePreset(p.id)}>
                      <Trash2 className="size-3.5" />
                    </IconButton>
                  </div>
                  <button
                    onClick={() => {
                      loadPreset(p.id);
                      toast(`Loaded “${p.name}”.`);
                    }}
                    className="h-8 cursor-pointer rounded-[9px] border border-violet-500/50 px-3 text-[12px] font-medium text-violet-300 transition-colors hover:bg-violet-500/20"
                  >
                    Load
                  </button>
                </motion.li>
              ))}
            </AnimatePresence>
          </ul>
        )}
      </Panel>
    </div>
  );
}
