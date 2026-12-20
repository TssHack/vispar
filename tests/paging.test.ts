import { InfiniteQueryObserver, QueryClient } from '@tanstack/react-query';
import { describe, expect, it } from 'vitest';

import { loadsMore, pageFailed, searchesOn } from '@/filters/paging';

const idle = { hasNextPage: true, isFetchingNextPage: false, isFetchNextPageError: false };
const few = { filtering: true, found: 3, pages: 2 };

describe('a filtered list reading further pages by itself', () => {
  it('goes on while there are few matches and more pages', () => {
    expect(searchesOn(idle, few)).toBe(true);
    expect(searchesOn(idle, { ...few, found: 24 })).toBe(false);
    expect(searchesOn(idle, { ...few, pages: 15 })).toBe(false);
    expect(searchesOn(idle, { ...few, filtering: false })).toBe(false);
    expect(searchesOn({ ...idle, hasNextPage: false }, few)).toBe(false);
  });

  it('stops at a failed page and goes on once the viewer tries again', () => {
    const failed = { ...idle, isFetchNextPageError: true };
    expect(pageFailed(failed)).toBe(true);
    expect(searchesOn(failed, few)).toBe(false);
    expect(searchesOn({ ...failed, isFetchingNextPage: true }, few)).toBe(true);
  });

  it('asks a dead connection once, not without end', async () => {
    const asked: number[] = [];
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const list = new InfiniteQueryObserver(client, {
      queryKey: ['movie', 'list'],
      initialPageParam: 0,
      queryFn: async ({ pageParam }) => {
        asked.push(pageParam);
        if (pageParam > 0) throw new Error('network');
        return ['film'];
      },
      getNextPageParam: (_last: string[], _all: string[][], page: number) => page + 1,
    });
    const stop = list.subscribe(() => {});
    await list.refetch();
    for (let i = 0; i < 10 && searchesOn(list.getCurrentResult(), few); i++) await list.fetchNextPage();
    expect(asked).toEqual([0, 1]);
    expect(list.getCurrentResult().error).toBeTruthy();
    stop();
    client.clear();
  });
});

describe('the end of a list', () => {
  it('fetches the next page, one at a time', () => {
    expect(loadsMore(idle)).toBe(true);
    expect(loadsMore({ ...idle, isFetchingNextPage: true })).toBe(false);
    expect(loadsMore({ ...idle, hasNextPage: false })).toBe(false);
  });

  it('leaves a failed page to the retry button', () => {
    expect(loadsMore({ ...idle, isFetchNextPageError: true })).toBe(false);
  });
});
