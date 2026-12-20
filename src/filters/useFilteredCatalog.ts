import { useEffect, useMemo, useState } from 'react';

import { flatten, useMovies, useSeries } from '@/api/hooks';
import type { ContentType } from '@/api/types';

import { activeCount, applyFilters, EMPTY_FILTERS, optionsFrom, type Filters } from './filters';
import { pageFailed, searchesOn } from './paging';

/**
 * Infinite list + client-side filters. The API has no filter parameters, so while filters are
 * active and few items match, more pages are fetched automatically (up to a cap, or until one fails).
 */
export function useFilteredCatalog(type: ContentType) {
  const q = type === 'movie' ? useMovies() : useSeries(); // eslint-disable-line react-hooks/rules-of-hooks
  const [filters, setFilters] = useState<Filters>(EMPTY_FILTERS);
  const all = useMemo(() => flatten(q.data?.pages), [q.data]);
  const items = useMemo(() => applyFilters(all, filters), [all, filters]);
  const options = useMemo(() => optionsFrom(all), [all]);
  const pages = q.data?.pages.length ?? 0;
  const filtering = activeCount(filters) > 0;
  const searchingMore = searchesOn(q, { filtering, found: items.length, pages });

  useEffect(() => {
    if (searchingMore && !q.isFetchingNextPage && !q.isLoading) q.fetchNextPage();
  }, [searchingMore, q.isFetchingNextPage, q.isLoading]); // eslint-disable-line react-hooks/exhaustive-deps

  return {
    query: q,
    all,
    items,
    filters,
    setFilters,
    options,
    searchingMore: searchingMore || (filtering && q.isFetchingNextPage),
    loadMore: () => q.hasNextPage && !q.isFetchingNextPage && !(filtering && pageFailed(q)) && q.fetchNextPage(),
    /** Asks again for what failed: the next page, or the list itself. */
    retry: () => void (q.isFetchNextPageError ? q.fetchNextPage() : q.refetch()),
  };
}
