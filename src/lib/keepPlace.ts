type Title = { type: string; id: number };
const same = (a: Title | undefined) => (b: Title) => !!a && a.type === b.type && a.id === b.id;
const keyOf = (t: Title) => `${t.type}:${t.id}`;

/**
 * What a row shows when the list behind it changes. While the viewer is somewhere inside the row, nothing
 * they can see may move: what is new waits at the end, and takes its own place once they leave.
 */
export function keepPlace<T extends Title>(shown: T[], next: T[], inside: boolean): T[] {
  if (!inside || !shown.length) return next;
  const here = new Set(shown.map(keyOf));
  return [...shown, ...next.filter((t) => !here.has(keyOf(t)))];
}

/** `items` are on screen, `latest` is the newest list: the same one, unless the slide on screen is not in it. */
export type Slides<T> = { items: T[]; index: number; latest: T[] };

/** The slider after its list changed: the slide on screen stays, in its new position. */
export function keepSlide<T extends Title>(shown: Slides<T>, latest: T[]): Slides<T> {
  const current = shown.items[shown.index];
  if (!current) return { items: latest, index: 0, latest };
  const at = latest.findIndex(same(current));
  return at < 0 ? { ...shown, latest } : { items: latest, index: at, latest };
}

/** The slider after moving to slide `n` of those on screen. */
export function toSlide<T extends Title>(shown: Slides<T>, n: number): Slides<T> {
  return { items: shown.latest, index: Math.max(0, shown.latest.findIndex(same(shown.items[n]))), latest: shown.latest };
}
