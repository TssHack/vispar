import type { Season } from '@/api/types';
import type { LastEpisode } from '@/library/store';

/** A season that exists: the catalogue may have dropped the one that was open or saved. */
export const clampSeason = (index: number, count: number): number => Math.max(0, Math.min(Math.trunc(index), count - 1));

export type NextUp = { s: number; e: number; resume: boolean };

/**
 * What the main button plays: the episode that was left, the one after it when it was finished, or the
 * first one. Only ever an episode that is in the list.
 */
export function nextUp(list: Season[], last: LastEpisode | null): NextUp | null {
  if (last) {
    const { seasonIndex: s, episodeIndex: e } = last;
    if (!last.finished) {
      if (list[s]?.episodes[e]) return { s, e, resume: true };
    } else if (list[s]?.episodes[e + 1]) return { s, e: e + 1, resume: false };
    else if (list[s + 1]?.episodes.length) return { s: s + 1, e: 0, resume: false };
  }
  return list[0]?.episodes.length ? { s: 0, e: 0, resume: false } : null;
}
