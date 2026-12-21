import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AppState } from 'react-native';

import { findSaved, type SavedPoster } from '@/library/store';
import { useNetStatus } from '@/net/connectivity';
import { cleanQuery, searchCatalog } from '@/search/query';

import { api } from './client';
import { lookUp, MIN_SEARCH, searchWaiting } from './lookup';
import { fetchNewest, isDue } from './newest';
import type { ContentType, Poster } from './types';

/**
 * The API has no "get by id" endpoint, so detail screens read the item from what the lists and
 * search already loaded. Every fetched poster is remembered here.
 */
const known = new Map<string, Poster>();
const keyOf = (type: ContentType, id: number) => `${type}:${id}`;
const remember = (items: Poster[]) => {
  for (const p of items) known.set(keyOf(p.type, p.id), p);
  return items;
};
export const findPoster = (type: ContentType, id: number) => known.get(keyOf(type, id)) ?? null;

/** Library snapshots lack a few list fields; fill them so screens can treat them as posters. */
export function fromSaved(s: SavedPoster): Poster {
  return { description: '', rating: 0, duration: null, country: [], sources: [], ...s } as Poster;
}

/** Everything currently known: list pages, search results and the library. */
export function knownPosters(): Poster[] {
  return [...known.values()];
}

const PAGE_HINT = 10;

/** When each list's first page last came in. The query's own time is also renewed by every further page. */
const firstPageAt: Record<ContentType, number> = { movie: 0, serie: 0 };

const loadPage = async (type: ContentType, page: number) => remember(type === 'movie' ? await api.movies(page) : await api.series(page));

function usePaged(type: ContentType) {
  return useInfiniteQuery({
    queryKey: [type, 'list'],
    initialPageParam: 0,
    queryFn: async ({ pageParam }) => {
      const items = await loadPage(type, pageParam);
      if (pageParam === 0) firstPageAt[type] = Date.now();
      return items;
    },
    // The API gives no total; stop when a page comes back empty.
    getNextPageParam: (last, _all, lastParam) => (last.length === 0 ? undefined : lastParam + 1),
    staleTime: 5 * 60_000,
  });
}

export const useMovies = () => usePaged('movie');
export const useSeries = () => usePaged('serie');

export function flatten(pages: Poster[][] | undefined): Poster[] {
  if (!pages) return [];
  const seen = new Set<string>();
  const out: Poster[] = [];
  for (const page of pages)
    for (const p of page) {
      const k = keyOf(p.type, p.id);
      if (!seen.has(k)) {
        seen.add(k);
        out.push(p);
      }
    }
  return out;
}

/**
 * A catalogue list for the home page, which can stay open for days: when the viewer comes back to the app
 * after a while, the titles added since are put in front. Only the first pages are read again, and the
 * list itself is left alone, because the catalogue grid scrolls through the same one.
 */
export function useLiveList(type: ContentType) {
  const query = usePaged(type);
  const net = useNetStatus();
  const [newest, setNewest] = useState<{ at: number; items: Poster[] }>({ at: 0, items: [] });
  const pages = query.data?.pages;
  const items = useMemo(() => {
    // A list that was read again in the meantime is the newer of the two.
    const added = newest.at > firstPageAt[type] ? newest.items : [];
    return flatten([added, ...(pages ?? [])]);
  }, [type, newest, pages]);

  const latest = useRef({ at: 0, items });
  latest.current = { at: newest.at, items };
  const busy = useRef(false);
  const refresh = useCallback(async () => {
    const at = Date.now();
    if (busy.current || !isDue(Math.max(firstPageAt[type], latest.current.at), at)) return;
    busy.current = true;
    try {
      setNewest({ at, items: await fetchNewest(latest.current.items, (n) => loadPage(type, n)) });
    } catch {
      // The page stays as it is; the next return tries again.
    } finally {
      busy.current = false;
    }
  }, [type]);

  useEffect(() => {
    const sub = AppState.addEventListener('change', (s) => {
      if (s === 'active') void refresh();
    });
    return () => sub.remove();
  }, [refresh]);
  // A TV that wakes up is back before its network is: look again once that works.
  useEffect(() => {
    if (net === 'online') void refresh();
  }, [net, refresh]);

  return { ...query, items };
}

export function useSeasons(seriesId: number | null) {
  return useQuery({
    queryKey: ['serie', seriesId, 'seasons'],
    enabled: !!seriesId,
    queryFn: () => api.seasons(seriesId as number),
    staleTime: 10 * 60_000,
  });
}

export function useDebounced<T>(value: T, ms = 350) {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

export function useSearch(query: string) {
  const q = useDebounced(query.trim());
  const key = cleanQuery(q).toLowerCase() || q.toLowerCase();
  const search = useQuery({
    queryKey: ['search', key],
    enabled: q.length >= MIN_SEARCH,
    queryFn: async ({ signal }) =>
      remember(
        await searchCatalog(q, {
          fetch: (term, opts) => api.search(term, opts),
          cached: knownPosters,
          signal,
        }),
      ),
    staleTime: 60_000,
  });
  return { search, waiting: searchWaiting(query, q, search.isPending) };
}

/** Detail lookup: cached item first, then a search by its saved name, then a few list pages. */
export function usePoster(type: ContentType, id: number) {
  const saved = findSaved(type, id);
  const found = findPoster(type, id) ?? (saved ? fromSaved(saved) : null);
  // A restored backup carries no source URLs; a movie without them cannot play, so fetch it fresh.
  const cached = found && type === 'movie' && found.sources.length === 0 ? null : found;
  return useQuery({
    queryKey: [type, id, 'detail'],
    initialData: cached ?? undefined,
    enabled: !cached && !!id,
    queryFn: () =>
      lookUp({
        type,
        id,
        title: found?.title,
        search: async (title) => remember(await api.search(title)),
        list: async (page) => remember(type === 'movie' ? await api.movies(page) : await api.series(page)),
        maxPages: PAGE_HINT,
      }),
    staleTime: Infinity,
  });
}
