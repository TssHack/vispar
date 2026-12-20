import { describe, expect, it, vi } from 'vitest';

import { detailState, lookUp, searchWaiting } from '@/api/lookup';
import type { Poster } from '@/api/types';

describe('what a title page shows', () => {
  const idle = { data: undefined as unknown, isLoading: false, isError: false, isPaused: false };

  it('shows the title as soon as there is one, even if a later request failed', () => {
    expect(detailState({ ...idle, data: { id: 1 } })).toBe('ready');
    expect(detailState({ ...idle, data: { id: 1 }, isError: true })).toBe('ready');
  });

  it('never calls a title missing because the request failed', () => {
    expect(detailState({ ...idle, isError: true })).toBe('error');
    expect(detailState({ ...idle, isPaused: true })).toBe('error');
  });

  it('shows the spinner while loading and while trying again', () => {
    expect(detailState({ ...idle, isLoading: true })).toBe('loading');
  });

  it('says not found when the catalogue answered without it, or the link has no id', () => {
    expect(detailState({ ...idle, data: null })).toBe('missing');
    expect(detailState(idle)).toBe('missing');
  });
});

describe('finding a title by its id', () => {
  const poster = (type: Poster['type'], id: number) => ({ type, id, title: `${type} ${id}` }) as Poster;
  /** A catalogue whose lists hold two pages of new films; everything else is only found by name. */
  const catalogue = (found: Poster[] = []) => ({
    search: vi.fn(async (_title: string) => found),
    list: vi.fn(async (page: number) => (page < 2 ? [poster('movie', page * 10 + 1), poster('movie', page * 10 + 2)] : [])),
    maxPages: 10,
  });

  it('finds a saved film that is too old for the list pages', async () => {
    const c = catalogue([poster('movie', 900)]);
    expect(await lookUp({ type: 'movie', id: 900, title: 'movie 900', ...c })).toEqual(poster('movie', 900));
    expect(c.search).toHaveBeenCalledWith('movie 900');
    expect(c.list).not.toHaveBeenCalled();
  });

  it('does not take a series for the film with the same id', async () => {
    const c = catalogue([poster('serie', 900), poster('movie', 900)]);
    expect((await lookUp({ type: 'movie', id: 900, title: 'x', ...c }))?.type).toBe('movie');
    expect(await lookUp({ type: 'movie', id: 900, title: 'x', ...catalogue([poster('serie', 900)]) })).toBeNull();
  });

  it('reads the list pages for a bare link, and when the name finds nothing', async () => {
    const bare = catalogue();
    expect((await lookUp({ type: 'movie', id: 12, ...bare }))?.id).toBe(12);
    expect(bare.search).not.toHaveBeenCalled();
    expect((await lookUp({ type: 'movie', id: 12, title: 'renamed', ...catalogue() }))?.id).toBe(12);
  });

  it('stops at the last page', async () => {
    const c = catalogue();
    expect(await lookUp({ type: 'movie', id: 900, ...c })).toBeNull();
    expect(c.list).toHaveBeenCalledTimes(3);
  });

  it('still looks in the lists when the search fails, but then never reports the title as missing', async () => {
    const down = { ...catalogue(), search: vi.fn(async () => Promise.reject(new Error('HTTP 500'))) };
    expect((await lookUp({ type: 'movie', id: 12, title: 'x', ...down }))?.id).toBe(12);
    await expect(lookUp({ type: 'movie', id: 900, title: 'x', ...down })).rejects.toThrow('HTTP 500');
  });
});

describe('waiting for a search', () => {
  it('waits while typing has not settled, instead of reporting no result for a name never searched', () => {
    expect(searchWaiting('matrix', '', true)).toBe(true);
    expect(searchWaiting('matrix', 'matri', false)).toBe(true);
  });

  it('waits for the request, then shows its answer', () => {
    expect(searchWaiting('matrix', 'matrix', true)).toBe(true);
    expect(searchWaiting('matrix', 'matrix', false)).toBe(false);
    expect(searchWaiting(' matrix ', 'matrix', false)).toBe(false);
  });

  it('does not wait when there is too little to search for', () => {
    expect(searchWaiting('m', 'matrix', true)).toBe(false);
    expect(searchWaiting('  ', '', true)).toBe(false);
  });
});
