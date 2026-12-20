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

const OWN = 'own.test';
const PUBLIC = 'public.test';

describe('connection check', () => {
  const PROBES: Answer[] = [204, 'refuse', 'hang'];
  const SERVERS: Answer[] = [200, 404, 503, 'refuse', 'hang'];
  for (const google of PROBES)
    for (const cloudflare of PROBES)
      for (const own of SERVERS)
        for (const pub of SERVERS)
          it(`probes ${google}/${cloudflare}, servers ${own}/${pub}`, async () => {
            hosts = { [GOOGLE]: google, [CLOUDFLARE]: cloudflare, [OWN]: own, [PUBLIC]: pub };
            const net = await load();
            const { value, ms } = await timed(net.checkConnection());
            const up = [own, pub].some((a) => a === 200 || a === 404);
            const internet = google === 204 || cloudflare === 204 || own === 503 || pub === 503;
            expect(value).toBe(up ? 'online' : internet ? 'server' : 'offline');
            expect(net.getNet()).toMatchObject({ status: value, phase: 'done' });
            // A server that answers opens the app at once, and nothing keeps the splash up for ever.
            if (up) expect(ms).toBe(0);
            expect(ms).toBeLessThanOrEqual(15_000);
            // Whatever is still out must not change the result afterwards.
            await vi.advanceTimersByTimeAsync(30_000);
            expect(net.getNet().status).toBe(value);
          });

  /** Every status and step the splash is told about, without repeats. */
  async function watched(run: (net: Awaited<ReturnType<typeof load>>) => Promise<unknown>) {
    const net = await load();
    const seen: string[] = [];
    net.subscribeNet(() => {
      const now = `${net.getNet().status}/${net.getNet().phase}`;
      if (seen[seen.length - 1] !== now) seen.push(now);
    });
    await run(net);
    return { net, seen };
  }

  it('ticks the internet step before the server step', async () => {
    hosts = { [GOOGLE]: 204, [PUBLIC]: { after: 2000, status: 200 } };
    const { seen } = await watched((net) => timed(net.checkConnection()));
    expect(seen).toEqual(['checking/internet', 'checking/server', 'online/done']);
  });

  it('does not tick the internet step when the probes are blocked, and still lets a slow server in', async () => {
    hosts = { [PUBLIC]: { after: 3000, status: 200 } };
    const { seen } = await watched((net) => timed(net.checkConnection()));
    expect(seen).toEqual(['checking/internet', 'online/done']);
  });

  it('offers the offline page while a silent server is still being asked, and opens when it answers', async () => {
    hosts = { [PUBLIC]: { after: 12_000, status: 200 } };
    const { seen } = await watched(async (net) => {
      void net.checkConnection();
      await vi.advanceTimersByTimeAsync(5000);
      expect(net.getNet().status).toBe('offline');
      await vi.advanceTimersByTimeAsync(8000);
    });
    expect(seen).toEqual(['checking/internet', 'offline/done', 'online/done']);
  });

  it('a retry during that time shows progress again', async () => {
    hosts = { [PUBLIC]: 'hang' };
    const { seen } = await watched(async (net) => {
      void net.checkConnection();
      await vi.advanceTimersByTimeAsync(5000);
      void net.checkConnection();
      await vi.advanceTimersByTimeAsync(20_000);
    });
    expect(seen).toEqual(['checking/internet', 'offline/done', 'checking/internet', 'offline/done']);
  });

  it('keeps the page that says what is wrong while it tries again by itself', async () => {
    hosts = { [GOOGLE]: 204, [OWN]: 'hang', [PUBLIC]: 'hang' };
    const { seen } = await watched(async (net) => {
      net.startMonitor();
      void net.checkConnection();
      await vi.advanceTimersByTimeAsync(60_000);
      hosts[PUBLIC] = 200;
      await vi.advanceTimersByTimeAsync(30_000);
    });
    expect(seen).toEqual(['checking/internet', 'checking/server', 'server/done', 'online/done']);
  });

  it('probes left over from a finished check do not speak for the next one', async () => {
    hosts = { [GOOGLE]: { after: 2000, status: 204 }, [PUBLIC]: 200 };
    const { seen } = await watched(async (net) => {
      await timed(net.checkConnection());
      hosts = {};
      await timed(net.checkConnection());
      hosts = { [GOOGLE]: 'hang', [CLOUDFLARE]: 'hang', [PUBLIC]: 'hang' };
      void net.checkConnection();
      await vi.advanceTimersByTimeAsync(4000);
    });
    expect(seen).toEqual(['checking/internet', 'online/done', 'offline/done', 'checking/internet']);
  });

  it('runs one check at a time', async () => {
    hosts = { [PUBLIC]: 'hang' };
    const net = await load();
    void net.checkConnection();
    void net.checkConnection({ quiet: true });
    void net.checkConnection();
    expect(fetchMock).toHaveBeenCalledTimes(4);
  });
});
