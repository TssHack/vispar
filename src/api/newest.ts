import type { Poster } from './types';

/** The home page looks for newer titles when the viewer comes back and it has not done so for this long. */
export const NEWEST_AFTER_MS = 60 * 60_000;
/** After a long time away, look at this many pages at most. */
const MAX_PAGES = 3;

/** Whether a list whose first page came in at `at` (0: not yet) is due for another look. */
export const isDue = (at: number, now: number) => at > 0 && now - at >= NEWEST_AFTER_MS;

/** The newest titles, up to the page that reaches what is already `known`. */
export async function fetchNewest(known: Poster[], page: (n: number) => Promise<Poster[]>): Promise<Poster[]> {
  const ids = new Set(known.map((p) => p.id));
  const out: Poster[] = [];
  for (let n = 0; n < MAX_PAGES; n++) {
    const items = await page(n);
    out.push(...items);
    if (!items.length || items.some((p) => ids.has(p.id))) break;
  }
  return out;
}
