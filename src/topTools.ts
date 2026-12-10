// Order / visibility of the buttons above the keyboard. Keep in sync with TopTools.layout() in native/kotlin/TopTools.kt.
import {TOP_TOOLS} from './config';

export type TopItem = {id: string; label: string; plugin: boolean};

const LEGACY_DEFAULT = ['emoji', 'clip', 'piano', 'settings'];

/** known = plugin buttons the keyboard has seen: [{id: 'js:plugin.action', glyph}] */
export function resolveTop(cfg: any, known: {id: string; glyph: string}[]): {items: TopItem[]; hidden: string[]} {
  const builtin = TOP_TOOLS.map(t => t[0]);
  const avail: TopItem[] = [
    ...TOP_TOOLS.map(([id, label]) => ({id, label, plugin: false})),
    ...known.map(k => ({id: k.id, label: `${k.glyph}  ${k.id.slice(3)}`, plugin: true})),
  ];
  const ids = avail.map(a => a.id);
  const hasNew = Array.isArray(cfg.topOrder);
  const legacy: string[] = Array.isArray(cfg.topTools) ? cfg.topTools.filter((k: string) => k !== 'abc') : LEGACY_DEFAULT;
  const saved: string[] = hasNew ? cfg.topOrder : legacy;
  const hiddenSaved: string[] = Array.isArray(cfg.topHidden) ? cfg.topHidden : hasNew ? [] : builtin.filter(b => !legacy.includes(b));
  const order: string[] = [];
  saved.filter(i => ids.includes(i)).forEach(i => { if (!order.includes(i)) order.push(i); });
  ids.forEach(i => { if (!order.includes(i)) order.push(i); });
  let hidden = hiddenSaved.filter(i => order.includes(i));
  if (order.every(i => hidden.includes(i))) hidden = hidden.filter(i => i !== 'settings');
  return {items: order.map(i => avail.find(a => a.id === i)!), hidden};
}
