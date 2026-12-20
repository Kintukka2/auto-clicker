import { Volume2 } from "lucide-react";
import type { ReactNode } from "react";
import { toast } from "sonner";
import { api, inTauri } from "../lib/bridge";
import { play } from "../lib/sound";
import { useStore } from "../lib/store";
import { Kbd, Panel, Slider, Switch } from "../components/ui";

const KEYS = ["F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", "Pause", "ScrollLock", "Insert", "Home", "End"];

function Row({ title, desc, children }: { title: string; desc?: ReactNode; children: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-6 border-b border-hairline py-3 last:border-0 last:pb-0 first:pt-0">
      <div className="min-w-0">
        <p className="text-[13px] font-medium">{title}</p>
        {desc && <p className="text-[12px] text-muted">{desc}</p>}
      </div>
      <div className="shrink-0">{children}</div>
    </div>
  );
}

function KeySelect({ value, onChange, label }: { value: string; onChange: (v: string) => void; label: string }) {
  return (
    <select
      aria-label={label}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className="num h-8 cursor-pointer rounded-[9px] border border-hairline bg-surface-2 px-2 text-[12px] text-violet-300 outline-none focus:border-violet-500/60"
    >
      {KEYS.map((k) => (
        <option key={k} value={k}>
          {k}
        </option>
      ))}
    </select>
  );
}

export function SettingsPage() {
  const s = useStore((st) => st.settings);
  const setSettings = useStore((st) => st.setSettings);

  const setHotkey = async (which: "toggle" | "record", key: string) => {
    const next = { ...s.hotkeys, [which]: key };
    try {
      await api.setHotkeys(next);
      setSettings({ hotkeys: next });
      toast(`${which === "toggle" ? "Start/stop" : "Record"} is now ${key}.`);
    } catch (e) {
      play("error");
      toast.error(String(e));
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <Panel title="Hotkeys" hint="Work from any app">
        <Row title="Start or stop" desc="Runs the clicker or sequence you last set up.">
          <KeySelect label="Start or stop hotkey" value={s.hotkeys.toggle} onChange={(k) => setHotkey("toggle", k)} />
        </Row>
        <Row title="Record" desc="Press once to start recording, again to stop.">
          <KeySelect label="Record hotkey" value={s.hotkeys.record} onChange={(k) => setHotkey("record", k)} />
        </Row>
        <Row title="Command menu" desc="Search every action and preset.">
          <span className="flex gap-1"><Kbd>Ctrl</Kbd><Kbd>K</Kbd></span>
        </Row>
      </Panel>

      <Panel title="Safety">
        <Row title="Corner stop" desc="Move the mouse into the very top-left corner of your main display to stop right away. Other monitors, and spots Cadence clicks itself, don't count.">
          <Switch label="Corner stop" checked={s.failsafe} onChange={(failsafe) => setSettings({ failsafe })} />
        </Row>
      </Panel>

      <Panel title="Sound">
        <Row title="Sound effects" desc="Short cues for start, stop, countdown and recording.">
          <Switch label="Sound effects" checked={s.sound} onChange={(sound) => setSettings({ sound })} />
        </Row>
        <Row title="Volume">
          <div className="flex w-56 items-center gap-3">
            <Slider label="Volume" value={s.volume} onChange={(volume) => setSettings({ volume })} />
            <button aria-label="Test sound" onClick={() => play("start")} className="cursor-pointer text-muted transition-colors hover:text-violet-300">
              <Volume2 className="size-4" />
            </button>
          </div>
        </Row>
      </Panel>

      <Panel title="Window">
        <Row title="Always on top" desc="Keep Cadence above other windows.">
          <Switch label="Always on top" checked={s.alwaysOnTop} onChange={(alwaysOnTop) => setSettings({ alwaysOnTop })} />
        </Row>
        <Row title="Screen glow" desc="A soft glow around every screen while recording (red) or running (orange). Clicks pass straight through it.">
          <Switch label="Screen glow" checked={s.overlay !== false} onChange={(overlay) => setSettings({ overlay })} />
        </Row>
        <Row title="Reduce motion" desc="Turn off the breathing glow and click ripples.">
          <Switch label="Reduce motion" checked={s.reduceMotion} onChange={(reduceMotion) => setSettings({ reduceMotion })} />
        </Row>
      </Panel>

      <Panel title="About">
        <p className="text-[12px] text-muted">
          Cadence 1.4 · {inTauri ? "Windows" : "Browser preview (simulated clicks)"} · Settings and presets stay on this computer.
          Some games and anti-cheat systems block simulated input; use it where automation is allowed.
        </p>
      </Panel>
    </div>
  );
}
