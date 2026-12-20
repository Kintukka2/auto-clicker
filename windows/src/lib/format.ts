export function fmtElapsed(ms: number) {
  const s = Math.floor(ms / 1000);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = s % 60;
  const pad = (n: number) => n.toString().padStart(2, "0");
  return h > 0 ? `${h}:${pad(m)}:${pad(sec)}` : `${pad(m)}:${pad(sec)}`;
}

export function fmtCount(n: number) {
  return n.toLocaleString("en-US");
}

export function fmtMs(ms: number) {
  if (ms >= 60_000) return `${+(ms / 60_000).toFixed(1)} min`;
  if (ms >= 1000) return `${+(ms / 1000).toFixed(2)} s`;
  return `${Math.round(ms)} ms`;
}

export const cpsOf = (intervalMs: number) => (intervalMs > 0 ? 1000 / intervalMs : 0);

export function fmtCps(cps: number) {
  if (cps >= 100) return Math.round(cps).toString();
  if (cps >= 10) return cps.toFixed(1);
  return cps.toFixed(2);
}
