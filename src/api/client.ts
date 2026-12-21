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

type Opts = {
  base?: string;
  key?: string;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
  reportNetworkFailure?: boolean;
  /** Set `false` on optional/helper requests so their failures do not rest a server for the rest of the app. */
  affectRotation?: boolean;
  signal?: AbortSignal;
};

const abortError = () => Object.assign(new Error('aborted'), { name: 'AbortError' });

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
  if (opts.signal?.aborted) throw abortError();
  const f = opts.fetchImpl ?? fetch;
  const ctrl = new AbortController();
  const onAbort = () => ctrl.abort();
  opts.signal?.addEventListener('abort', onAbort, { once: true });
  const timer = setTimeout(() => ctrl.abort(), opts.timeoutMs ?? config.timeoutMs);
  try {
    let res: Response;
    try {
      res = await f(url, { signal: ctrl.signal, headers: { Accept: 'application/json', ...opts.headers } });
    } catch (e) {
      if (opts.signal?.aborted) throw abortError();
      if (opts.reportNetworkFailure !== false) onNetworkFailure?.();
      if ((e as Error)?.name === 'AbortError') throw new ApiError('timeout');
      throw new ApiError((e as Error)?.message ?? 'network');
    }
    if (!res.ok) throw new ApiError(`HTTP ${res.status}`, res.status);
    try {
      return await res.json();
    } catch (e) {
      if (opts.signal?.aborted) throw abortError();
      // The body stalled past the timeout, or it is not JSON: only the first says anything about the network.
      if ((e as Error)?.name === 'AbortError') {
        if (opts.reportNetworkFailure !== false) onNetworkFailure?.();
        throw new ApiError('timeout');
      }
      throw new ApiError((e as Error)?.message ?? 'invalid response');
    }
  } finally {
    clearTimeout(timer);
    opts.signal?.removeEventListener('abort', onAbort);
  }
}

const rotation = createRotation(config.endpoints);
/** With another server to turn to, waiting the full time for a silent one only delays the viewer. */
const OWN_FIRST_MS = 6_000;

type Read = Opts & { trailingSlash?: boolean };
const isList = (json: unknown) => Array.isArray(json);
/** The catalogue is never empty, so an empty first page is a fault. Later pages end the list. */
const isFirstPage = (json: unknown) => Array.isArray(json) && json.length > 0;
const isSearch = (json: unknown) => Array.isArray(json) || Array.isArray((json as { posters?: unknown } | null)?.posters);

/**
 * Reads one catalogue route from the first server that answers it. `valid` recognises a real answer:
 * a server can also say "200" to an error message, which would show as an empty catalogue.
 */
async function read(segments: (string | number)[], valid: (json: unknown) => boolean, o: Read = {}): Promise<{ json: unknown; own: boolean }> {
  if (o.signal?.aborted) throw abortError();
  if (o.base !== undefined || o.key !== undefined) return { json: await fetchJson(buildUrl(segments, o), o), own: !!o.key };
  const servers = rotation.order();
  for (const [i, server] of servers.entries()) {
    const last = i === servers.length - 1;
    try {
      const json = await fetchJson(buildUrl(segments, { ...o, ...server }), {
        ...o,
        timeoutMs: o.timeoutMs ?? (server.key && !last ? OWN_FIRST_MS : undefined),
        reportNetworkFailure: last ? o.reportNetworkFailure : false,
      });
      if (!valid(json)) throw new ApiError('invalid response');
      if (o.affectRotation !== false) rotation.worked(server);
      return { json, own: server.key !== '' };
    } catch (error) {
      if (o.signal?.aborted) throw error;
      // A route it does not know says nothing about the rest of the server.
      if ((error as ApiError).status !== 404 && o.affectRotation !== false) rotation.failed(server);
      if (last) throw error;
    }
  }
  throw new ApiError('network');
}

/** The public server has already left out what cannot be played; any other answer is cleaned here. */
async function posters(segments: (string | number)[], valid: (json: unknown) => boolean, parse: (json: unknown) => Poster[], o?: Read): Promise<Poster[]> {
  const { json, own } = await read(segments, valid, o);
  return own ? playablePosters(parse(json)) : parse(json);
}

export const api = {
  movies: (page: number, o?: Opts): Promise<Poster[]> => posters(['movie', 'by', 'filtres', 0, 'created', page], page ? isList : isFirstPage, (json) => parsePosterList(json, 'movie'), o),

  series: (page: number, o?: Opts): Promise<Poster[]> => posters(['serie', 'by', 'filtres', 0, 'created', page], page ? isList : isFirstPage, (json) => parsePosterList(json, 'serie'), o),

  seasons: async (seriesId: number, o?: Opts): Promise<Season[]> => {
    const { json, own } = await read(['season', 'by', 'serie', seriesId], isList, { ...o, trailingSlash: true });
    return own ? playableSeasons(parseSeasons(json)) : parseSeasons(json);
  },

  search: async (query: string, o?: Opts): Promise<Poster[]> => {
    const q = query.trim();
    if (!q) return [];
    return posters(['search', q], isSearch, parseSearch, { ...o, trailingSlash: true });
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
