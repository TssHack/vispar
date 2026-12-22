import Constants from 'expo-constants';

import { endpointsFor } from '@/api/endpoints';

type Extra = {
  githubRepo?: string;
  developer?: { name?: string; nameEn?: string; website?: string };
};

const extra = (Constants.expoConfig?.extra ?? {}) as Extra;

/** Public proxy. It holds the upstream key and answers CORS, so no key ships in the app. */
export const DEFAULT_API_BASE = 'https://cdnd.ehsanjs.ir/api';

/**
 * Without settings the app uses the public proxy. EXPO_PUBLIC_API_BASE replaces it:
 * - Alone: another proxy, which keeps the key on its side and sends CORS headers for the web.
 * - With EXPO_PUBLIC_API_KEY: installed apps ask that server themselves and keep the public proxy in
 *   reserve. The key is then part of the app and can be read out of it, so do not set it for a web build.
 */
/** Public HTTPS media relay for plain-HTTP video streams on the web. */
export const DEFAULT_MEDIA_BASE = 'https://cdnd.ehsanjs.ir';

/** Messages and updates sent by hand. A build with a proxy of its own asks that one, never ours. */
const ownProxy = process.env.EXPO_PUBLIC_API_BASE && !process.env.EXPO_PUBLIC_API_KEY ? process.env.EXPO_PUBLIC_API_BASE.replace(/\/+$/, '') : null;

/**
 * HTTPS relay for plain-HTTP media on the web (see media-relay in the backend repo). Empty
 * (`EXPO_PUBLIC_MEDIA_BASE=""`) disables it so the web player explains that browsers block HTTP
 * media. `?mediaBase=` can point at a relay on localhost for testing; any other value in the URL
 * is ignored.
 */
function resolveMediaBase(): string {
  const raw = process.env.EXPO_PUBLIC_MEDIA_BASE;
  const fromEnv = (raw === undefined ? DEFAULT_MEDIA_BASE : raw).replace(/\/+$/, '');
  if (typeof window === 'undefined' || !window.location) return fromEnv;
  const q = new URLSearchParams(window.location.search).get('mediaBase');
  return q && /^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?\/?$/.test(q) ? q.replace(/\/+$/, '') : fromEnv;
}

/** A page in a browser, as opposed to the installed apps (the desktop app is Electron). */
const inBrowser = typeof document !== 'undefined' && typeof navigator !== 'undefined' && !/Electron\//.test(navigator.userAgent);

export const config = {
  mediaBase: resolveMediaBase(),
  endpoints: endpointsFor({ base: process.env.EXPO_PUBLIC_API_BASE, key: process.env.EXPO_PUBLIC_API_KEY }, DEFAULT_API_BASE, inBrowser),
  noticesUrl: `${ownProxy ?? DEFAULT_API_BASE}/notices`,
  timeoutMs: 30_000,
  githubRepo: extra.githubRepo ?? 'tsshack/vispar',
  developer: {
    name: extra.developer?.name ?? 'احسان فضلی',
    nameEn: extra.developer?.nameEn ?? 'Ehsan Fazli',
    website: extra.developer?.website ?? 'https://ehsanfazli.ir',
  },
};

export const repoUrl = `https://github.com/${config.githubRepo}`;
