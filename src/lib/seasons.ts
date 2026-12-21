import type { Season } from '@/api/types';
import type { LastEpisode } from '@/library/store';

/** A season that exists: the catalogue may have dropped the one that was open or saved. */
export const clampSeason = (index: number, count: number): number => Math.max(0, Math.min(Math.trunc(index), count - 1));

export type NextUp = { s: number; e: number; resume: boolean };

/**
 * Where a saved episode is now. Positions count playable episodes only, so they shift when the
 * catalogue adds a file to an earlier episode or season: the episode's id finds it first, and the
 * saved position is the fallback (for old entries and episodes without an id).
 */
export function locateEpisode(list: Season[], ref: { seasonIndex: number; episodeIndex: number; episodeId?: number }): { s: number; e: number } {
  if (ref.episodeId) {
    for (let s = 0; s < list.length; s++) {
      const e = list[s].episodes.findIndex((ep) => ep.id === ref.episodeId);
      if (e >= 0) return { s, e };
    }
  }
  return { s: ref.seasonIndex, e: ref.episodeIndex };
}

/**
 * What the main button plays: the episode that was left, the one after it when it was finished, or the
 * first one. Only ever an episode that is in the list.
 */
export function nextUp(list: Season[], last: LastEpisode | null): NextUp | null {
  if (last) {
    const { s, e } = locateEpisode(list, last);
    if (!last.finished) {
      if (list[s]?.episodes[e]) return { s, e, resume: true };
    } else if (list[s]?.episodes[e + 1]) return { s, e: e + 1, resume: false };
    else if (list[s + 1]?.episodes.length) return { s: s + 1, e: 0, resume: false };
  }
  return list[0]?.episodes.length ? { s: 0, e: 0, resume: false } : null;
}
