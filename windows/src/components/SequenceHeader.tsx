import * as Menu from "@radix-ui/react-dropdown-menu";
import clsx from "clsx";
import { Check, ChevronDown, Copy, FilePlus2, Library, MousePointerClick, Save, Trash2 } from "lucide-react";
import { useState, type ReactNode } from "react";
import { toast } from "sonner";
import { play } from "../lib/sound";
import { uniqueName, useStore } from "../lib/store";
import type { ClickerDoc, ClickerSettings, SavedClicker, SavedSequence, SequenceSettings } from "../lib/types";
import { NameDialog } from "./Dialogs";

export function ago(t: number) {
  const s = Math.round((Date.now() - t) / 1000);
  if (s < 60) return "just now";
  if (s < 3600) return `${Math.floor(s / 60)} min ago`;
  if (s < 86400) return `${Math.floor(s / 3600)} h ago`;
  return new Date(t).toLocaleDateString();
}

export function clickerSummary(c: ClickerSettings) {
  const where = c.target.kind === "cursor" ? "at cursor" : `at ${c.target.x}, ${c.target.y}`;
  return `${c.intervalMs} ms · ${c.button} ${c.clickType} · ${where}`;
}

export function sequenceSummary(x: Pick<SavedSequence, "steps" | "useAnchor" | "anchor">) {
  const n = x.steps.length;
  return `${n} step${n === 1 ? "" : "s"}${x.useAnchor && x.anchor ? ` · ${x.anchor.process || x.anchor.title}` : ""}`;
}

type Item = { id: string; name: string; updatedAt: number; detail: string };

/**
 * Name field, saved-items menu, Save and Save as. Shared by the Clicker and Sequence
 * screens; everything saved here is what the Presets screen lists.
 */
function LibraryHeader(props: {
  kind: string;
  icon: ReactNode;
  name: string;
  dirty: boolean;
  savedId: string | null;
  items: Item[];
  onRename: (name: string) => void;
  onSave: () => { name: string };
  onSaveAs: (name: string) => { name: string };
  onLoad: (id: string) => void;
  onNew: () => void;
  onDuplicate: (id: string) => { name: string } | null;
  onDelete: (id: string) => void;
  /** Snapshot/restore of what's on screen, for Undo. */
  snapshot: () => () => void;
  emptyHint: string;
}) {
  const [saveAs, setSaveAs] = useState(false);
  const { name, dirty, savedId, items } = props;

  const withUndo = (label: string, change: () => void) => {
    const restore = props.snapshot();
    const lost = dirty;
    change();
    if (lost) toast(label, { description: `Unsaved changes to “${name}” were set aside.`, action: { label: "Undo", onClick: restore } });
    else toast(label);
  };

  return (
    <div className="panel flex items-center gap-2 p-2">
      <div className="relative flex h-10 min-w-[160px] flex-1 items-center rounded-[10px] border border-transparent px-2 transition-colors focus-within:border-violet-500/60 hover:border-hairline">
        <input
          value={name}
          onChange={(e) => props.onRename(e.target.value)}
          aria-label={`${props.kind} name`}
          spellCheck={false}
          className="min-w-0 flex-1 bg-transparent text-[15px] font-semibold tracking-tight outline-none"
        />
        <span
          title={dirty ? "Not saved yet" : "Saved"}
          className={clsx("ml-2 size-2 shrink-0 rounded-full transition-colors", dirty ? "bg-ember shadow-[0_0_8px_#FF8A36]" : "bg-lime/70")}
        />
      </div>

      <Menu.Root>
        <Menu.Trigger asChild>
          <button
            aria-label={`Saved ${props.kind.toLowerCase()}s`}
            title={`Saved ${props.kind.toLowerCase()}s`}
            className="flex h-10 cursor-pointer items-center gap-2 rounded-[10px] border border-hairline bg-surface-2/70 px-3 text-[13px] text-muted transition-colors hover:border-hairline-strong hover:text-text data-[state=open]:border-violet-500/60 data-[state=open]:text-text"
          >
            <Library className="size-4 text-violet-300" />
            <span className="whitespace-nowrap">{items.length ? `${items.length} saved` : "None saved"}</span>
            <ChevronDown className="size-3.5" />
          </button>
        </Menu.Trigger>
        <Menu.Portal>
          <Menu.Content align="end" sideOffset={6} className="panel z-50 w-[380px] !bg-[#141119]/97 p-1.5 shadow-2xl data-[state=open]:animate-[fadein_120ms_ease-out]">
            <Menu.Item
              onSelect={() => withUndo(`Started a new ${props.kind.toLowerCase()}.`, props.onNew)}
              className="flex h-10 cursor-pointer items-center gap-2.5 rounded-[9px] px-2.5 text-[13px] text-muted outline-none data-[highlighted]:bg-white/[0.06] data-[highlighted]:text-text"
            >
              <FilePlus2 className="size-4 text-violet-300" /> New {props.kind.toLowerCase()}
            </Menu.Item>
            <Menu.Separator className="my-1 h-px bg-hairline" />
            <Menu.Label className="label px-2.5 pt-1 pb-1">Saved {props.kind.toLowerCase()}s</Menu.Label>
            <div className="max-h-[300px] overflow-auto">
              {items.length === 0 && <p className="px-2.5 py-3 text-[12px] text-faint">{props.emptyHint}</p>}
              {items.map((x) => {
                const current = savedId === x.id;
                return (
                  <Menu.Item
                    key={x.id}
                    onSelect={() => {
                      if (current && !dirty) return;
                      withUndo(`Loaded “${x.name}”.`, () => props.onLoad(x.id));
                    }}
                    className={clsx(
                      "group flex cursor-pointer items-center gap-2.5 rounded-[9px] py-2 pr-1.5 pl-2.5 outline-none data-[highlighted]:bg-white/[0.06]",
                      current && "bg-violet-500/10",
                    )}
                  >
                    <span className={clsx("size-1.5 shrink-0 rounded-full", current ? "bg-lime" : "bg-transparent")} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-[13px] font-medium text-text">{x.name}</span>
                      <span className="block truncate text-[11px] text-faint">
                        {x.detail} · {ago(x.updatedAt)}
                      </span>
                    </span>
                    <button
                      aria-label={`Duplicate ${x.name}`}
                      title="Duplicate"
                      onClick={(e) => {
                        e.stopPropagation();
                        const c = props.onDuplicate(x.id);
                        if (c) toast(`Duplicated as “${c.name}”.`);
                      }}
                      onPointerDown={(e) => e.stopPropagation()}
                      className="grid size-7 cursor-pointer place-items-center rounded-[7px] text-faint opacity-0 transition hover:bg-white/[0.08] hover:text-text group-hover:opacity-100 group-data-[highlighted]:opacity-100"
                    >
                      <Copy className="size-3.5" />
                    </button>
                    <button
                      aria-label={`Delete ${x.name}`}
                      title="Delete"
                      onClick={(e) => {
                        e.stopPropagation();
                        props.onDelete(x.id);
                      }}
                      onPointerDown={(e) => e.stopPropagation()}
                      className="grid size-7 cursor-pointer place-items-center rounded-[7px] text-faint opacity-0 transition hover:bg-danger/15 hover:text-danger group-hover:opacity-100 group-data-[highlighted]:opacity-100"
                    >
                      <Trash2 className="size-3.5" />
                    </button>
                  </Menu.Item>
                );
              })}
            </div>
          </Menu.Content>
        </Menu.Portal>
      </Menu.Root>

      <button
        onClick={() => setSaveAs(true)}
        className="h-10 cursor-pointer rounded-[10px] border border-hairline px-3 whitespace-nowrap text-[13px] text-muted transition-colors hover:border-hairline-strong hover:text-text"
      >
        Save as
      </button>
      <button
        onClick={() => {
          const saved = props.onSave();
          play("save");
          toast.success(`Saved “${saved.name}” to Presets.`);
        }}
        disabled={!dirty && !!savedId}
        className={clsx(
          "flex h-10 cursor-pointer items-center gap-1.5 rounded-[10px] px-3.5 text-[13px] font-medium transition-[filter,opacity]",
          dirty || !savedId
            ? "bg-[linear-gradient(135deg,#7B5CF0,#AE63F0)] text-white shadow-[0_8px_24px_-10px_rgba(123,92,240,0.9)] hover:brightness-110"
            : "cursor-default border border-hairline text-faint",
        )}
      >
        {dirty || !savedId ? <><Save className="size-4" /> Save</> : <><Check className="size-4" /> Saved</>}
      </button>

      <NameDialog
        open={saveAs}
        onOpenChange={setSaveAs}
        title={`Save as a new ${props.kind.toLowerCase()}`}
        initial={uniqueName(items, `${name} copy`)}
        confirm="Save"
        onConfirm={(n) => {
          const saved = props.onSaveAs(n);
          play("save");
          toast.success(`Saved “${saved.name}” to Presets.`);
        }}
      />
      <span className="sr-only">{props.icon}</span>
    </div>
  );
}

/** Undo for deletes: put the item back (and relink it if it was open). */
export function deleteWithUndo(kind: "clicker" | "sequence", id: string) {
  const st = useStore.getState();
  if (kind === "clicker") {
    const x = st.clickerLibrary.find((l) => l.id === id) as SavedClicker | undefined;
    if (!x) return;
    const wasOpen = st.clickerDoc.savedId === id;
    st.deleteClicker(id);
    toast(`Deleted “${x.name}”.`, {
      action: {
        label: "Undo",
        onClick: () =>
          useStore.setState((s) => ({
            clickerLibrary: [x, ...s.clickerLibrary],
            clickerDoc: wasOpen ? { ...s.clickerDoc, savedId: x.id } : s.clickerDoc,
          })),
      },
    });
  } else {
    const x = st.library.find((l) => l.id === id) as SavedSequence | undefined;
    if (!x) return;
    const wasOpen = st.sequence.savedId === id;
    st.deleteSequence(id);
    toast(`Deleted “${x.name}”.`, {
      action: {
        label: "Undo",
        onClick: () =>
          useStore.setState((s) => ({
            library: [x, ...s.library],
            sequence: wasOpen ? { ...s.sequence, savedId: x.id } : s.sequence,
          })),
      },
    });
  }
}

export function SequenceHeader() {
  const seq = useStore((s) => s.sequence);
  const library = useStore((s) => s.library);
  const st = useStore.getState;
  return (
    <LibraryHeader
      kind="Sequence"
      icon={null}
      name={seq.name}
      dirty={seq.dirty}
      savedId={seq.savedId}
      items={library.map((x) => ({ id: x.id, name: x.name, updatedAt: x.updatedAt, detail: sequenceSummary(x) }))}
      onRename={(name) => st().setSequence({ name })}
      onSave={() => st().saveSequence()}
      onSaveAs={(n) => st().saveSequenceAs(n)}
      onLoad={(id) => st().loadSequence(id)}
      onNew={() => st().newSequence()}
      onDuplicate={(id) => st().duplicateSequence(id)}
      onDelete={(id) => deleteWithUndo("sequence", id)}
      snapshot={() => {
        const before: SequenceSettings = structuredClone(st().sequence);
        return () => useStore.setState({ sequence: before });
      }}
      emptyHint="Nothing saved yet. Recordings are saved here automatically."
    />
  );
}

export function ClickerHeader() {
  const doc = useStore((s) => s.clickerDoc);
  const library = useStore((s) => s.clickerLibrary);
  const st = useStore.getState;
  return (
    <LibraryHeader
      kind="Clicker"
      icon={<MousePointerClick />}
      name={doc.name}
      dirty={doc.dirty}
      savedId={doc.savedId}
      items={library.map((x) => ({ id: x.id, name: x.name, updatedAt: x.updatedAt, detail: clickerSummary(x.clicker) }))}
      onRename={(name) => useStore.setState((s) => ({ clickerDoc: { ...s.clickerDoc, name, dirty: true } }))}
      onSave={() => st().saveClicker()}
      onSaveAs={(n) => st().saveClickerAs(n)}
      onLoad={(id) => st().loadClicker(id)}
      onNew={() => st().newClicker()}
      onDuplicate={(id) => st().duplicateClicker(id)}
      onDelete={(id) => deleteWithUndo("clicker", id)}
      snapshot={() => {
        const before = { clicker: structuredClone(st().clicker), clickerDoc: { ...st().clickerDoc } as ClickerDoc };
        return () => useStore.setState(before);
      }}
      emptyHint="Nothing saved yet. Set up a clicker and press Save."
    />
  );
}
