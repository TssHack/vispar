import { describe, expect, it, vi } from 'vitest';

vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));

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
