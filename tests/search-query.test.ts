import { describe, expect, it, vi } from 'vitest';

import type { Poster } from '@/api/types';
import {
  cleanQuery,
  compactText,
  FALLBACK_TIMEOUT_MS,
  fallbackPlans,
  matchCached,
  rankResults,
  searchCatalog,
  startsAtWordBoundary,
  titleMatches,
} from '@/search/query';
import { splitCompound } from '@/search/split';

const poster = (id: number, title: string, extra: Partial<Poster> = {}): Poster => ({
  id,
  type: 'movie',
  title,
  description: '',
  year: 2020,
  imdb: 7,
  rating: 0,
  duration: null,
  image: '',
  cover: '',
  genres: [],
  country: [],
  sources: [],
  ...extra,
});

describe('cleanQuery', () => {
  it('unifies Arabic letters, collapses spaces, strips apostrophes/slashes/trailing ?', () => {
    expect(cleanQuery('  شواليه   تاريكي  ')).toBe('شوالیه تاریکی');
    expect(cleanQuery("don't look up")).toBe('dont look up');
    expect(cleanQuery('Schindler’s List')).toBe('Schindlers List');
    expect(cleanQuery('24/7')).toBe('24 7');
    expect(cleanQuery('what if?')).toBe('what if');
    expect(cleanQuery('breaking  bad')).toBe('breaking bad');
  });

  it('keeps Persian half-space (ZWNJ) for the primary query', () => {
    expect(cleanQuery('می‌خواهم')).toBe('می‌خواهم');
    expect(cleanQuery('خانه‌کاغذی')).toBe('خانه‌کاغذی');
  });
});

describe('compactText and word-boundary matching', () => {
  it('normalizes spacing, punctuation, diacritics, Arabic letters and Persian digits', () => {
    expect(compactText('Hit Man')).toBe('hitman');
    expect(compactText('Hit-Man')).toBe('hitman');
    expect(compactText('Spider-Man: No Way Home')).toBe('spidermannowayhome');
    expect(compactText('Léon')).toBe('leon');
    expect(compactText('فصل ۲')).toBe('فصل2');
    expect(compactText('شواليه تاريكي')).toBe('شوالیهتاریکی');
  });

  it('matches at word boundaries without confusing Elephant Man for Ant-Man', () => {
    expect(startsAtWordBoundary('The Amazing Spider-Man 2', 'spiderman')).toBe(true);
    expect(startsAtWordBoundary('I Play Rocky', 'iplay')).toBe(true);
    expect(startsAtWordBoundary('Accident Man Hitmans Holiday', 'hitman')).toBe(true);
    expect(startsAtWordBoundary('The Elephant Man', 'antman')).toBe(false);
    expect(titleMatches('The Elephant Man', 'ant man')).toBe(false);
    expect(titleMatches('Ant-Man', 'ant man')).toBe(true);
    expect(titleMatches('Hitman', 'hit man')).toBe(true);
  });
});

describe('splitCompound', () => {
  it('splits glued English titles and CamelCase / trailing digits', () => {
    expect(splitCompound('iplay')).toBe('i play');
    expect(splitCompound('iPlay')).toBe('i play');
    expect(splitCompound('spiderman')).toBe('spider man');
    expect(splitCompound('ironman')).toBe('iron man');
    expect(splitCompound('antman')).toBe('ant man');
    expect(splitCompound('xmen')).toBe('x men');
    expect(splitCompound('johnwick')).toBe('john wick');
    expect(splitCompound('prisonbreak')).toBe('prison break');
    expect(splitCompound('squidgame')).toBe('squid game');
    expect(splitCompound('theboys')).toBe('the boys');
    expect(splitCompound('gameofthrones')).toBe('game of thrones');
    expect(splitCompound('allofusaredead')).toBe('all of us are dead');
    expect(splitCompound('mrrobot')).toBe('mr robot');
    expect(splitCompound('brooklyn99')).toBe('brooklyn 99');
    expect(splitCompound('bigHero6')).toBe('big hero 6');
  });

  it('leaves standalone English words, short units and typos untouched', () => {
    expect(splitCompound('inception')).toBeNull();
    expect(splitCompound('interstellar')).toBeNull();
    expect(splitCompound('nightmare')).toBeNull();
    expect(splitCompound('godfather')).toBeNull();
    expect(splitCompound('interstelar')).toBeNull();
    expect(splitCompound('incepton')).toBeNull();
    expect(splitCompound('3d')).toBeNull();
    expect(splitCompound('4k')).toBeNull();
    expect(splitCompound('21st')).toBeNull();
  });
});

describe('fallbackPlans', () => {
  it('stays silent (0 extra requests) when primary results already match well', () => {
    expect(fallbackPlans('inception', [poster(1, 'Inception')])).toEqual([]);
    expect(
      fallbackPlans('iron man', [poster(1, 'Iron Man'), poster(2, 'Iron Man 2'), poster(3, 'Iron Man 3')]),
    ).toEqual([]);
    expect(
      fallbackPlans('شوالیه تاریکی', [poster(1, 'The Dark Knight'), poster(2, 'The Dark Knight Rises')]),
    ).toEqual([]);
    expect(
      fallbackPlans('the boys', [poster(1, 'The Boys'), poster(2, 'The Boys Presents')]),
    ).toEqual([]);
  });

  it('generates at most two targeted fallbacks for each real upstream failure pattern', () => {
    expect(fallbackPlans('hit man', [poster(1, 'Hit Man')]).map((p) => p.query)).toEqual(['hitman', 'hit-man']);
    expect(fallbackPlans('ant man', [poster(1, 'The Elephant Man')]).map((p) => p.query)).toEqual(['antman', 'ant-man']);
    expect(fallbackPlans('iplay', [poster(1, 'Parenthood', { description: 'BBC iPlayer' })])).toEqual([
      { query: 'i play', filterTitle: true },
    ]);
    expect(fallbackPlans('spiderman', [])).toEqual([
      { query: 'spider man', filterTitle: true },
      { query: 'spider-man', filterTitle: true },
    ]);
    expect(fallbackPlans('avengers: endgame', [poster(1, 'The Oscars')]).map((p) => p.query)).toEqual(['avengers endgame']);
    expect(fallbackPlans('fast and furious', []).map((p) => p.query)).toEqual(['fast & furious']);
    expect(fallbackPlans('tom & jerry', []).map((p) => p.query)).toEqual(['tom and jerry']);
    expect(fallbackPlans('john wick 4', []).map((p) => p.query)).toEqual(['john wick']);
    expect(fallbackPlans('batman 2022', [poster(1, 'The Penguin')]).map((p) => p.query)).toEqual(['batman']);
    expect(fallbackPlans('خانه‌کاغذی', []).map((p) => p.query)).toEqual(['خانه کاغذی']);
  });
});

describe('rankResults and matchCached', () => {
  it('ranks title matches above description-only noise and keeps stable tie-breaking', () => {
    const ranked = rankResults(
      [
        poster(1, 'Avatar: The Last Airbender', { description: 'hitman mentioned' }),
        poster(2, 'Accident Man Hitmans Holiday'),
        poster(3, 'Hitman'),
        poster(4, 'Hit Man'),
      ],
      'hit man',
    );
    expect(ranked.map((p) => p.title)).toEqual([
      'Hitman',
      'Hit Man',
      'Accident Man Hitmans Holiday',
      'Avatar: The Last Airbender',
    ]);
  });

  it('deduplicates same type:id while allowing a movie and a series with the same id', () => {
    const ranked = rankResults(
      [
        poster(10, 'Hitman', { type: 'movie' }),
        poster(10, 'Hitman', { type: 'movie' }),
        poster(10, 'Hitman', { type: 'serie' }),
      ],
      'hitman',
    );
    expect(ranked.map((p) => `${p.type}:${p.id}`)).toEqual(['movie:10', 'serie:10']);
  });

  it('boosts matching year or sequel number while keeping exact full titles on top', () => {
    const batman = rankResults(
      [poster(1, 'The Penguin', { year: 2024 }), poster(2, 'Batman', { year: 1989 }), poster(3, 'The Batman', { year: 2022 })],
      'batman 2022',
    );
    expect(batman[0]!.title).toBe('The Batman');

    const wick = rankResults(
      [poster(1, 'John Wick'), poster(2, 'John Wick Chapter 2'), poster(3, 'John Wick Chapter 4')],
      'john wick 4',
    );
    expect(wick[0]!.title).toBe('John Wick Chapter 4');

    const blade = rankResults(
      [poster(1, 'Blade Runner', { year: 1982 }), poster(2, 'Blade Runner 2049', { year: 2017 })],
      'blade runner 2049',
    );
    expect(blade[0]!.title).toBe('Blade Runner 2049');

    const fast = rankResults(
      [poster(1, 'Fast X', { description: 'fast and furious' }), poster(2, 'Fast & Furious 6'), poster(3, 'Fast & Furious')],
      'fast and furious',
    );
    expect(fast.map((p) => p.title)).toEqual(['Fast & Furious', 'Fast & Furious 6', 'Fast X']);
  });

  it('matches already-known posters compactly without matching two-letter noise inside words', () => {
    const known = [poster(1, 'Up'), poster(2, 'Superbad'), poster(3, 'I Play Rocky'), poster(4, 'The Elephant Man')];
    expect(matchCached(known, 'up').map((p) => p.title)).toEqual(['Up']);
    expect(matchCached(known, 'iplay').map((p) => p.title)).toEqual(['I Play Rocky']);
    expect(matchCached(known, 'antman')).toEqual([]);
  });
});

describe('searchCatalog orchestration', () => {
  it('merges hit man -> Hitman, ranks exact titles first, and drops description-only noise from fallback', async () => {
    const fetch = vi.fn(async (term: string) => {
      if (term === 'hit man') return [poster(1, 'Hit Man'), poster(2, '82nd Golden Globe Awards')];
      if (term === 'hitman') return [poster(3, 'Avatar: The Last Airbender', { description: 'hitman' }), poster(4, 'Hitman')];
      return [];
    });
    const items = await searchCatalog('hit man', { fetch });
    expect(items.map((p) => p.title)).toEqual(['Hit Man', 'Hitman', '82nd Golden Globe Awards']);
    expect(fetch).toHaveBeenCalledTimes(3);
  });

  it('keeps i play free of iPlayer description noise from the joined fallback', async () => {
    const fetch = vi.fn(async (term: string) => {
      if (term === 'i play') return [poster(1, 'I Play Rocky')];
      if (term === 'iplay') return [poster(2, 'Parenthood', { description: 'BBC iPlayer' })];
      return [];
    });
    const items = await searchCatalog('i play', { fetch });
    expect(items.map((p) => p.title)).toEqual(['I Play Rocky']);
  });

  it('finds I Play Rocky when searching iplay and filters unrelated split hits', async () => {
    const fetch = vi.fn(async (term: string) => {
      if (term === 'iplay') return [poster(1, 'Parenthood', { description: 'BBC iPlayer' })];
      if (term === 'i play') return [poster(2, 'I Play Rocky'), poster(3, 'Unrelated Noise')];
      return [];
    });
    const items = await searchCatalog('iplay', { fetch });
    expect(items.map((p) => p.title)).toEqual(['I Play Rocky', 'Parenthood']);
  });

  it('returns [] with zero requests when cleaning leaves fewer than MIN_SEARCH chars', async () => {
    const fetch = vi.fn(async () => []);
    expect(await searchCatalog('//', { fetch })).toEqual([]);
    expect(await searchCatalog("a'", { fetch })).toEqual([]);
    expect(fetch).not.toHaveBeenCalled();
  });

  it('propagates primary failures without firing fallbacks, but tolerates fallback failures', async () => {
    const failingPrimary = vi.fn(async () => {
      throw new Error('network');
    });
    await expect(searchCatalog('hit man', { fetch: failingPrimary })).rejects.toThrow('network');
    expect(failingPrimary).toHaveBeenCalledTimes(1);

    const failingFallback = vi.fn(
      async (term: string, opts: { reportNetworkFailure?: boolean; affectRotation?: boolean; timeoutMs?: number }) => {
        if (term === 'hit man') return [poster(1, 'Hit Man')];
        expect(opts.reportNetworkFailure).toBe(false);
        expect(opts.affectRotation).toBe(false);
        expect(opts.timeoutMs).toBe(FALLBACK_TIMEOUT_MS);
        throw new Error('HTTP 500');
      },
    );
    const items = await searchCatalog('hit man', { fetch: failingFallback });
    expect(items.map((p) => p.title)).toEqual(['Hit Man']);
  });

  it('returns finished primary results after FALLBACK_TIMEOUT_MS when a fallback never answers', async () => {
    vi.useFakeTimers();
    try {
      const signals: AbortSignal[] = [];
      const fetch = vi.fn((term: string, opts: { signal?: AbortSignal }) => {
        if (term === 'hit man') return Promise.resolve([poster(1, 'Hit Man')]);
        if (opts.signal) signals.push(opts.signal);
        if (term === 'hit-man') return Promise.resolve([poster(2, 'Hit-Man')]);
        // Never settles, even after abort, to prove searchCatalog enforces its own deadline too.
        return new Promise<Poster[]>(() => {});
      });

      const pending = searchCatalog('hit man', { fetch });
      await vi.advanceTimersByTimeAsync(FALLBACK_TIMEOUT_MS);
      const items = await pending;
      expect(items.map((p) => p.title)).toEqual(['Hit Man', 'Hit-Man']);
      expect(signals.length).toBeGreaterThan(0);
      expect(signals.every((s) => s.aborted)).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it('cancels immediately on caller AbortSignal even while a fallback hangs', async () => {
    vi.useFakeTimers();
    try {
      const ac = new AbortController();
      const fetch = vi.fn((term: string) => {
        if (term === 'hit man') return Promise.resolve([poster(1, 'Hit Man')]);
        return new Promise<Poster[]>(() => {});
      });

      const pending = searchCatalog('hit man', { fetch, signal: ac.signal });
      const settled = expect(pending).rejects.toMatchObject({ name: 'AbortError' });
      await Promise.resolve();
      ac.abort();
      await settled;
    } finally {
      vi.useRealTimers();
    }
  });

  it('stops promptly when cancelled via AbortSignal', async () => {
    const ac = new AbortController();
    const fetch = vi.fn(async () => {
      ac.abort();
      return [poster(1, 'Hit Man')];
    });
    await expect(searchCatalog('hit man', { fetch, signal: ac.signal })).rejects.toMatchObject({ name: 'AbortError' });
    expect(fetch).toHaveBeenCalledTimes(1);
  });
});
