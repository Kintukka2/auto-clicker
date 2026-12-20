import clsx from "clsx";
import { motion } from "motion/react";
import { Bookmark, ListOrdered, Minimize2, Minus, MousePointerClick, Pin, Search, Settings2, X } from "lucide-react";
import { appWindow, inTauri } from "../lib/bridge";
import { useStore, type Page } from "../lib/store";
import { StatusPill } from "./Core";
import { IconButton, Kbd } from "./ui";

export function Mark({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 64 64" fill="none" className={className} aria-hidden>
      <defs>
        <linearGradient id="mk" x1="10" y1="8" x2="54" y2="56" gradientUnits="userSpaceOnUse">
          <stop stopColor="#ADA0F5" />
          <stop offset=".55" stopColor="#7B5CF0" />
          <stop offset="1" stopColor="#AE63F0" />
        </linearGradient>
      </defs>
      <circle cx="32" cy="32" r="21" stroke="url(#mk)" strokeWidth="5" />
      <circle cx="32" cy="32" r="6.5" fill="url(#mk)" />
      <circle cx="49.5" cy="15.5" r="5" fill="#FF8A36" />
    </svg>
  );
}

export function TitleBar({ onMini }: { onMini: () => void }) {
  const pinned = useStore((s) => s.settings.alwaysOnTop);
  const setSettings = useStore((s) => s.setSettings);
  return (
    <header data-tauri-drag-region className="relative z-20 flex h-11 shrink-0 items-center gap-3 border-b border-hairline pr-1.5 pl-4">
      <div data-tauri-drag-region className="flex items-center gap-2">
        <Mark className="size-[18px]" />
        <span data-tauri-drag-region className="text-[14px] font-semibold tracking-tight">Cadence</span>
        <span data-tauri-drag-region className="num text-[11px] text-faint">1.4</span>
      </div>
      <div data-tauri-drag-region className="absolute left-1/2 -translate-x-1/2">
        <StatusPill />
      </div>
      <div className="ml-auto flex items-center">
        <IconButton label={pinned ? "Unpin" : "Keep on top"} active={pinned} onClick={() => setSettings({ alwaysOnTop: !pinned })}>
          <Pin className="size-[15px]" />
        </IconButton>
        <IconButton label="Mini mode" onClick={onMini}>
          <Minimize2 className="size-[15px]" />
        </IconButton>
        {inTauri && (
          <>
            <IconButton label="Minimize" onClick={() => appWindow().then((w) => w?.minimize())}>
              <Minus className="size-4" />
            </IconButton>
            <IconButton label="Close" danger onClick={() => appWindow().then((w) => w?.close())}>
              <X className="size-4" />
            </IconButton>
          </>
        )}
      </div>
    </header>
  );
}

const NAV: { page: Page; label: string; icon: typeof MousePointerClick; key: string }[] = [
  { page: "clicker", label: "Clicker", icon: MousePointerClick, key: "1" },
  { page: "sequence", label: "Sequence", icon: ListOrdered, key: "2" },
  { page: "presets", label: "Presets", icon: Bookmark, key: "3" },
  { page: "settings", label: "Settings", icon: Settings2, key: "4" },
];

export function Rail() {
  const page = useStore((s) => s.page);
  const setPage = useStore((s) => s.setPage);
  const mode = useStore((s) => s.mode);
  const set = useStore((s) => s.set);
  return (
    <nav aria-label="Main" className="flex w-[184px] shrink-0 flex-col gap-1 border-r border-hairline p-3">
      {NAV.map((n) => {
        const active = page === n.page;
        const Icon = n.icon;
        return (
          <button
            key={n.page}
            onClick={() => setPage(n.page)}
            aria-current={active ? "page" : undefined}
            className={clsx(
              "relative flex h-9 cursor-pointer items-center gap-2.5 rounded-[10px] px-3 text-[13px] font-medium transition-colors duration-150",
              active ? "text-text" : "text-muted hover:bg-white/[0.03] hover:text-text",
            )}
          >
            {active && (
              <motion.span
                layoutId="rail-active"
                transition={{ type: "spring", stiffness: 500, damping: 40 }}
                className="absolute inset-0 rounded-[10px] border border-hairline-strong bg-white/[0.05]"
              >
                <span className="absolute top-2 bottom-2 -left-3 w-[3px] rounded-r-full bg-violet-500 shadow-[0_0_12px_#7B5CF0]" />
              </motion.span>
            )}
            <Icon className={clsx("relative size-4", active && "text-violet-300")} />
            <span className="relative">{n.label}</span>
            {(n.page === "clicker" || n.page === "sequence") && mode === n.page && (
              <span className="relative ml-auto size-1.5 rounded-full bg-lime" title="Runs on start" />
            )}
          </button>
        );
      })}
      <div className="mt-auto">
        <button
          onClick={() => set({ paletteOpen: true })}
          className="flex h-9 w-full cursor-pointer items-center gap-2 rounded-[10px] border border-hairline px-3 text-[12px] text-faint transition-colors hover:border-hairline-strong hover:text-muted"
        >
          <Search className="size-3.5" /> Search
          <span className="ml-auto flex gap-0.5"><Kbd>Ctrl</Kbd><Kbd>K</Kbd></span>
        </button>
      </div>
    </nav>
  );
}
