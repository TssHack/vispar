type Paging = { hasNextPage: boolean; isFetchingNextPage: boolean; isFetchNextPageError: boolean };

const MIN_RESULTS = 24;
const MAX_AUTO_PAGES = 15;

/** The last attempt at another page failed, and it is not being tried again right now. */
export const pageFailed = (q: Paging) => q.isFetchNextPageError && !q.isFetchingNextPage;

/** Whether reaching the end of the list fetches more. After a failure only the retry button does. */
export const loadsMore = (q: Paging) => q.hasNextPage && !q.isFetchingNextPage && !q.isFetchNextPageError;

/**
 * Whether a filtered list fetches another page by itself: too few matches so far, and more to read.
 * A failed page ends it. The next attempt is the viewer's, or the same request would repeat for as
 * long as the connection is down.
 */
export function searchesOn(q: Paging, s: { filtering: boolean; found: number; pages: number }): boolean {
  return s.filtering && s.found < MIN_RESULTS && q.hasNextPage && s.pages < MAX_AUTO_PAGES && !pageFailed(q);
}
