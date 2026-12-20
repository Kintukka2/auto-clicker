import { useEffect, useState } from "react";
import { api } from "./lib/bridge";

/** Full-screen overlay window: crosshair follows the mouse, click to pick, Esc to cancel. */
export function Picker() {
  const [m, setM] = useState({ x: -100, y: -100 });
  const [phys, setPhys] = useState<[number, number]>([0, 0]);

  useEffect(() => {
    document.documentElement.classList.add("picker");
    const move = (e: MouseEvent) => setM({ x: e.clientX, y: e.clientY });
    const key = (e: KeyboardEvent) => e.key === "Escape" && api.pickerDone(true);
    window.addEventListener("mousemove", move);
    window.addEventListener("keydown", key);
    const id = setInterval(() => api.cursorPos().then(setPhys).catch(() => {}), 40);
    return () => {
      window.removeEventListener("mousemove", move);
      window.removeEventListener("keydown", key);
      clearInterval(id);
    };
  }, []);

  const flipX = m.x > window.innerWidth - 220;
  const flipY = m.y > window.innerHeight - 90;

  return (
    <div
      className="fixed inset-0 cursor-none bg-[rgba(11,9,16,0.28)]"
      onMouseDown={(e) => {
        e.preventDefault();
        api.pickerDone(e.button !== 0);
      }}
      onContextMenu={(e) => e.preventDefault()}
    >
      {/* instructions */}
      <div className="pointer-events-none fixed top-6 left-1/2 flex -translate-x-1/2 items-center gap-3 rounded-full border border-white/10 bg-[#141119]/90 px-4 py-2 text-[13px] text-text shadow-2xl backdrop-blur">
        <span className="size-2 rounded-full bg-ember shadow-[0_0_10px_#FF8A36]" />
        Click the spot to use <span className="text-faint">·</span> <span className="text-muted">Esc or right-click to cancel</span>
      </div>
      {/* crosshair lines */}
      <div className="pointer-events-none fixed top-0 bottom-0 w-px bg-violet-300/50" style={{ left: m.x }} />
      <div className="pointer-events-none fixed right-0 left-0 h-px bg-violet-300/50" style={{ top: m.y }} />
      {/* reticle */}
      <div className="pointer-events-none fixed size-9 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-violet-300 shadow-[0_0_0_4px_rgba(123,92,240,0.25),0_0_24px_rgba(123,92,240,0.7)]" style={{ left: m.x, top: m.y }}>
        <span className="absolute top-1/2 left-1/2 size-1.5 -translate-x-1/2 -translate-y-1/2 rounded-full bg-ember" />
      </div>
      {/* coordinate tag */}
      <div
        className="num pointer-events-none fixed rounded-[8px] border border-white/10 bg-[#141119]/95 px-2.5 py-1.5 text-[12px] text-violet-300 shadow-xl"
        style={{ left: m.x + (flipX ? -150 : 26), top: m.y + (flipY ? -48 : 22) }}
      >
        x {phys[0]} · y {phys[1]}
      </div>
    </div>
  );
}
