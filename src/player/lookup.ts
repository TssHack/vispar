/** `failed` can be tried again; `missing` means the catalogue answered and does not have it. */
export type Lookup = 'ready' | 'loading' | 'failed' | 'missing';

type Request = { fetchStatus: 'fetching' | 'paused' | 'idle'; isError: boolean };

/** Where the search for something to play stands. `found`: the film or the episode has a file. */
export function lookupState(found: boolean, request: Request): Lookup {
  if (found) return 'ready';
  if (request.fetchStatus === 'fetching') return 'loading';
  // A paused request waits for the network, perhaps for good.
  return request.isError || request.fetchStatus === 'paused' ? 'failed' : 'missing';
}
