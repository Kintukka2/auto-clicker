import * as Menu from "@radix-ui/react-dropdown-menu";
import clsx from "clsx";
import { ChevronDown, Copy, FilePlus2, Library, Save, Trash2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { play } from "../lib/sound";
import { uniqueName, useStore } from "../lib/store";
import type { SavedSequence, SequenceSettings } from "../lib/types";
import { NameDialog } from "./Dialogs";

function ago(t: number) {
  const s = Math.round((Date.now() - t) / 1000);
  if (s < 60) return "just now";
  if (s < 3600) return `${Math.floor(s / 60)} min ago`;
  if (s < 86400) return `${Math.floor(s / 3600)} h ago`;
  return new Date(t).toLocaleDateString();
}

/** Name, saved-sequence picker, Save and Save as — above the sequence editor. */
export function SequenceHeader() {
  const seq = useStore((s) => s.sequence);
  const library = useStore((s) => s.library);
  const [saveAs, setSaveAs] = useState(false);
  const st = useStore.getState;

  // Anything that replaces what's on screen offers an undo if there were unsaved changes.
  const withUndo = (label: string, change: () => void) => {
    const before: SequenceSettings = structuredClone(st().sequence);
    const hadChanges = before.dirty && before.steps.length > 0;
    change();
    if (hadChanges) {
      toast(label, { description: `Unsaved changes to “${before.name}” were set aside.`, action: { label: "Undo", onClick: () => useStore.setState({ sequence: before }) } });
    } else {
      toast(label);
    }
  };

  const save = () => {
    const saved = st().saveSequence();
    play("save");
    toast.success(`Saved “${saved.name}”.`);
  };

  const remove = (x: SavedSequence) => {
    st().deleteSequence(x.id);
    toast(`Deleted “${x.name}”.`, {
      action: {
        label: "Undo",
        onClick: () =>
          useStore.setState((s) => ({
            library: [x, ...s.library],
            sequence: s.sequence.savedId === null && s.sequence.name === x.name ? { ...s.sequence, savedId: x.id } : s.sequence,
          })),
      },
    });
  };

  return (
    <div className="panel flex items-center gap-2 p-2">
      <div className="relative flex h-10 min-w-[160px] flex-1 items-center rounded-[10px] border border-transparent px-2 transition-colors focus-within:border-violet-500/60 hover:border-hairline">
        <input
          value={seq.name}
          onChange={(e) => st().setSequence({ name: e.target.value })}
          onBlur={(e) => !e.target.value.trim() && st().setSequence({ name: uniqueName(st().library, "Untitled") })}
          aria-label="Sequence name"
          spellCheck={false}
          className="min-w-0 flex-1 bg-transparent text-[15px] font-semibold tracking-tight outline-none"
        />
        <span
          title={seq.dirty ? "Not saved yet" : "Saved"}
          className={clsx("ml-2 size-2 shrink-0 rounded-full transition-colors", seq.dirty ? "bg-ember shadow-[0_0_8px_#FF8A36]" : "bg-lime/70")}
        />
      </div>

      <Menu.Root>
        <Menu.Trigger asChild>
          <button aria-label="Saved sequences" title="Saved sequences" className="flex h-10 cursor-pointer items-center gap-2 rounded-[10px] border border-hairline bg-surface-2/70 px-3 text-[13px] text-muted transition-colors hover:border-hairline-strong hover:text-text data-[state=open]:border-violet-500/60 data-[state=open]:text-text">
            <Library className="size-4 text-violet-300" />
            <span className="num rounded-full bg-white/[0.06] px-1.5 text-[11px]">{library.length}</span>
            <ChevronDown className="size-3.5" />
          </button>
        </Menu.Trigger>
        <Menu.Portal>
          <Menu.Content
            align="end"
            sideOffset={6}
            className="panel z-50 w-[380px] !bg-[#141119]/97 p-1.5 shadow-2xl data-[state=open]:animate-[fadein_120ms_ease-out]"
          >
            <Menu.Item
              onSelect={() => withUndo("Started a new sequence.", () => st().newSequence())}
              className="flex h-10 cursor-pointer items-center gap-2.5 rounded-[9px] px-2.5 text-[13px] text-muted outline-none data-[highlighted]:bg-white/[0.06] data-[highlighted]:text-text"
            >
              <FilePlus2 className="size-4 text-violet-300" /> New sequence
            </Menu.Item>
            <Menu.Separator className="my-1 h-px bg-hairline" />
            <Menu.Label className="label px-2.5 pt-1 pb-1">Saved sequences</Menu.Label>
            <div className="max-h-[300px] overflow-auto">
              {library.length === 0 && <p className="px-2.5 py-3 text-[12px] text-faint">Nothing saved yet. Recordings are saved here automatically.</p>}
              {library.map((x) => {
                const current = seq.savedId === x.id;
                return (
                  <Menu.Item
                    key={x.id}
                    onSelect={() => {
                      if (current && !seq.dirty) return;
                      withUndo(`Loaded “${x.name}”.`, () => st().loadSequence(x.id));
                    }}
                    className={clsx(
                      "group flex cursor-pointer items-center gap-2.5 rounded-[9px] py-2 pr-1.5 pl-2.5 outline-none data-[highlighted]:bg-white/[0.06]",
                      current && "bg-violet-500/10",
                    )}
                  >
                    <span className={clsx("size-1.5 shrink-0 rounded-full", current ? "bg-lime" : "bg-transparent")} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-[13px] font-medium text-text">{x.name}</span>
                      <span className="block text-[11px] text-faint">
                        <span className="num">{x.steps.length}</span> steps · {ago(x.updatedAt)}
                        {x.useAnchor && x.anchor ? ` · ${x.anchor.process || x.anchor.title}` : ""}
                      </span>
                    </span>
                    <button
                      aria-label={`Duplicate ${x.name}`}
                      title="Duplicate"
                      onClick={(e) => {
                        e.stopPropagation();
                        const c = st().duplicateSequence(x.id);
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
                        remove(x);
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
        onClick={save}
        disabled={!seq.dirty && !!seq.savedId}
        className={clsx(
          "flex h-10 cursor-pointer items-center gap-1.5 rounded-[10px] px-3.5 text-[13px] font-medium transition-[filter,opacity]",
          seq.dirty || !seq.savedId
            ? "bg-[linear-gradient(135deg,#7B5CF0,#AE63F0)] text-white shadow-[0_8px_24px_-10px_rgba(123,92,240,0.9)] hover:brightness-110"
            : "cursor-default border border-hairline text-faint",
        )}
      >
        <Save className="size-4" /> Save
      </button>
      <button
        onClick={() => setSaveAs(true)}
        className="h-10 cursor-pointer rounded-[10px] border border-hairline px-3 text-[13px] text-muted transition-colors hover:border-hairline-strong hover:text-text"
      >
        Save as
      </button>

      <NameDialog
        open={saveAs}
        onOpenChange={setSaveAs}
        title="Save as a new sequence"
        initial={uniqueName(library, `${seq.name} copy`)}
        confirm="Save"
        onConfirm={(name) => {
          const saved = st().saveSequenceAs(name);
          play("save");
          toast.success(`Saved “${saved.name}”.`);
        }}
      />
    </div>
  );
}
