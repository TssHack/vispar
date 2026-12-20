import { config } from '@/config';

import { createRotation, type Endpoint } from './endpoints';
import { parsePosterList, parseReleases, parseSearch, parseSeasons } from './parse';
import { playablePosters, playableSeasons } from './playable';
import type { GithubRelease, Poster, Season } from './types';

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status?: number,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

type Opts = { base?: string; key?: string; fetchImpl?: typeof fetch; timeoutMs?: number; reportNetworkFailure?: boolean };

/**
 * Builds an upstream path. The upstream puts the key in the path (and is inconsistent about
 * trailing slashes), so `withKey` mirrors exactly what the Android app sends. In proxy mode
 * there is no key and the Worker appends it.
 */
export function buildUrl(segments: (string | number)[], opts: { trailingSlash?: boolean } & Opts = {}): string {
  const base = (opts.base ?? config.endpoints[0]!.base).replace(/\/+$/, '');
  const key = opts.key ?? config.endpoints[0]!.key;
  const parts = segments.map((s) => encodeURIComponent(String(s)));
  if (key) parts.push(encodeURIComponent(key));
  return `${base}/${parts.join('/')}${opts.trailingSlash ? '/' : ''}`;
}

let onNetworkFailure: (() => void) | null = null;

/**
 * Called when a request fails because the network or the server did not answer (not for an HTTP
 * error status: that means the server is reachable). The connection monitor uses it to re-check.
 */
export function setNetworkFailureHandler(handler: (() => void) | null) {
  onNetworkFailure = handler;
}

export async function fetchJson(url: string, opts: Opts & { headers?: Record<string, string> } = {}): Promise<unknown> {
  const f = opts.fetchImpl ?? fetch;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), opts.timeoutMs ?? config.timeoutMs);
  try {
    let res: Response;
    try {
      res = await f(url, { signal: ctrl.signal, headers: { Accept: 'application/json', ...opts.headers } });
    } catch (e) {
      if (opts.reportNetworkFailure !== false) onNetworkFailure?.();
      if ((e as Error)?.name === 'AbortError') throw new ApiError('timeout');
      throw new ApiError((e as Error)?.message ?? 'network');
    }
    if (!res.ok) throw new ApiError(`HTTP ${res.status}`, res.status);
    try {
      return await res.json();
    } catch (e) {
      // The body stalled past the timeout, or it is not JSON: only the first says anything about the network.
      if ((e as Error)?.name === 'AbortError') {
        if (opts.reportNetworkFailure !== false) onNetworkFailure?.();
        throw new ApiError('timeout');
      }
      throw new ApiError((e as Error)?.message ?? 'invalid response');
    }
  } finally {
    clearTimeout(timer);
  }
}

const rotation = createRotation(config.endpoints);
/** With another server to turn to, waiting the full time for a silent one only delays the viewer. */
const FIRST_TRY_MS = 10_000;

/** Reads one catalogue route from the first server that answers it. */
async function read(segments: (string | number)[], o: Opts & { trailingSlash?: boolean } = {}): Promise<{ json: unknown; own: boolean }> {
  const servers: Endpoint[] = o.base !== undefined || o.key !== undefined ? [{ base: o.base ?? config.endpoints[0]!.base, key: o.key ?? '' }] : rotation.order();
  for (const [i, server] of servers.entries()) {
    const last = i === servers.length - 1;
    try {
      const json = await fetchJson(buildUrl(segments, { ...o, ...server }), {
        ...o,
        timeoutMs: o.timeoutMs ?? (last ? undefined : FIRST_TRY_MS),
        reportNetworkFailure: last ? o.reportNetworkFailure : false,
      });
      rotation.worked(server);
      return { json, own: server.key !== '' };
    } catch (error) {
      rotation.failed(server);
      if (last) throw error;
    }
  }
  throw new ApiError('network');
}

/** The public server has already left out what cannot be played; any other answer is cleaned here. */
async function posters(segments: (string | number)[], parse: (json: unknown) => Poster[], o?: Opts & { trailingSlash?: boolean }): Promise<Poster[]> {
  const { json, own } = await read(segments, o);
  return own ? playablePosters(parse(json)) : parse(json);
}

export const api = {
  movies: (page: number, o?: Opts): Promise<Poster[]> => posters(['movie', 'by', 'filtres', 0, 'created', page], (json) => parsePosterList(json, 'movie'), o),

  series: (page: number, o?: Opts): Promise<Poster[]> => posters(['serie', 'by', 'filtres', 0, 'created', page], (json) => parsePosterList(json, 'serie'), o),

  seasons: async (seriesId: number, o?: Opts): Promise<Season[]> => {
    const { json, own } = await read(['season', 'by', 'serie', seriesId], { ...o, trailingSlash: true });
    return own ? playableSeasons(parseSeasons(json)) : parseSeasons(json);
  },

  search: async (query: string, o?: Opts): Promise<Poster[]> => {
    const q = query.trim();
    if (!q) return [];
    return posters(['search', q], parseSearch, { ...o, trailingSlash: true });
  },

  releases: async (o?: Opts): Promise<GithubRelease[]> =>
    parseReleases(
      await fetchJson(`https://api.github.com/repos/${config.githubRepo}/releases?per_page=10`, {
        reportNetworkFailure: false,
        ...o,
        // GitHub requires a User-Agent; browsers set their own and forbid overriding it.
        headers: typeof navigator !== 'undefined' && navigator.product !== 'ReactNative' ? {} : { 'User-Agent': 'vispar-App' },
      }),
    ),
};
