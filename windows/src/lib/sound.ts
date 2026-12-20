import { useStore } from "./store";

export type Sound = "start" | "stop" | "tick" | "pick" | "record" | "error" | "save";

const cache = new Map<Sound, HTMLAudioElement>();

/** Short UI sounds rendered with earshot (see public/sounds). Quiet by default. */
export function play(name: Sound) {
  const { sound, volume } = useStore.getState().settings;
  if (!sound) return;
  let base = cache.get(name);
  if (!base) {
    base = new Audio(`/sounds/${name}.ogg`);
    base.preload = "auto";
    cache.set(name, base);
  }
  const a = base.cloneNode() as HTMLAudioElement;
  a.volume = Math.max(0, Math.min(1, volume * (name === "tick" ? 0.6 : 0.8)));
  void a.play().catch(() => {});
}
