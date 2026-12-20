import clsx from "clsx";
import { Bookmark, Copy, Download, ListOrdered, MousePointerClick, Search, Trash2, Upload } from "lucide-react";
import { useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { ago, clickerSummary, deleteWithUndo, sequenceSummary } from "../components/SequenceHeader";
import { IconButton, Panel, Segmented } from "../components/ui";
import { uid, uniqueName, useStore, withIds } from "../lib/store";
import type { LegacyPreset, SavedClicker, SavedSequence } from "../lib/types";

type Row = { kind: "clicker" | "sequence"; id: string; name: string; detail: string; updatedAt: number; open: boolean };
type Filter = "all" | "clicker" | "sequence";

/**
 * Everything you've saved from the Clicker and Sequence screens, in one place.
 * Saving happens on those screens; this is where you find, load and tidy things up.
 */
export function PresetsPage() {
  const clickers = useStore((s) => s.clickerLibrary);
  const sequences = useStore((s) => s.library);
  const openClicker = useStore((s) => s.clickerDoc.savedId);
  const openSeq = useStore((s) => s.sequence.savedId);
  const [filter, setFilter] = useState<Filter>("all");
  const [q, setQ] = useState("");
  const fileRef = useRef<HTMLInputElement>(null);

  const rows = useMemo<Row[]>(() => {
    const all: Row[] = [
      ...clickers.map((c) => ({ kind: "clicker" as const, id: c.id, name: c.name, detail: clickerSummary(c.clicker), updatedAt: c.updatedAt, open: c.id === openClicker })),
      ...sequences.map((x) => ({ kind: "sequence" as const, id: x.id, name: x.name, detail: sequenceSummary(x), updatedAt: x.updatedAt, open: x.id === openSeq })),
    ];
    const needle = q.trim().toLowerCase();
    return all
      .filter((r) => filter === "all" || r.kind === filter)
      .filter((r) => !needle || r.name.toLowerCase().includes(needle) || r.detail.toLowerCase().includes(needle))
      .sort((a, b) => b.updatedAt - a.updatedAt);
  }, [clickers, sequences, openClicker, openSeq, filter, q]);

  const load = (r: Row) => {
    const st = useStore.getState();
    if (r.kind === "clicker") {
      const before = { clicker: structuredClone(st.clicker), clickerDoc: { ...st.clickerDoc } };
      const lost = st.clickerDoc.dirty;
      st.loadClicker(r.id);
      st.setPage("clicker");
      toast(`Loaded “${r.name}”.`, lost ? { description: `Unsaved changes to “${before.clickerDoc.name}” were set aside.`, action: { label: "Undo", onClick: () => useStore.setState(before) } } : undefined);
    } else {
      const before = structuredClone(st.sequence);
      const lost = st.sequence.dirty;
      st.loadSequence(r.id);
      st.setPage("sequence");
      toast(`Loaded “${r.name}”.`, lost ? { description: `Unsaved changes to “${before.name}” were set aside.`, action: { label: "Undo", onClick: () => useStore.setState({ sequence: before }) } } : undefined);
    }
  };

  const exportAll = () => {
    const blob = new Blob([JSON.stringify({ app: "cadence", version: 3, clickers, sequences }, null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "cadence-presets.json";
    a.click();
    URL.revokeObjectURL(a.href);
  };

  const importFile = async (f: File) => {
    try {
      const data = JSON.parse(await f.text());
      const st = useStore.getState();
      const cl: SavedClicker[] = [];
      const sq: SavedSequence[] = [];
      for (const c of (data.clickers ?? []) as SavedClicker[]) cl.push({ ...c, id: uid(), name: uniqueName([...st.clickerLibrary, ...cl], c.name), updatedAt: Date.now() });
      for (const x of (data.sequences ?? []) as SavedSequence[])
        sq.push({ ...x, id: uid(), steps: withIds(x.steps), name: uniqueName([...st.library, ...sq], x.name), updatedAt: Date.now() });
      // Files exported by Cadence 1.0/1.1.
      for (const p of (data.presets ?? []) as LegacyPreset[]) {
        if (p.mode === "sequence" && p.sequence?.steps?.length)
          sq.push({ id: uid(), name: uniqueName([...st.library, ...sq], p.name), steps: withIds(p.sequence.steps), anchor: p.sequence.anchor ?? null, useAnchor: !!p.sequence.useAnchor, stop: p.sequence.stop ?? { kind: "never" }, updatedAt: Date.now() });
        else if (p.clicker) cl.push({ id: uid(), name: uniqueName([...st.clickerLibrary, ...cl], p.name), clicker: p.clicker, updatedAt: Date.now() });
      }
      if (!cl.length && !sq.length) throw new Error("No presets in that file.");
      useStore.setState((s) => ({ clickerLibrary: [...cl, ...s.clickerLibrary], library: [...sq, ...s.library] }));
      toast.success(`Imported ${cl.length + sq.length} preset${cl.length + sq.length === 1 ? "" : "s"}.`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn't read that file.");
    }
  };

  const total = clickers.length + sequences.length;

  return (
    <div className="flex flex-col gap-3">
      <Panel
        title="Presets"
        hint={total ? `${clickers.length} clicker${clickers.length === 1 ? "" : "s"} · ${sequences.length} sequence${sequences.length === 1 ? "" : "s"}` : undefined}
        right={
          <div className="flex">
            <IconButton label="Import presets" onClick={() => fileRef.current?.click()}>
              <Upload className="size-4" />
            </IconButton>
            <IconButton label="Export all presets" onClick={exportAll}>
              <Download className="size-4" />
            </IconButton>
            <input ref={fileRef} type="file" accept="application/json" hidden onChange={(e) => e.target.files?.[0] && importFile(e.target.files[0])} />
          </div>
        }
      >
        <div className="mb-3 flex items-center gap-2">
          <div className="w-[300px]">
            <Segmented<Filter>
              label="Show"
              value={filter}
              onChange={setFilter}
              options={[
                { value: "all", label: "All" },
                { value: "clicker", label: <><MousePointerClick className="size-3.5" /> Clickers</> },
                { value: "sequence", label: <><ListOrdered className="size-3.5" /> Sequences</> },
              ]}
            />
          </div>
          <label className="flex h-9 min-w-0 flex-1 items-center gap-2 rounded-[10px] border border-hairline bg-surface-2/70 px-3 focus-within:border-violet-500/60">
            <Search className="size-4 shrink-0 text-faint" />
            <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search" aria-label="Search presets" className="min-w-0 flex-1 bg-transparent text-[13px] outline-none placeholder:text-faint" />
          </label>
        </div>

        {rows.length === 0 ? (
          <div className="flex flex-col items-center gap-2 rounded-[12px] border border-dashed border-hairline py-10 text-center">
            <Bookmark className="size-6 text-violet-300" />
            <p className="text-[13px]">{total === 0 ? "No presets yet" : "Nothing matches"}</p>
            <p className="max-w-[340px] text-[12px] text-muted">
              {total === 0 ? "Press Save on the Clicker or Sequence screen and it shows up here. Recordings are saved automatically." : "Try another word or filter."}
            </p>
          </div>
        ) : (
          <ul className="flex flex-col gap-2">
            {rows.map((r) => (
                <li
                  key={r.kind + r.id}
                  className={clsx(
                    "group flex items-center gap-3 rounded-[12px] border p-3 transition-colors duration-150",
                    r.open ? "border-violet-500/50 bg-violet-500/[0.08]" : "border-hairline bg-surface-2/50 hover:border-hairline-strong",
                  )}
                >
                  <span className="grid size-9 shrink-0 place-items-center rounded-[10px] bg-violet-500/15 text-violet-300" title={r.kind === "clicker" ? "Clicker" : "Sequence"}>
                    {r.kind === "sequence" ? <ListOrdered className="size-4" /> : <MousePointerClick className="size-4" />}
                  </span>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <input
                        key={r.name}
                        defaultValue={r.name}
                        aria-label="Preset name"
                        onBlur={(e) => e.target.value.trim() && e.target.value !== r.name && useStore.getState().renameSaved(r.kind, r.id, e.target.value)}
                        onKeyDown={(e) => e.key === "Enter" && (e.target as HTMLInputElement).blur()}
                        className="min-w-0 flex-1 truncate rounded bg-transparent text-[13px] font-medium outline-none focus:bg-white/[0.04]"
                      />
                      {r.open && <span className="shrink-0 rounded-full border border-lime/40 px-1.5 text-[10px] leading-[16px] text-lime">Open</span>}
                    </div>
                    <p className="truncate text-[12px] text-muted">
                      <span className="text-faint">{r.kind === "clicker" ? "Clicker" : "Sequence"} ·</span> {r.detail} <span className="text-faint">· {ago(r.updatedAt)}</span>
                    </p>
                  </div>
                  <div className="flex opacity-50 transition-opacity group-hover:opacity-100">
                    <RowButton
                      label="Duplicate"
                      onClick={() => {
                        const st = useStore.getState();
                        const c = r.kind === "clicker" ? st.duplicateClicker(r.id) : st.duplicateSequence(r.id);
                        if (c) toast(`Duplicated as “${c.name}”.`);
                      }}
                    >
                      <Copy className="size-3.5" />
                    </RowButton>
                    <RowButton label="Delete" danger onClick={() => deleteWithUndo(r.kind, r.id)}>
                      <Trash2 className="size-3.5" />
                    </RowButton>
                  </div>
                  <button
                    onClick={() => load(r)}
                    className="h-8 cursor-pointer rounded-[9px] border border-violet-500/50 px-3 text-[12px] font-medium text-violet-300 transition-colors hover:bg-violet-500/20"
                  >
                    {r.open ? "Go to" : "Load"}
                  </button>
                </li>
            ))}
          </ul>
        )}
      </Panel>
    </div>
  );
}

/** Plain icon button (native tooltip): keeps long lists cheap to render. */
function RowButton({ label, onClick, danger, children }: { label: string; onClick: () => void; danger?: boolean; children: React.ReactNode }) {
  return (
    <button
      aria-label={label}
      title={label}
      onClick={onClick}
      className={clsx(
        "grid size-8 cursor-pointer place-items-center rounded-[9px] text-muted transition-colors duration-150",
        danger ? "hover:bg-danger/15 hover:text-danger" : "hover:bg-white/[0.06] hover:text-text",
      )}
    >
      {children}
    </button>
  );
}
