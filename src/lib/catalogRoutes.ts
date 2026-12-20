import type { ContentType } from '@/api/types';

/**
 * The lists and the search page stay open behind the others, and only react when their parameters
 * change. `at` makes every tap a change, so the same genre or the same words work a second time.
 */
const tap = (now: number) => ({ at: String(now) });

/** The list a genre chip opens: films from a film, series from a series. */
export const genreRoute = (type: ContentType, genre: string, now = Date.now()) => ({
  pathname: type === 'serie' ? ('/series' as const) : ('/movies' as const),
  params: { genre, ...tap(now) },
});

export const searchRoute = (q: string, now = Date.now()) => ({ pathname: '/search' as const, params: { q, ...tap(now) } });
