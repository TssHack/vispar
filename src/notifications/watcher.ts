import { AppState, Platform } from 'react-native';

import { api } from '@/api/client';
import type { Poster } from '@/api/types';
import { libraryStore } from '@/library/store';
import { faNum } from '@/lib/format';
import { createPersistedStore } from '@/lib/persist';
import { settingsStore } from '@/settings/store';

import { getPermission, notifyLocal } from '.';
import { countEpisodes, diffEpisodes, pickSeries, withEpisodes, type EpisodeCounts } from './episodes';

type Seen = { movie: number[]; serie: number[]; lastCheck: number; seeded: boolean; episodes: EpisodeCounts; lastEpisodeCheck: number; /** When each series was last looked up, by id. */ episodeChecks: Record<string, number> };

const seenStore = createPersistedStore<Seen>('vispar.notify', { movie: [], serie: [], lastCheck: 0, seeded: false, episodes: {}, lastEpisodeCheck: 0, episodeChecks: {} });

const MIN_GAP = 30 * 60_000;
const KEEP = 80;

const titles = (items: Poster[]) =>
  items
    .slice(0, 3)
    .map((p) => p.title)
    .join('، ');

/**
 * While the system does not let the app notify, nothing is recorded as seen: the titles and
 * episodes that arrive meanwhile are still announced once permission is given.
 */
const mayNotify = async () => (await getPermission()) === 'granted';

/**
 * Runs of a check wait for each other. The launch, foreground, timer and Settings triggers can
 * overlap while a run waits on the network; two runs at once would compare against the same
 * `seen` and announce the same titles twice. A later run starts after the earlier one has
 * recorded what it saw, so it only announces what is newer still.
 */
function oneAtATime(run: (force: boolean) => Promise<number>): (force?: boolean) => Promise<number> {
  let last: Promise<unknown> = Promise.resolve();
  return (force = false) => {
    const next = last.then(() => run(force));
    last = next.catch(() => undefined);
    return next;
  };
}

/**
 * Looks at the newest page of movies and series and tells the user about titles it has not seen.
 * The very first run only records what exists, so installing the app never fires a flood.
 */
export const checkNewContent = oneAtATime(async (force) => {
  await Promise.all([seenStore.ready, settingsStore.ready]);
  if (!settingsStore.get().notifyNewContent || !(await mayNotify())) return 0;
  const seen = seenStore.get();
  if (!force && Date.now() - seen.lastCheck < MIN_GAP) return 0;

  let movies: Poster[] = [];
  let series: Poster[] = [];
  try {
    [movies, series] = await Promise.all([api.movies(0), api.series(0)]);
  } catch {
    return 0;
  }

  const freshMovies = movies.filter((p) => !seen.movie.includes(p.id));
  const unseenSeries = series.filter((p) => !seen.serie.includes(p.id));
  seenStore.set({
    ...seenStore.get(),
    movie: [...new Set([...movies.map((p) => p.id), ...seen.movie])].slice(0, KEEP),
    serie: [...new Set([...series.map((p) => p.id), ...seen.serie])].slice(0, KEEP),
    lastCheck: Date.now(),
    seeded: true,
  });
  if (!seen.seeded) return 0;
  // A list can name a series before any of its episodes can be played.
  const freshSeries = await withEpisodes(unseenSeries, api.seasons);

  const total = freshMovies.length + freshSeries.length;
  if (!total) return 0;
  const parts: string[] = [];
  if (freshMovies.length) parts.push(`${faNum(freshMovies.length)} فیلم`);
  if (freshSeries.length) parts.push(`${faNum(freshSeries.length)} سریال`);
  const lead = freshMovies.length >= freshSeries.length ? freshMovies : freshSeries;
  await notifyLocal({
    title: `${parts.join(' و ')} جدید در ویسپار`,
    body: titles([...freshMovies, ...freshSeries]),
    url: lead[0] ? `/${lead[0].type === 'movie' ? 'movie' : 'series'}/${lead[0].id}` : '/',
  });
  return total;
});

/**
 * Tells the user when a series in "my list" (or one they are watching) gets new episodes.
 * Only a few series are checked each time (see `pickSeries`), and the first look just records the count.
 */
export const checkNewEpisodes = oneAtATime(async (force) => {
  await Promise.all([seenStore.ready, settingsStore.ready, libraryStore.ready]);
  if (!settingsStore.get().notifyEpisodes || !(await mayNotify())) return 0;
  const seen = seenStore.get();
  if (!force && Date.now() - seen.lastEpisodeCheck < MIN_GAP) return 0;

  const lib = libraryStore.get();
  const ids = new Map<number, string>();
  const activity = new Map<number, number>();
  const add = ({ type, id, title }: { type: string; id: number; title: string }, at: number) => {
    if (type !== 'serie') return;
    if (!ids.has(id)) ids.set(id, title);
    activity.set(id, Math.max(activity.get(id) ?? 0, at));
  };
  for (const f of lib.favorites) add(f.poster, f.addedAt);
  for (const p of Object.values(lib.progress)) add(p.poster, p.updatedAt);
  const watched = pickSeries(activity, seen.episodeChecks);
  if (!watched.length) return 0;

  const counts: Record<number, number> = {};
  await Promise.all(
    watched.map(async (id) => {
      try {
        counts[id] = countEpisodes(await api.seasons(id));
      } catch {
        // skip this series for now; it is checked again next time
      }
    }),
  );
  const { fresh, next } = diffEpisodes(seen.episodes ?? {}, counts);
  const now = Date.now();
  // Offline nobody had a turn. Otherwise a series that cannot be read gives its place to the next one.
  const turns = Object.keys(counts).length ? Object.fromEntries(watched.map((id) => [id, now])) : {};
  const episodeChecks = Object.fromEntries(Object.entries({ ...seen.episodeChecks, ...turns }).filter(([id]) => ids.has(Number(id))));
  seenStore.set({ ...seenStore.get(), episodes: next, lastEpisodeCheck: now, episodeChecks });

  for (const f of fresh) {
    const title = ids.get(f.id) ?? 'سریال';
    await notifyLocal({
      title: `قسمت جدید «${title}»`,
      body: `${faNum(f.added)} قسمت جدید اضافه شد؛ حالا ${faNum(f.total)} قسمت دارد.`,
      url: `/series/${f.id}`,
    });
  }
  return fresh.length;
});

let started = false;
/** Checks at launch, whenever the app returns to the foreground, and every half hour while open. */
export function startContentWatcher() {
  if (started || Platform.isTV) return;
  started = true;
  const all = () => {
    void checkNewContent();
    void checkNewEpisodes();
  };
  all();
  AppState.addEventListener('change', (s) => {
    if (s === 'active') all();
  });
  setInterval(all, MIN_GAP);
}
