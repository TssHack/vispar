/** Pure helpers for "new episode" alerts (kept free of React Native so they can be unit tested). */

export type EpisodeCounts = Record<string, number>;

export type NewEpisodes = { id: number; added: number; total: number };

/**
 * Compares the episode counts seen last time with the current ones.
 * A series seen for the first time is only recorded, never announced.
 */
export function diffEpisodes(previous: EpisodeCounts, current: Record<number, number>): { fresh: NewEpisodes[]; next: EpisodeCounts } {
  const next: EpisodeCounts = { ...previous };
  const fresh: NewEpisodes[] = [];
  for (const [rawId, total] of Object.entries(current)) {
    const id = Number(rawId);
    const had = previous[rawId];
    if (had !== undefined && total > had) fresh.push({ id, added: total - had, total });
    // Never go backwards: a temporarily shorter list must not re-announce later.
    next[rawId] = Math.max(had ?? 0, total);
  }
  return { fresh, next };
}

/** Looked up every time, and taking turns: eight in all, so one check stays small. */
const RECENT = 4;
const TURNS = 4;

/**
 * Which series to look up now: the ones watched or saved last, then those that have waited longest.
 * `activity` and `checked` hold times by series id; a series that was never checked goes first.
 */
export function pickSeries(activity: Map<number, number>, checked: Record<string, number>): number[] {
  const ids = [...activity.keys()].sort((a, b) => activity.get(b)! - activity.get(a)!);
  const waiting = ids.slice(RECENT).sort((a, b) => (checked[a] ?? 0) - (checked[b] ?? 0));
  return [...ids.slice(0, RECENT), ...waiting.slice(0, TURNS)];
}

/** Counts every episode across the seasons of one series. */
export function countEpisodes(seasons: { episodes: unknown[] }[]): number {
  return seasons.reduce((n, s) => n + s.episodes.length, 0);
}

/** At most this many new series are looked up, so one check stays small. */
const MAX_LOOKUPS = 6;

/** The series that can be watched already. One whose episodes cannot be read now is left out. */
export async function withEpisodes<T extends { id: number }>(series: T[], load: (id: number) => Promise<{ episodes: unknown[] }[]>): Promise<T[]> {
  const some = series.slice(0, MAX_LOOKUPS);
  const counts = await Promise.all(some.map((s) => load(s.id).then(countEpisodes, () => 0)));
  return some.filter((_, n) => counts[n]! > 0);
}
