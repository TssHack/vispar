import { describe, expect, it, vi } from 'vitest';

vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));

import type { Season } from '@/api/types';
import { clampSeason, nextUp } from '@/lib/seasons';
import { lastEpisodeMark, libraryStore, saveProgress, type SavedPoster } from '@/library/store';

const show = { id: 7, type: 'serie', title: 'x', image: '', cover: '', year: 2026, imdb: 0, genres: [] } as SavedPoster;
const save = (seasonIndex: number, episodeIndex: number, position: number) =>
  saveProgress({ poster: show, episode: { seasonIndex, episodeIndex, episodeId: seasonIndex * 1000 + episodeIndex + 1, title: '' }, position, duration: 3000 });
const mark = () => lastEpisodeMark(libraryStore.get().progress, 7);

describe('the episode a series was left at', () => {
  it('does not change while that episode plays, so the page under the player is left alone', () => {
    expect(mark()).toBe('');
    save(0, 1, 100);
    const first = mark();
    save(0, 1, 105);
    expect(mark()).toBe(first);
    expect(JSON.parse(first)).toEqual([0, 1, false]);
  });

  it('changes when the episode is finished', () => {
    save(0, 1, 2990);
    expect(JSON.parse(mark())).toEqual([0, 1, true]);
  });

  it('belongs to its own series', () => {
    expect(lastEpisodeMark(libraryStore.get().progress, 8)).toBe('');
  });
});

describe('a saved season that the catalogue no longer has', () => {
  const seasons = (...counts: number[]) => counts.map((n, i) => ({ id: i + 1, title: '', episodes: Array.from({ length: n }, (_, e) => ({ id: e + 1 })) })) as Season[];

  it('opens the last season there is', () => {
    expect(clampSeason(5, 3)).toBe(2);
    expect(clampSeason(1, 3)).toBe(1);
    expect(clampSeason(-1, 3)).toBe(0);
    expect(clampSeason(2, 0)).toBe(0); // not loaded yet
  });

  it('does not offer to continue an episode that is not there', () => {
    expect(nextUp(seasons(2, 2), { seasonIndex: 5, episodeIndex: 0, finished: false })).toEqual({ s: 0, e: 0, resume: false });
    expect(nextUp(seasons(2, 2), { seasonIndex: 1, episodeIndex: 9, finished: false })).toEqual({ s: 0, e: 0, resume: false });
  });

  it('continues, moves on after a finished episode, and starts at the beginning', () => {
    const list = seasons(2, 2);
    expect(nextUp(list, { seasonIndex: 0, episodeIndex: 1, finished: false })).toEqual({ s: 0, e: 1, resume: true });
    expect(nextUp(list, { seasonIndex: 0, episodeIndex: 0, finished: true })).toEqual({ s: 0, e: 1, resume: false });
    expect(nextUp(list, { seasonIndex: 0, episodeIndex: 1, finished: true })).toEqual({ s: 1, e: 0, resume: false });
    expect(nextUp(list, null)).toEqual({ s: 0, e: 0, resume: false });
    expect(nextUp([], null)).toBeNull();
  });
});
