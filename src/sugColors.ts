// Suggestion-bar colours. Keep in sync with suggestColors() in native/kotlin/OpenKeysIME.kt and Theme.fit() in Theme.kt.
export type SugKind = 'normal' | 'learned' | 'anime' | 'urban';

export const SUG_KINDS: {kind: SugKind; key: string; label: string; hint: string; dark: string; light: string}[] = [
  {kind: 'normal', key: 'sugColorNormal', label: 'Normal words', hint: 'Built-in dictionary (follows the theme text colour)', dark: '', light: ''},
  {kind: 'anime', key: 'sugColorAnime', label: 'Anime & manga words', hint: 'Lime green by default', dark: '#7CFC00', light: '#2E7D00'},
  {kind: 'urban', key: 'sugColorUrban', label: 'Urban Dictionary words', hint: 'Blue by default', dark: '#4DA3FF', light: '#0B57D0'},
  {kind: 'learned', key: 'sugColorLearned', label: 'Learned words', hint: 'Yellow by default', dark: '#FFD83D', light: '#9A6B00'},
];

export const SUG_SWATCHES = ['#FFFFFF', '#7CFC00', '#4DA3FF', '#FFD83D', '#FF8A65', '#FF4D6D', '#BB86FC', '#2DD4BF'];

const rgb = (h: string): [number, number, number] | null => {
  let s = (h || '').trim().replace(/^#/, '');
  if (s.length === 3) s = s.split('').map(c => c + c).join('');
  if (!/^[0-9a-fA-F]{6}$/.test(s)) return null;
  return [parseInt(s.slice(0, 2), 16), parseInt(s.slice(2, 4), 16), parseInt(s.slice(4, 6), 16)];
};
export const validHex = (h: string) => rgb(h) !== null;
const hex = (c: number[]) => '#' + c.map(v => Math.round(Math.max(0, Math.min(255, v))).toString(16).padStart(2, '0')).join('').toUpperCase();
const lin = (v: number) => { const c = v / 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
const relLum = (c: number[]) => 0.2126 * lin(c[0]) + 0.7152 * lin(c[1]) + 0.0722 * lin(c[2]);
const contrast = (a: number[], b: number[]) => { const x = relLum(a), y = relLum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
const lum = (c: number[]) => (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255;

/** Nudge fg towards white (dark bg) / black (light bg) until it is readable on bg. */
export function fit(fg: string, bg: string, min = 4.5): string {
  const f = rgb(fg), b = rgb(bg);
  if (!f || !b || contrast(f, b) >= min) return fg;
  const t = lum(b) > 0.5 ? [0, 0, 0] : [255, 255, 255];
  for (let i = 1; i <= 20; i++) {
    const x = f.map((v, k) => v + (t[k] - v) * i * 0.05);
    if (contrast(x, b) >= min) return hex(x);
  }
  return hex(t);
}

/** The colour the keyboard will draw each kind of suggestion in, for a theme (bg / keyText). */
export function resolveSugColors(cfg: any, bg: string, keyText: string): Record<SugKind, string> {
  const light = (rgb(bg) ? lum(rgb(bg)!) : 0) > 0.5;
  const fitOn = cfg.sugColorFit !== false;
  const out: any = {};
  for (const k of SUG_KINDS) {
    const custom = validHex(cfg[k.key] || '') ? (cfg[k.key] as string) : '';
    if (k.kind === 'normal') out.normal = custom ? (fitOn ? fit(custom, bg) : custom) : keyText;
    else out[k.kind] = custom ? (fitOn ? fit(custom, bg) : custom) : fit(light ? k.light : k.dark, bg);
  }
  return out;
}
