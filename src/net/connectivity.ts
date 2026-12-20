import { useSyncExternalStore } from 'react';
import { AppState, Platform } from 'react-native';

import { setNetworkFailureHandler } from '@/api/client';
import { config } from '@/config';

import { shouldProbe, type NetPhase, type NetStatus } from './connectivity-rules';
export type { NetPhase, NetStatus } from './connectivity-rules';

type State = { status: NetStatus; checkedAt: number; phase: NetPhase };

let state: State = { status: 'checking', checkedAt: 0, phase: 'internet' };
const listeners = new Set<() => void>();
const set = (status: NetStatus, phase: NetPhase = 'done') => {
  const same = state.status === status && state.phase === phase;
  state = { status, checkedAt: Date.now(), phase };
  if (!same || status === 'checking') listeners.forEach((l) => l());
};

/** Small, CORS-free endpoints that answer with an empty body. Any one answering means we are online. */
const INTERNET_PROBES = ['https://www.gstatic.com/generate_204', 'https://cp.cloudflare.com/generate_204'];

/** What `accept` makes of the answer to `url`, or false when none arrived within `ms`. Always settles, even if the request never does. */
async function ask(url: string, init: RequestInit, ms: number, accept: (res: Response) => boolean): Promise<boolean> {
  const ctrl = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const late = new Promise<false>((resolve) => {
    timer = setTimeout(() => {
      resolve(false);
      ctrl.abort();
    }, ms);
  });
  try {
    return await Promise.race([fetch(url, { ...init, cache: 'no-store', signal: ctrl.signal }).then(accept), late]);
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}

/** True as soon as one of them is, false once none of them was. */
const anyOf = (checks: Promise<boolean>[]): Promise<boolean> =>
  new Promise((resolve) => {
    const all = checks.map(async (check) => {
      if (await check) resolve(true);
    });
    void Promise.all(all).then(() => resolve(false));
  });

export async function hasInternet(ms = 4500): Promise<boolean> {
  if (Platform.OS === 'web' && typeof navigator !== 'undefined' && navigator.onLine === false) return false;
  return anyOf(INTERNET_PROBES.map((u) => ask(u, { method: 'GET', mode: 'no-cors' }, ms, () => true)));
}

/**
 * Is the content server answering? Asks its tiny `/health` endpoint instead of downloading a
 * catalog page: any HTTP answer below 500 proves the server is up (a proxy without `/health`
 * simply says 404), so a slow link or a big upstream response cannot make the splash fail.
 */
const answers = (base: string): Promise<boolean> =>
  ask(`${base}/health`, { headers: { Accept: 'application/json' } }, 15_000, (res) => res.status < 500);

/** True as soon as any of the catalogue servers answers. */
const apiReachable = (): Promise<boolean> => anyOf(config.endpoints.map(({ base }) => answers(base)));

let inflight: Promise<NetStatus> | null = null;

/** Runs the two-step probe (internet, then API). Concurrent calls share one run. */
export function checkConnection(): Promise<NetStatus> {
  if (inflight) return inflight;
  if (state.status !== 'online') set('checking', 'internet');
  inflight = (async () => {
    const net = await hasInternet();
    if (!net) return 'offline' as const;
    if (state.status === 'checking') set('checking', 'server');
    return (await apiReachable()) ? ('online' as const) : ('server' as const);
  })()
    .then((s) => {
      set(s);
      return s;
    })
    .finally(() => {
      inflight = null;
    });
  return inflight;
}

let lastReport = 0;

/**
 * Called by the API client when a request fails in a way that suggests the connection dropped. The
 * probe decides whether we are really offline, so one failing host cannot flip the state by itself.
 */
export function reportFailure() {
  const now = Date.now();
  if (!shouldProbe(state.status, now, lastReport)) return;
  lastReport = now;
  void checkConnection();
}

let monitoring = false;
/** Re-checks on network events, when the app returns to the foreground, and while not online. */
export function startMonitor() {
  if (monitoring) return;
  monitoring = true;
  setNetworkFailureHandler(reportFailure);
  if (Platform.OS === 'web' && typeof window !== 'undefined') {
    window.addEventListener('online', () => void checkConnection());
    window.addEventListener('offline', () => set('offline'));
  }
  AppState.addEventListener('change', (s) => {
    if (s === 'active') void checkConnection();
  });
  setInterval(() => {
    if (state.status === 'offline' || state.status === 'server') void checkConnection();
  }, 8000);
}

export const getNet = () => state;
export const subscribeNet = (l: () => void) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
export const usePhase = (): NetPhase => useSyncExternalStore(subscribeNet, () => state.phase, () => state.phase);
export const useNetStatus = (): NetStatus =>
  useSyncExternalStore(subscribeNet, () => state.status, () => state.status);
