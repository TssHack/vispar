import { QueryClient, QueryObserver, onlineManager } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { lookupState } from '../src/player/lookup';

const observe = (queryFn: () => Promise<unknown>) =>
  new QueryObserver(new QueryClient({ defaultOptions: { queries: { retry: false } } }), { queryKey: ['x'], queryFn });
/** The state the player sees once the request has settled. */
const settled = async (queryFn: () => Promise<unknown>) => {
  const observer = observe(queryFn);
  const stop = observer.subscribe(() => {});
  await observer.refetch();
  stop();
  return observer.getCurrentResult();
};

describe('looking up what to play', () => {
  afterEach(() => onlineManager.setOnline(true));

  it('is loading while the request runs, not an invalid link', () => {
    const observer = observe(() => new Promise(() => {}));
    const stop = observer.subscribe(() => {});
    expect(lookupState(false, observer.getCurrentResult())).toBe('loading');
    stop();
  });

  it('can be tried again after a failure', async () => {
    const result = await settled(() => Promise.reject(new Error('500')));
    expect(lookupState(false, result)).toBe('failed');
  });

  it('does not wait without end for a network that is off', () => {
    onlineManager.setOnline(false);
    const observer = observe(() => Promise.resolve([]));
    const stop = observer.subscribe(() => {});
    expect(lookupState(false, observer.getCurrentResult())).toBe('failed');
    stop();
  });

  it('says so when the catalogue no longer has the film or the episode', async () => {
    expect(lookupState(false, await settled(() => Promise.resolve([])))).toBe('missing');
    expect(lookupState(false, { fetchStatus: 'idle', isError: false })).toBe('missing');
  });

  it('plays what it has, whatever a refresh in the background does', () => {
    expect(lookupState(true, { fetchStatus: 'fetching', isError: true })).toBe('ready');
  });
});
