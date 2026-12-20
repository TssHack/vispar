import { useSyncExternalStore } from 'react';
import { AppState, Platform } from 'react-native';

import { setNetworkFailureHandler } from '@/api/client';
import { config } from '@/config';

import { shouldProbe, statusFor, type NetPhase, type NetStatus, type ServerAnswer } from './connectivity-rules';
export type { NetPhase, NetStatus } from './connectivity-rules';

type State = { status: NetStatus; checkedAt: number; phase: NetPhase };

let state: State = { status: 'checking', checkedAt: 0, phase: 'internet' };
const listeners = new Set<() => void>();
const set = (status: NetStatus, phase: NetPhase = 'done') => {
  state = { status, checkedAt: Date.now(), phase };
  listeners.forEach((l) => l());
};

/** Small, CORS-free endpoints that answer with an empty body. Any one answering means we are online. */
const INTERNET_PROBES = ['https://www.gstatic.com/generate_204', 'https://cp.cloudflare.com/generate_204'];

/** What `accept` makes of the answer to `url`, or `none` without one within `ms`. Always settles, even if the request never does. */
async function ask<T>(url: string, init: RequestInit, ms: number, accept: (res: Response) => T, none: T): Promise<T> {
  const ctrl = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const late = new Promise<T>((resolve) => {
    timer = setTimeout(() => {
      resolve(none);
      ctrl.abort();
    }, ms);
  });
  try {
    return await Promise.race([fetch(url, { ...init, cache: 'no-store', signal: ctrl.signal }).then(accept), late]);
  } catch {
    return none;
  } finally {
    clearTimeout(timer);
  }
}

/** The best result, with `order` listing them best first. Does not wait for the rest once it has the very best. */
const bestOf = <T extends string | boolean>(checks: Promise<T>[], order: readonly [T, ...T[]]): Promise<T> =>
  new Promise((resolve) => {
    const results: T[] = [];
    const all = checks.map(async (check) => {
      const result: T = await check;
      results.push(result);
      if (result === order[0]) resolve(result);
    });
    void Promise.all(all).then(() => resolve(order.find((o) => results.includes(o)) ?? order[order.length - 1]!));
  });

export async function hasInternet(ms = 4500): Promise<boolean> {
  if (Platform.OS === 'web' && typeof navigator !== 'undefined' && navigator.onLine === false) return false;
  return bestOf(
    INTERNET_PROBES.map((u) => ask(u, { method: 'GET', mode: 'no-cors' }, ms, () => true, false)),
    [true, false],
  );
}

/**
 * Is the content server answering? Asks its tiny `/health` endpoint instead of downloading a
 * catalog page: any HTTP answer below 500 proves the server is up (a proxy without `/health`
 * simply says 404), so a slow link or a big upstream response cannot make the splash fail.
 */
const askServer = (base: string): Promise<ServerAnswer> =>
  ask<ServerAnswer>(`${base}/health`, { headers: { Accept: 'application/json' } }, 15_000, (res) => (res.status < 500 ? 'up' : 'down'), 'silent');

/** 'up' as soon as any of the catalogue servers answers. */
const askServers = (): Promise<ServerAnswer> => bestOf(config.endpoints.map(({ base }) => askServer(base)), ['up', 'down', 'silent']);

/**
 * How long a slow server may still answer after the probes found nothing, before the splash says
 * "offline" and offers its buttons. The question stays open behind that page.
 */
const OFFLINE_AFTER_MS = 4500;

let inflight: Promise<NetStatus> | null = null;

/** The running check, with what its probes found (null while they are out). */
let run: { internet: boolean | null } = { internet: null };
let giveUp: ReturnType<typeof setTimeout> | undefined;

/** Shows how far the running check has come, when its progress is on screen. */
function showProgress() {
  clearTimeout(giveUp);
  if (state.status !== 'checking') return;
  set('checking', run.internet ? 'server' : 'internet');
  if (run.internet === false) {
    giveUp = setTimeout(() => {
      if (state.status === 'checking') set('offline');
    }, OFFLINE_AFTER_MS);
  }
}

/**
 * Asks the internet probes and the catalogue servers at the same time. Concurrent calls share one run.
 * A `quiet` check leaves the last result on screen until it has a new one, so the page that says what is
 * wrong does not come and go while the app keeps trying.
 */
export function checkConnection({ quiet = false }: { quiet?: boolean } = {}): Promise<NetStatus> {
  if (!inflight) run = { internet: null };
  if (!quiet && state.status !== 'online') {
    state = { ...state, status: 'checking' };
    showProgress();
  }
  if (inflight) return inflight;
  const mine = run;
  const probes = hasInternet().then((found) => {
    mine.internet = found;
    // A server can settle the check before the probes are back; they say nothing about a later check.
    if (run === mine && inflight) showProgress();
    return found;
  });
  inflight = (async () => {
    const server = await askServers();
    return statusFor(server === 'up' || (await probes), server);
  })()
    .then((s) => {
      set(s);
      return s;
    })
    .finally(() => {
      clearTimeout(giveUp);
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
    window.addEventListener('online', () => void checkConnection({ quiet: true }));
    window.addEventListener('offline', () => set('offline'));
  }
  AppState.addEventListener('change', (s) => {
    if (s === 'active') void checkConnection({ quiet: true });
  });
  setInterval(() => {
    if (state.status === 'offline' || state.status === 'server') void checkConnection({ quiet: true });
  }, 8000);
}

export const getNet = () => state;
export const subscribeNet = (l: () => void) => {
  listeners.add(l);
  return () => listeners.delete(l);
};
export const usePhase = (): NetPhase => useSyncExternalStore(subscribeNet, () => state.phase, () => state.phase);
/** When the last check ended or moved on, for work to repeat while the status stays the same. */
export const useCheckedAt = (): number => useSyncExternalStore(subscribeNet, () => state.checkedAt, () => state.checkedAt);
export const useNetStatus = (): NetStatus =>
  useSyncExternalStore(subscribeNet, () => state.status, () => state.status);
