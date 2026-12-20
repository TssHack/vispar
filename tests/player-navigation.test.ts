import { beforeEach, describe, expect, it, vi } from 'vitest';
import { play, playInternal } from '../src/external/actions';

const mock = vi.hoisted(() => ({ mode: 'internal', push: vi.fn(), replace: vi.fn(), sheet: vi.fn() }));
vi.mock('expo-router', () => ({ router: { push: mock.push, replace: mock.replace } }));
vi.mock('react-native', () => ({ Platform: { OS: 'web' } }));
vi.mock('@/lib/platform', () => ({ appPlatform: () => 'web' }));
vi.mock('@/settings/store', () => ({ getSettings: () => ({ playerMode: mock.mode }) }));
vi.mock('../src/external/apps', () => ({ findApp: () => null }));
vi.mock('../src/external/launch', () => ({}));
vi.mock('../src/external/sheet', () => ({ openExternalSheet: mock.sheet }));

const source = { id: 1, url: 'https://example.org/movie.mp4', quality: '720p', type: 'mp4' };
const movie = { type: 'movie' as const, id: 99, title: 'Movie' };

describe('web catalogue playback', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mock.mode = 'internal';
  });

  it('opens the actual player from the movie screen', () => {
    play(source, movie);
    expect(mock.sheet).not.toHaveBeenCalled();
    expect(mock.push).toHaveBeenCalledWith({
      pathname: '/player', params: { url: source.url, q: '720p', title: 'Movie', type: 'movie', id: '99' },
    });
  });

  it.each(['ask', 'vlc'])('offers internal playback through the chooser for %s', mode => {
    mock.mode = mode;
    play(source, movie);
    expect(mock.push).not.toHaveBeenCalled();
    mock.sheet.mock.calls[0][0].playInternal();
    expect(mock.push).toHaveBeenCalledOnce();
  });

  it('respects explicit choices and replaces the route for the next episode', () => {
    play(source, movie, { forceChooser: true });
    expect(mock.sheet).toHaveBeenCalledOnce();
    playInternal(source, { ...movie, type: 'serie', seasonIndex: 0, episodeIndex: 1 }, true);
    expect(mock.replace).toHaveBeenCalledWith(expect.objectContaining({
      params: expect.objectContaining({ s: '0', e: '1' }),
    }));
  });
});
