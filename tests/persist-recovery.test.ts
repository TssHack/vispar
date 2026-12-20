import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/** What is on the disk, and how the next reads behave. */
const disk = new Map<string, string>();
let failReads = 0;
let failWrites = false;
let readDelay = 0;
vi.mock('@react-native-async-storage/async-storage', () => ({
  default: {
    getItem: async (k: string) => {
      if (readDelay) await new Promise((r) => setTimeout(r, readDelay));
      if (failReads > 0) {
        failReads--;
        throw new Error('database is locked');
      }
      return disk.get(k) ?? null;
    },
    setItem: async (k: string, v: string) => {
      if (failWrites) throw new Error('disk is full');
      disk.set(k, v);
    },
  },
}));

import { createPersistedStore } from '@/lib/persist';

type List = { items: string[] };
const make = () => createPersistedStore<List>('t.list', { items: [] });
const add = (item: string) => (l: List) => ({ items: [...l.items, item] });
const saved = () => JSON.parse(disk.get('t.list')!) as List;
const SAVED = JSON.stringify({ items: ['old'] });

describe('a persisted store that cannot read what was saved', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    disk.clear();
    disk.set('t.list', SAVED);
    failReads = 0;
    failWrites = false;
    readDelay = 0;
  });
  afterEach(() => vi.useRealTimers());
  const later = () => vi.advanceTimersByTimeAsync(5000);

  it('keeps a damaged value under its own key before saving over it', async () => {
    disk.set('t.list', '{"items":["old"');
    const s = make();
    await s.ready;
    expect(s.get()).toEqual({ items: [] });
    expect(disk.get('t.list.damaged')).toBe('{"items":["old"');
    s.set(add('new'));
    await later();
    expect(saved()).toEqual({ items: ['new'] });
    expect(disk.get('t.list.damaged')).toBe('{"items":["old"');
  });

  it('does the same when an old value cannot be converted', async () => {
    const s = createPersistedStore<List>('t.list', { items: [] }, () => {
      throw new Error('unexpected shape');
    });
    await s.ready;
    expect(disk.get('t.list.damaged')).toBe(SAVED);
  });

  it('leaves a damaged value in place when no copy of it can be made', async () => {
    disk.set('t.list', '{"items":');
    failWrites = true;
    const s = make();
    await s.ready;
    failWrites = false;
    disk.delete('t.list.damaged');
    s.set(add('new'));
    await later();
    // The write tried again, and this time the copy came first.
    expect(disk.get('t.list.damaged')).toBe('{"items":');
    expect(saved()).toEqual({ items: ['new'] });
  });

  it('applies a change made before the read has finished on top of what was saved', async () => {
    readDelay = 1000;
    const s = make();
    s.set(add('new'));
    expect(s.get()).toEqual({ items: ['new'] });
    await vi.advanceTimersByTimeAsync(500);
    expect(disk.get('t.list')).toBe(SAVED); // the debounce has passed, the read has not
    await later();
    expect(s.get()).toEqual({ items: ['old', 'new'] });
    expect(saved()).toEqual({ items: ['old', 'new'] });
  });

  it('flush waits for the read as well', async () => {
    readDelay = 1000;
    const s = make();
    s.set(add('new'));
    const flushed = s.flush();
    await later();
    await flushed;
    expect(saved()).toEqual({ items: ['old', 'new'] });
  });

  it('reads again before saving after a failed read, and recovers what was saved', async () => {
    failReads = 1;
    const s = make();
    await s.ready;
    expect(s.get()).toEqual({ items: [] });
    s.set(add('a'));
    s.set(add('b'));
    await later();
    expect(s.get()).toEqual({ items: ['old', 'a', 'b'] });
    expect(saved()).toEqual({ items: ['old', 'a', 'b'] });
  });

  it('never saves over a value it still cannot read, but keeps the change for this run', async () => {
    failReads = Infinity;
    const s = make();
    await s.ready;
    s.set(add('a'));
    await later();
    s.set(add('b'));
    await later();
    await s.flush();
    expect(s.get()).toEqual({ items: ['a', 'b'] });
    expect(disk.get('t.list')).toBe(SAVED);
    failReads = 0;
    s.set(add('c'));
    await later();
    expect(saved()).toEqual({ items: ['old', 'a', 'b', 'c'] });
  });

  it('a title added before the library was read is not listed twice', async () => {
    const poster = { id: 7, type: 'movie' as const, title: 'A', image: '', cover: '', year: 2026, imdb: 0, genres: [] };
    disk.set('vispar.library', JSON.stringify({ favorites: [{ poster, addedAt: 1 }], progress: {} }));
    readDelay = 1000;
    const library = await import('@/library/store');
    library.toggleFavorite(poster);
    await later();
    expect(library.libraryStore.get().favorites.map((f) => f.poster.id)).toEqual([7]);
  });
});
