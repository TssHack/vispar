import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('react-native', () => ({ Platform: { OS: 'android' }, AppState: { addEventListener: () => ({ remove: () => {} }) } }));
vi.mock('@/config', () => ({
  config: { endpoints: [{ base: 'https://own.test/api', key: 'K' }, { base: 'https://public.test/api', key: '' }], timeoutMs: 1000, githubRepo: 'tsshack/vispar' },
}));

/** How a host behaves: answers with a status, refuses at once, or never settles (even when cancelled). */
type Answer = number | 'refuse' | 'hang' | { after: number; status: number };
let hosts: Record<string, Answer> = {};

const fetchMock = vi.fn((url: string) => {
  const answer = hosts[new URL(url).host] ?? 'refuse';
  if (answer === 'refuse') return Promise.reject(new TypeError('Network request failed'));
  if (answer === 'hang') return new Promise<Response>(() => {});
  if (typeof answer === 'number') return Promise.resolve({ status: answer } as Response);
  return new Promise<Response>((resolve) => setTimeout(() => resolve({ status: answer.status } as Response), answer.after));
});

const GOOGLE = 'www.gstatic.com';
const CLOUDFLARE = 'cp.cloudflare.com';

/** A fresh copy of the module: it keeps its state for the lifetime of the app. */
async function load() {
  vi.resetModules();
  return import('@/net/connectivity');
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('fetch', fetchMock);
  fetchMock.mockClear();
  hosts = {};
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

/** Runs `promise` on the fake clock; returns its value and how long it took. */
async function timed<T>(promise: Promise<T>): Promise<{ value: T; ms: number }> {
  const from = Date.now();
  let done: { value: T; ms: number } | null = null;
  void promise.then((value) => (done = { value, ms: Date.now() - from }));
  for (let i = 0; i < 400 && !done; i++) await vi.advanceTimersByTimeAsync(i ? 100 : 0);
  if (!done) throw new Error('never settled');
  return done;
}

describe('internet probes', () => {
  const PROBES: Answer[] = [204, 'refuse', 'hang'];
  for (const a of PROBES)
    for (const b of PROBES)
      it(`google ${a}, cloudflare ${b}`, async () => {
        hosts = { [GOOGLE]: a, [CLOUDFLARE]: b };
        const { hasInternet } = await load();
        const { value, ms } = await timed(hasInternet());
        expect(value).toBe(a === 204 || b === 204);
        // One that answers is enough: the silent one must not hold the launch up.
        expect(ms).toBe(value || (a === 'refuse' && b === 'refuse') ? 0 : 4500);
      });
});
