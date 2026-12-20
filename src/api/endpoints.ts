/** A server that answers the catalogue routes. One with a key is asked with the key in the path. */
export type Endpoint = { base: string; key: string };

const clean = (base: string) => base.replace(/\/+$/, '');

/**
 * Where a build reads the catalogue, in order. A build that names its own server and key uses that
 * first and keeps the public one in reserve. A page in a browser always uses the public one.
 */
export function endpointsFor(env: { base?: string; key?: string }, publicBase: string, browser: boolean): Endpoint[] {
  const shared = { base: clean(publicBase), key: '' };
  if (browser || !env.base) return [shared];
  const own = { base: clean(env.base), key: env.key ?? '' };
  if (own.base === shared.base) return [shared];
  return own.key ? [own, shared] : [own];
}

/** How long a server that did not answer is asked last. */
const REST_MS = 3 * 60_000;

/** Remembers which servers failed lately, so one that is down does not slow every request. */
export function createRotation(endpoints: Endpoint[], now: () => number = Date.now) {
  const failedAt = new Map<Endpoint, number>();
  const resting = (e: Endpoint) => now() - (failedAt.get(e) ?? -Infinity) < REST_MS;
  return {
    order: (): Endpoint[] => [...endpoints.filter((e) => !resting(e)), ...endpoints.filter(resting)],
    failed: (e: Endpoint) => void failedAt.set(e, now()),
    worked: (e: Endpoint) => void failedAt.delete(e),
  };
}
