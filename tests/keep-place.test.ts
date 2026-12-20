import { describe, expect, it, vi } from 'vitest';

import { fetchNewest, isDue, NEWEST_AFTER_MS } from '@/api/newest';
import type { Poster } from '@/api/types';
import { keepPlace, keepSlide, toSlide } from '@/lib/keepPlace';

const t = (...ids: number[]) => ids.map((id) => ({ type: 'movie', id }) as Poster);
const ids = (list: Poster[]) => list.map((p) => p.id);

describe('a row whose list changes', () => {
  it('shows new titles in front when the viewer is elsewhere', () => {
    expect(ids(keepPlace(t(1, 2, 3), t(9, 1, 2, 3), false))).toEqual([9, 1, 2, 3]);
  });
  it('moves nothing while the viewer is inside it, whatever changed', () => {
    expect(ids(keepPlace(t(1, 2, 3), t(9, 1, 2, 3, 4), true))).toEqual([1, 2, 3, 9, 4]);
    expect(ids(keepPlace(t(1, 2, 3), t(3, 1), true))).toEqual([1, 2, 3]);
  });
  it('fills an empty row at any time', () => {
    expect(ids(keepPlace([], t(1, 2), true))).toEqual([1, 2]);
  });
  it('tells a movie from a series with the same id', () => {
    const serie = { type: 'serie', id: 1 } as Poster;
    expect(keepPlace(t(1), [serie, ...t(1)], true)).toHaveLength(2);
  });
});

describe('the slider when its list changes', () => {
  const at = (items: Poster[], index: number) => ({ items, index, latest: items });
  it('keeps the slide on screen, in its new position', () => {
    expect(keepSlide(at(t(1, 2, 3), 0), t(9, 1, 2))).toMatchObject({ index: 1, items: t(9, 1, 2) });
  });
  it('keeps the old slides while the one on screen is no longer among the new ones', () => {
    const held = keepSlide(at(t(1, 2, 3), 0), t(7, 8, 2));
    expect(held).toMatchObject({ index: 0, items: t(1, 2, 3) });
    // Moving on switches to the new list: to the slide asked for, or the first one.
    expect(toSlide(held, 1)).toMatchObject({ index: 2, items: t(7, 8, 2) });
    expect(toSlide(held, 2)).toMatchObject({ index: 0, items: t(7, 8, 2) });
  });
  it('moves within an unchanged list', () => {
    expect(toSlide(at(t(1, 2, 3), 0), 2)).toMatchObject({ index: 2 });
  });
  it('starts at the first slide of a list that arrives later', () => {
    expect(keepSlide(at([], 0), t(1, 2))).toMatchObject({ index: 0, items: t(1, 2) });
  });
});

describe('looking for newer titles', () => {
  it('is due an hour after the first page, and never before there is one', () => {
    expect(isDue(0, NEWEST_AFTER_MS * 5)).toBe(false);
    expect(isDue(1000, 1000 + NEWEST_AFTER_MS - 1)).toBe(false);
    expect(isDue(1000, 1000 + NEWEST_AFTER_MS)).toBe(true);
  });
  it('reads one page when that reaches what is known', async () => {
    const page = vi.fn(async () => t(5, 4, 3));
    expect(ids(await fetchNewest(t(3, 2, 1), page))).toEqual([5, 4, 3]);
    expect(page).toHaveBeenCalledTimes(1);
  });
  it('reads on after a long absence, but not without end', async () => {
    const pages = [t(9, 8), t(7, 6), t(5, 4), t(3, 2)];
    const page = vi.fn(async (n: number) => pages[n]!);
    expect(ids(await fetchNewest(t(6, 5), page))).toEqual([9, 8, 7, 6]);
    page.mockClear();
    await fetchNewest(t(100), page);
    expect(page).toHaveBeenCalledTimes(3);
  });
});
