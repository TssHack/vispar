import type { Poster } from '@/api/types';

/** Same type, sharing a genre: most genres in common first, then the best rated. */
export function similarTo(poster: Poster, known: Poster[]): Poster[] {
  const titles = new Set(poster.genres.map((g) => g.title));
  if (!titles.size) return [];
  return known
    .filter((p) => p.type === poster.type && p.id !== poster.id)
    .map((p) => ({ p, score: p.genres.filter((g) => titles.has(g.title)).length }))
    .filter((x) => x.score > 0)
    .sort((a, b) => b.score - a.score || b.p.imdb - a.p.imdb)
    .slice(0, 16)
    .map((x) => x.p);
}
