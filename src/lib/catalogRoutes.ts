import type { ContentType } from '@/api/types';

/** The list a genre chip opens: films from a film, series from a series. */
export const genreRoute = (type: ContentType, genre: string) => ({
  pathname: type === 'serie' ? ('/series' as const) : ('/movies' as const),
  params: { genre },
});
