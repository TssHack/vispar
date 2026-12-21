import { beforeEach, describe, expect, it, vi } from 'vitest';

import { pickSeries } from '@/notifications/episodes';

const app = vi.hoisted(() => ({ seasons: vi.fn(), notify: vi.fn(), permission: { value: 'granted' } }));
vi.mock('react-native', () => ({ AppState: {}, Platform: {} }));
vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));
vi.mock('@/api/client', () => ({ api: { seasons: app.seasons } }));
vi.mock('@/settings/store', () => ({ settingsStore: { ready: Promise.resolve(), get: () => ({ notifyEpisodes: true }) } }));
vi.mock('@/notifications/index', () => ({ notifyLocal: app.notify, getPermission: async () => app.permission.value }));

describe('pickSeries', () => {
  const activity = new Map(Array.from({ length: 12 }, (_, i) => [i + 1, i + 1]));

  it('always has the latest ones, then those that waited longest', () => {
    const picked = pickSeries(activity, { 1: 50, 2: 40, 3: 30, 4: 20, 5: 10, 6: 60, 7: 70 });
    expect(picked).toEqual([12, 11, 10, 9, 8, 5, 4, 3]);
  });

  it('reaches every series after a few checks', () => {
    const many = new Map(Array.from({ length: 30 }, (_, i) => [i + 1, i + 1]));
    const checked: Record<string, number> = {};
    for (let turn = 1; turn <= 7; turn++) for (const id of pickSeries(many, checked)) checked[id] = turn;
    expect(Object.keys(checked)).toHaveLength(30);
  });

  it('never takes more than eight, nor one twice', () => {
    expect(new Set(pickSeries(activity, {})).size).toBe(8);
    expect(pickSeries(new Map([[7, 1]]), {})).toEqual([7]);
  });
});

describe('checkNewEpisodes', () => {
  const poster = (id: number) => ({ id, type: 'serie' as const, title: `s${id}`, image: '', cover: '', year: 2026, imdb: 0, genres: [] });
  const seasons = (n: number) => [{ episodes: Array(n).fill({}) }];
  beforeEach(() => vi.clearAllMocks());

  it('announces an episode of the series being watched beside ten favourites, and survives a failing one', async () => {
    const { libraryStore } = await import('@/library/store');
    const { checkNewEpisodes } = await import('@/notifications/watcher');
    libraryStore.set({
      favorites: Array.from({ length: 10 }, (_, i) => ({ poster: poster(i + 1), addedAt: 100 - i })),
      progress: { 'serie:99:1': { key: 'serie:99:1', poster: poster(99), position: 60, duration: 100, updatedAt: 500 } },
    });
    app.seasons.mockImplementation(async (id: number) => (id === 10 ? Promise.reject(new Error('gone')) : seasons(3)));
    const asked = () => new Set(app.seasons.mock.calls.map(([id]) => id));
    await checkNewEpisodes(true);
    expect(asked().has(99)).toBe(true);
    await checkNewEpisodes(true);
    await checkNewEpisodes(true);
    expect(asked().size).toBe(11);
    expect(app.notify).not.toHaveBeenCalled();
    app.seasons.mockImplementation(async (id: number) => seasons(id === 99 ? 4 : 3));
    expect(await checkNewEpisodes(true)).toBe(1);
    expect(app.notify).toHaveBeenCalledWith(expect.objectContaining({ url: '/series/99' }));
  });

  it('records nothing while the app may not notify, then announces what arrived meanwhile', async () => {
    const { libraryStore } = await import('@/library/store');
    const { checkNewEpisodes } = await import('@/notifications/watcher');
    libraryStore.set({ favorites: [{ poster: poster(500), addedAt: 1000 }], progress: {} });
    app.notify.mockClear();
    app.seasons.mockReset();
    app.seasons.mockImplementation(async () => seasons(2));
    await checkNewEpisodes(true);
    app.permission.value = 'default';
    app.seasons.mockImplementation(async () => seasons(5));
    app.seasons.mockClear();
    expect(await checkNewEpisodes(true)).toBe(0);
    expect(app.seasons).not.toHaveBeenCalled();
    app.permission.value = 'granted';
    expect(await checkNewEpisodes(true)).toBe(1);
    expect(app.notify).toHaveBeenCalledWith(expect.objectContaining({ url: '/series/500', body: expect.stringContaining('۳') }));
  });

  it('announces a new episode once when two checks overlap, and still runs a forced one', async () => {
    const { libraryStore } = await import('@/library/store');
    const { checkNewEpisodes } = await import('@/notifications/watcher');
    libraryStore.set({ favorites: [{ poster: poster(700), addedAt: 2000 }], progress: {} });
    app.seasons.mockReset();
    app.seasons.mockImplementation(async () => seasons(1));
    await checkNewEpisodes(true);
    app.notify.mockClear();
    let total = 2;
    const waiting: (() => void)[] = [];
    app.seasons.mockImplementation(() => new Promise((done) => waiting.push(() => done(seasons(total)))));
    const tick = () => new Promise((r) => setTimeout(r, 0));
    const answer = async () => {
      await tick();
      waiting.shift()?.();
    };

    // Two forced checks at once: the second waits, then finds nothing newer.
    const both = Promise.all([checkNewEpisodes(true), checkNewEpisodes(true)]);
    await answer();
    await answer();
    expect(await both).toEqual([1, 0]);
    expect(app.notify).toHaveBeenCalledTimes(1);

    // A timer check that stops early does not swallow the forced one behind it.
    total = 3;
    const pair = Promise.all([checkNewEpisodes(), checkNewEpisodes(true)]);
    await answer();
    expect(await pair).toEqual([0, 1]);
    expect(app.notify).toHaveBeenCalledTimes(2);
  });
});
