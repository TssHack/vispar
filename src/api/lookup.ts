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
