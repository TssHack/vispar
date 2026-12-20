/** A server that answers the catalogue routes. One with a key is asked with the key in the path. */
export type Endpoint = { base: string; key: string };

const clean = (base: string | undefined) => (base ?? '').trim().replace(/\/+$/, '');
const hostOf = (base: string) => /^https?:\/\/([^/]+)/i.exec(base)?.[1]?.toLowerCase();

/**
 * Where a build reads the catalogue, in order.
 * - Nothing set: the public server.
 * - A base alone: that server only. It is a proxy that keeps its key to itself.
 * - A base and a key: an installed app asks that server first and keeps the public one in reserve. A
 *   page in a browser uses the public one, because the other sends no CORS headers.
 */
export function endpointsFor(env: { base?: string; key?: string }, publicBase: string, browser: boolean): Endpoint[] {
  const shared = { base: clean(publicBase), key: '' };
  const own = { base: clean(env.base), key: (env.key ?? '').trim() };
  // The public server adds its own key: never send it one.
  if (!own.base || hostOf(own.base) === hostOf(shared.base)) return [shared];
  if (!own.key) return [own];
  return browser ? [shared] : [own, shared];
}

/** How long a server that failed is asked last. Doubles with each failure in a row. */
const REST_MS = 3 * 60_000;
const MAX_REST_MS = 48 * 60_000;

/** Remembers which servers failed lately, so one that is down does not slow every request. */
export function createRotation(endpoints: Endpoint[], now: () => number = Date.now) {
  const state = new Map(endpoints.map((e) => [e, { until: 0, failures: 0, workedAt: 0 }]));
  const of = (e: Endpoint) => state.get(e)!;
  return {
    order(): Endpoint[] {
      const at = now();
      const resting = endpoints.filter((e) => of(e).until > at);
      // When all of them failed, the one that worked last is the best guess.
      return [...endpoints.filter((e) => of(e).until <= at), ...resting.sort((a, b) => of(b).workedAt - of(a).workedAt)];
    },
    failed(e: Endpoint) {
      const s = of(e);
      // Requests that were under way together fail together: that is one failure, not several.
      if (s.until > now()) return;
      s.until = now() + Math.min(REST_MS * 2 ** s.failures, MAX_REST_MS);
      s.failures += 1;
    },
    worked: (e: Endpoint) => void state.set(e, { until: 0, failures: 0, workedAt: now() }),
  };
}
