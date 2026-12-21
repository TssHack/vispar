import { beforeEach, describe, expect, it, vi } from 'vitest';

const OWN = { base: 'https://own.test/api', key: 'k/1' };
const PUBLIC = { base: 'https://public.test/api', key: '' };
vi.mock('@/config', () => ({ config: { endpoints: [{ base: 'https://own.test/api', key: 'k/1' }, { base: 'https://public.test/api', key: '' }], timeoutMs: 1000, githubRepo: 'a/b' } }));

import { createRotation, endpointsFor } from '@/api/endpoints';
import { playablePosters, playableSeasons } from '@/api/playable';
import type { Poster, Season } from '@/api/types';
import { FALLBACK_TIMEOUT_MS, searchCatalog } from '@/search/query';

describe('which catalogue servers a build uses', () => {
  it('puts its own server first and keeps the public one in reserve', () => {
    expect(endpointsFor({ base: 'https://own.test/api/', key: 'k/1' }, 'https://public.test/api', false)).toEqual([OWN, PUBLIC]);
  });
  it('uses the public one in a browser, and without a complete setup', () => {
    expect(endpointsFor({ base: OWN.base, key: OWN.key }, PUBLIC.base, true)).toEqual([PUBLIC]);
    expect(endpointsFor({}, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ base: '', key: '' }, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ key: 'k' }, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ base: ' ', key: 'k' }, PUBLIC.base, false)).toEqual([PUBLIC]);
  });
  it('never gives the public server a key, however its address is written', () => {
    for (const base of [PUBLIC.base, 'https://public.test', 'http://PUBLIC.test/api/']) expect(endpointsFor({ base, key: 'k' }, PUBLIC.base, false)).toEqual([PUBLIC]);
  });
  it('treats a server without a key as a private proxy, also in a browser', () => {
    for (const browser of [true, false]) expect(endpointsFor({ base: OWN.base, key: '' }, PUBLIC.base, browser)).toEqual([{ base: OWN.base, key: '' }]);
  });
  it('trims what a secret store may add', () => {
    expect(endpointsFor({ base: ' https://own.test/api/\n', key: 'k/1\n' }, PUBLIC.base, false)).toEqual([OWN, PUBLIC]);
  });
  it('rests a server twice as long after each failure in a row', () => {
    let now = 0;
    const r = createRotation([OWN, PUBLIC], () => now);
    const [own] = r.order();
    for (const minutes of [3, 6, 12, 24, 48, 48]) {
      r.failed(own!);
      r.failed(own!); // a request that was under way at the same time
      now += minutes * 60_000 - 1;
      expect(r.order()[0]).not.toBe(own);
      now += 1;
      expect(r.order()[0]).toBe(own);
    }
  });
  it('starts with the one that worked last when all of them failed', () => {
    let now = 1;
    const r = createRotation([OWN, PUBLIC], () => now);
    const [own, shared] = r.order();
    r.worked(shared!);
    r.failed(own!);
    now = 2;
    r.failed(shared!);
    expect(r.order()).toEqual([shared, own]);
  });
  it('asks a server that failed last, for three minutes', () => {
    let now = 0;
    const r = createRotation([OWN, PUBLIC], () => now);
    const [own, shared] = r.order();
    r.failed(own!);
    expect(r.order()).toEqual([shared, own]);
    now = 180_000;
    expect(r.order()).toEqual([own, shared]);
    r.failed(own!);
    r.worked(own!);
    expect(r.order()).toEqual([own, shared]);
  });
});

describe('reading the catalogue', () => {
  const film = (id: number) => ({ id, type: 'movie', title: `Film ${id}`, sources: [{ url: `https://a.test/${id}.mp4`, quality: '720p' }] });
  let api: (typeof import('@/api/client'))['api'];
  let client: typeof import('@/api/client');
  beforeEach(async () => {
    vi.resetModules();
    client = await import('@/api/client');
    api = client.api;
  });
  const serve = (own: () => Response | Promise<Response>, shared: () => Response | Promise<Response>) =>
    vi.fn(async (url: string) => (url.startsWith(OWN.base) ? own() : shared())) as unknown as typeof fetch & { mock: { calls: [string][] } };
  const refuse = () => {
    throw new TypeError('Network request failed');
  };

  it('puts the key only in the path of its own server', async () => {
    const f = serve(() => Response.json([film(1)]), refuse);
    expect((await api.movies(0, { fetchImpl: f })).map((p) => p.id)).toEqual([1]);
    expect(f.mock.calls.map(([u]) => u)).toEqual(['https://own.test/api/movie/by/filtres/0/created/0/k%2F1']);
  });

  it.each([
    ['no answer', refuse],
    ['an error status', () => new Response('no', { status: 403 })],
    ['a page that is not JSON', () => new Response('<html>')],
    ['an error told with status 200', () => Response.json({ error: 'expired' })],
    ['null', () => Response.json(null)],
    ['an empty first page', () => Response.json([])],
  ])('turns to the next server after %s, and stays there for a while', async (_, own) => {
    const failure = vi.fn();
    client.setNetworkFailureHandler(failure);
    const f = serve(own, () => Response.json([film(2)]));
    expect((await api.movies(0, { fetchImpl: f })).map((p) => p.id)).toEqual([2]);
    expect((await api.movies(1, { fetchImpl: f })).map((p) => p.id)).toEqual([2]);
    expect(f.mock.calls.map(([u]) => new URL(u).host)).toEqual(['own.test', 'public.test', 'public.test']);
    expect(f.mock.calls.slice(1).every(([u]) => !u.includes('k%2F1'))).toBe(true);
    expect(failure).not.toHaveBeenCalled();
  });

  it('ends a list at an empty later page, and accepts a search without results', async () => {
    const f = serve(() => Response.json([]), refuse);
    expect(await api.series(7, { fetchImpl: f })).toEqual([]);
    expect(await api.search('abc', { fetchImpl: serve(() => Response.json({ posters: [] }), refuse) })).toEqual([]);
  });

  it('asks the reserve about one unknown series without leaving the server', async () => {
    const f = serve(() => new Response('no', { status: 404 }), () => Response.json([]));
    await api.seasons(5, { fetchImpl: f });
    await api.seasons(6, { fetchImpl: f });
    expect(f.mock.calls.map(([u]) => new URL(u).host)).toEqual(['own.test', 'public.test', 'own.test', 'public.test']);
  });

  it('gives up on a silent server of its own after six seconds, and lets a slow public one finish', async () => {
    vi.useFakeTimers();
    try {
      const started = Date.now();
      const hang = (init?: RequestInit) => new Promise<Response>((_, reject) => init?.signal?.addEventListener('abort', () => reject(Object.assign(new Error('aborted'), { name: 'AbortError' }))));
      const f = vi.fn((url: string, init?: RequestInit) => (url.startsWith(OWN.base) ? hang(init) : new Promise<Response>((done) => setTimeout(() => done(Response.json([film(2)])), 800)))) as unknown as typeof fetch;
      const times: number[] = [];
      for (let i = 0; i < 4; i++) {
        const at = Date.now();
        const wait = api.movies(i, { fetchImpl: f });
        await vi.advanceTimersByTimeAsync(7_000);
        expect((await wait).length).toBe(1);
        times.push(at - started);
      }
      expect((f as unknown as { mock: { calls: [string][] } }).mock.calls.filter(([u]) => u.startsWith(OWN.base))).toHaveLength(1);
    } finally {
      vi.useRealTimers();
    }
  });

  it('reports a lost connection only when nobody answers', async () => {
    const failure = vi.fn();
    client.setNetworkFailureHandler(failure);
    await expect(api.search('abc', { fetchImpl: serve(refuse, refuse) })).rejects.toMatchObject({ name: 'ApiError' });
    expect(failure).toHaveBeenCalledOnce();
  });

  it('leaves out notices only from its own server, where nobody else did', async () => {
    const list = () => Response.json([film(1), { ...film(2), sources: [] }, { ...film(3), title: 'نسخه جدید' }]);
    expect((await api.movies(0, { fetchImpl: serve(list, refuse) })).map((p) => p.id)).toEqual([1]);
    expect((await api.movies(1, { fetchImpl: serve(refuse, list) })).map((p) => p.id)).toEqual([1, 2, 3]);
  });

  it('does not rest the main server when an optional fallback search returns 500', async () => {
    const failure = vi.fn();
    client.setNetworkFailureHandler(failure);
    const f = vi.fn(async (url: string) => {
      if (url.startsWith(OWN.base)) {
        if (url.includes('/search/hit%20man/')) return Response.json({ posters: [{ ...film(1), title: 'Hit Man' }] });
        if (url.includes('/search/')) return new Response('boom', { status: 500 });
        return Response.json([film(9)]);
      }
      return Response.json({ posters: [] });
    }) as unknown as typeof fetch & { mock: { calls: [string][] } };

    const found = await searchCatalog('hit man', { fetch: (term, opts) => api.search(term, { ...opts, fetchImpl: f }) });
    expect(found.map((p) => p.title)).toEqual(['Hit Man']);

    const callsBeforeMovies = f.mock.calls.length;
    expect((await api.movies(0, { fetchImpl: f })).map((p) => p.id)).toEqual([9]);
    // The very next ordinary catalogue request still starts on the main server.
    expect(new URL(f.mock.calls[callsBeforeMovies]![0]).host).toBe('own.test');
    expect(failure).not.toHaveBeenCalled();
  });

  it('bounds a hanging fallback search and keeps the main server active for later requests', async () => {
    vi.useFakeTimers();
    try {
      const failure = vi.fn();
      client.setNetworkFailureHandler(failure);
      const hang = (init?: RequestInit) =>
        new Promise<Response>((_, reject) =>
          init?.signal?.addEventListener('abort', () => reject(Object.assign(new Error('aborted'), { name: 'AbortError' }))),
        );
      const f = vi.fn((url: string, init?: RequestInit) => {
        if (url.startsWith(OWN.base)) {
          if (url.includes('/search/hit%20man/')) return Promise.resolve(Response.json({ posters: [{ ...film(1), title: 'Hit Man' }] }));
          if (url.includes('/search/')) return hang(init);
          return Promise.resolve(Response.json([film(7)]));
        }
        return Promise.resolve(Response.json({ posters: [] }));
      }) as unknown as typeof fetch & { mock: { calls: [string][] } };

      const wait = searchCatalog('hit man', { fetch: (term, opts) => api.search(term, { ...opts, fetchImpl: f }) });
      await vi.advanceTimersByTimeAsync(FALLBACK_TIMEOUT_MS);
      expect((await wait).map((p) => p.title)).toEqual(['Hit Man']);

      const callsBeforeMovies = f.mock.calls.length;
      expect((await api.movies(0, { fetchImpl: f })).map((p) => p.id)).toEqual([7]);
      expect(new URL(f.mock.calls[callsBeforeMovies]![0]).host).toBe('own.test');
      expect(failure).not.toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('what can be played', () => {
  const poster = (over: object) => ({ id: 1, type: 'movie', title: 'Film', description: '', sources: [{ id: 1, url: 'https://a.test/a.mkv', quality: '720p', type: 'mkv' }], ...over }) as unknown as Poster;
  it('follows the server rules for films', () => {
    const kept = (over: object) => playablePosters([poster(over)]).length === 1;
    expect(kept({})).toBe(true);
    expect(kept({ title: 'Hexed ( نسخه پرده ای )' })).toBe(true);
    expect(kept({ title: '1917' })).toBe(true);
    expect(kept({ type: 'serie', sources: [] })).toBe(true);
    expect(kept({ sources: [] })).toBe(false);
    expect(kept({ sources: [{ url: 'https://a.test/tizer/a.mp4', quality: '' }] })).toBe(false);
    expect(kept({ title: 'به روزرسانی(نصب کنار نسخه قبلی)' })).toBe(false);
    expect(kept({ title: 'x', description: 'سلام کاربران عزیز' })).toBe(false);
    expect(kept({ description: 'سلام\nنام پارسی: سلام بمبئی' })).toBe(true);
    expect(kept({ sources: [{ url: 'https://a.test/app.apk?x=1', quality: '' }] })).toBe(false);
  });
  it('numbers episodes like the server, so saved progress still fits', () => {
    const ep = (id: number, url?: string) => ({ id, title: `${id}`, sources: url ? [{ id, url, quality: '720p', type: 'mkv' }] : [] });
    const seasons = [{ id: 1, title: 'empty', episodes: [ep(1)] }, { id: 2, title: 'one', episodes: [ep(2), ep(3, 'https://a.test/3.mkv')] }] as unknown as Season[];
    expect(playableSeasons(seasons).map((s) => [s.id, s.episodes.map((e) => e.id)])).toEqual([[2, [3]]]);
  });
});
