import { beforeEach, describe, expect, it, vi } from 'vitest';

const OWN = { base: 'https://own.test/api', key: 'k/1' };
const PUBLIC = { base: 'https://public.test/api', key: '' };
vi.mock('@/config', () => ({ config: { endpoints: [{ base: 'https://own.test/api', key: 'k/1' }, { base: 'https://public.test/api', key: '' }], timeoutMs: 1000, githubRepo: 'a/b' } }));

import { createRotation, endpointsFor } from '@/api/endpoints';
import { playablePosters, playableSeasons } from '@/api/playable';
import type { Poster, Season } from '@/api/types';

describe('which catalogue servers a build uses', () => {
  it('puts its own server first and keeps the public one in reserve', () => {
    expect(endpointsFor({ base: 'https://own.test/api/', key: 'k/1' }, 'https://public.test/api', false)).toEqual([OWN, PUBLIC]);
  });
  it('uses the public one in a browser, and without a complete setup', () => {
    expect(endpointsFor({ base: OWN.base, key: OWN.key }, PUBLIC.base, true)).toEqual([PUBLIC]);
    expect(endpointsFor({}, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ base: '', key: '' }, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ key: 'k' }, PUBLIC.base, false)).toEqual([PUBLIC]);
    expect(endpointsFor({ base: PUBLIC.base, key: 'k' }, PUBLIC.base, false)).toEqual([PUBLIC]);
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

  it('reports a lost connection only when nobody answers', async () => {
    const failure = vi.fn();
    client.setNetworkFailureHandler(failure);
    await expect(api.search('abc', { fetchImpl: serve(refuse, refuse) })).rejects.toMatchObject({ name: 'ApiError' });
    expect(failure).toHaveBeenCalledOnce();
  });

  it('leaves out notices only from its own server, where nobody else did', async () => {
    const list = () => Response.json([film(1), { ...film(2), sources: [] }, { ...film(3), title: 'نسخه جدید' }]);
    expect((await api.movies(0, { fetchImpl: serve(list, refuse) })).map((p) => p.id)).toEqual([1]);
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
