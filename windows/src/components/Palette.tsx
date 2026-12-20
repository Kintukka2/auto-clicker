import { Command } from "cmdk";
import { AnimatePresence, motion } from "motion/react";
import { Bookmark, Circle, Crosshair, ListOrdered, Maximize2, MousePointerClick, Play, Save, Settings2, Square } from "lucide-react";
import type { ReactNode } from "react";
import { toast } from "sonner";
import { beginRecord, pick, toggle } from "../lib/actions";
import { play } from "../lib/sound";
import { isLive, useStore } from "../lib/store";
import { clickerSummary, sequenceSummary } from "./SequenceHeader";
import { Kbd } from "./ui";

export function Palette({ onMini }: { onMini: () => void }) {
  const open = useStore((s) => s.paletteOpen);
  const set = useStore((s) => s.set);
  const clickers = useStore((s) => s.clickerLibrary);
  const sequences = useStore((s) => s.library);
  const engine = useStore((s) => s.engine);
  const hk = useStore((s) => s.settings.hotkeys);
  const close = () => set({ paletteOpen: false });
  const run = (fn: () => void) => () => {
    close();
    fn();
  };
  const live = isLive(engine);

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          className="fixed inset-0 z-50 flex items-start justify-center bg-black/50 pt-[14vh] backdrop-blur-[2px]"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.12 }}
          onMouseDown={(e) => e.target === e.currentTarget && close()}
        >
          <motion.div
            initial={{ y: -8, scale: 0.98, opacity: 0 }}
            animate={{ y: 0, scale: 1, opacity: 1 }}
            exit={{ y: -6, scale: 0.98, opacity: 0 }}
            transition={{ type: "spring", stiffness: 500, damping: 36 }}
            className="panel w-[520px] overflow-hidden !bg-[#141119]/95 !p-0"
          >
            <Command label="Command menu" loop onKeyDown={(e) => e.key === "Escape" && close()}>
              <Command.Input
                autoFocus
                placeholder="Type a command or preset…"
                className="h-12 w-full border-b border-hairline bg-transparent px-4 text-[14px] outline-none placeholder:text-faint focus-visible:outline-none"
              />
              <Command.List className="max-h-[340px] overflow-auto p-2">
                <Command.Empty className="px-3 py-6 text-center text-[13px] text-muted">No matches.</Command.Empty>
                <Command.Group heading="Run">
                  <Item icon={live ? <Square className="size-4" /> : <Play className="size-4" />} onSelect={run(toggle)} kbd={hk.toggle}>
                    {live ? "Stop" : "Start"}
                  </Item>
                  <Item icon={<Circle className="size-4" />} onSelect={run(beginRecord)} kbd={hk.record}>Record a sequence</Item>
                  <Item icon={<Crosshair className="size-4" />} onSelect={run(() => { useStore.getState().setPage("clicker"); pick({ kind: "clicker" }); })}>Pick a click point</Item>
                  <Item icon={<Save className="size-4" />} onSelect={run(() => { const st = useStore.getState(); const p = st.mode === "sequence" ? st.saveSequence() : st.saveClicker(); play("save"); toast.success(`Saved “${p.name}” to Presets.`); })} kbd="Ctrl S">Save</Item>
                  <Item icon={<Maximize2 className="size-4" />} onSelect={run(onMini)}>Mini mode</Item>
                </Command.Group>
                <Command.Group heading="Go to">
                  <Item icon={<MousePointerClick className="size-4" />} onSelect={run(() => useStore.getState().setPage("clicker"))} kbd="Ctrl 1">Clicker</Item>
                  <Item icon={<ListOrdered className="size-4" />} onSelect={run(() => useStore.getState().setPage("sequence"))} kbd="Ctrl 2">Sequence</Item>
                  <Item icon={<Bookmark className="size-4" />} onSelect={run(() => useStore.getState().setPage("presets"))} kbd="Ctrl 3">Presets</Item>
                  <Item icon={<Settings2 className="size-4" />} onSelect={run(() => useStore.getState().setPage("settings"))} kbd="Ctrl 4">Settings</Item>
                </Command.Group>
                {clickers.length + sequences.length > 0 && (
                  <Command.Group heading="Load preset">
                    {clickers.map((p) => (
                      <Item key={p.id} value={`clicker ${p.name}`} icon={<MousePointerClick className="size-4" />} onSelect={run(() => { const st = useStore.getState(); st.loadClicker(p.id); st.setPage("clicker"); toast(`Loaded “${p.name}”.`); })} hint={clickerSummary(p.clicker)}>
                        {p.name}
                      </Item>
                    ))}
                    {sequences.map((p) => (
                      <Item key={p.id} value={`sequence ${p.name}`} icon={<ListOrdered className="size-4" />} onSelect={run(() => { const st = useStore.getState(); st.loadSequence(p.id); st.setPage("sequence"); toast(`Loaded “${p.name}”.`); })} hint={sequenceSummary(p)}>
                        {p.name}
                      </Item>
                    ))}
                  </Command.Group>
                )}
              </Command.List>
            </Command>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

function Item({ icon, children, onSelect, kbd, hint, value }: { icon: ReactNode; children: ReactNode; onSelect: () => void; kbd?: string; hint?: string; value?: string }) {
  return (
    <Command.Item
      value={value}
      onSelect={onSelect}
      className="flex h-10 cursor-pointer items-center gap-3 rounded-[9px] px-2.5 text-[13px] text-muted data-[selected=true]:bg-white/[0.06] data-[selected=true]:text-text"
    >
      <span className="text-violet-300">{icon}</span>
      <span className="truncate">{children}</span>
      {hint && <span className="truncate text-[12px] text-faint">{hint}</span>}
      {kbd && <span className="ml-auto flex gap-0.5">{kbd.split(" ").map((k) => <Kbd key={k}>{k}</Kbd>)}</span>}
    </Command.Item>
  );
}
