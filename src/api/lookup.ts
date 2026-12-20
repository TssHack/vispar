import type { ContentType, Poster } from './types';

/** What a movie or series page shows for its title. */
export type DetailState = 'ready' | 'loading' | 'error' | 'missing';

/**
 * "Not found" is only true once the catalogue has answered. A failed request, or one that waits for
 * the connection to come back, says nothing about the title.
 */
export function detailState(q: { data: unknown; isLoading: boolean; isError: boolean; isPaused: boolean }): DetailState {
  if (q.data) return 'ready';
  if (q.isLoading) return 'loading';
  return q.isError || q.isPaused ? 'error' : 'missing';
}

type Lookup = {
  type: ContentType;
  id: number;
  /** The name this title was saved under, when there is one. */
  title?: string;
  search: (title: string) => Promise<Poster[]>;
  list: (page: number) => Promise<Poster[]>;
  maxPages: number;
};

/**
 * Finds one title without a "get by id" endpoint. The lists only reach the newest titles, so a saved
 * name is searched for first; the list pages are the only way for a bare link.
 */
export async function lookUp({ type, id, title, search, list, maxPages }: Lookup): Promise<Poster | null> {
  let searchError: unknown = null;
  if (title?.trim()) {
    try {
      // Films and series are numbered separately, so the id alone can name a different title.
      const hit = (await search(title)).find((p) => p.type === type && p.id === id);
      if (hit) return hit;
    } catch (error) {
      searchError = error;
    }
  }
  for (let page = 0; page < maxPages; page++) {
    const items = await list(page);
    const hit = items.find((p) => p.id === id);
    if (hit) return hit;
    if (items.length === 0) break;
  }
  // Without the search the title may still exist further back than the pages read here.
  if (searchError) throw searchError;
  return null;
}

/** The catalogue is searched from this many letters on. */
export const MIN_SEARCH = 2;

/** Whether the answer for what is typed now is still to come: typing has not settled, or the request is out. */
export function searchWaiting(typed: string, searched: string, isPending: boolean): boolean {
  const text = typed.trim();
  return text.length >= MIN_SEARCH && (text !== searched || isPending);
}
