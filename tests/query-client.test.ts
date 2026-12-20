import { onlineManager, QueryObserver } from '@tanstack/react-query';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { createQueryClient } from '@/api/queryClient';

describe('queries without a connection', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    onlineManager.setOnline(false);
  });
  afterEach(() => {
    onlineManager.setOnline(true);
    vi.useRealTimers();
  });

  it('load, then fail after one retry, and load again when asked after the connection is back', async () => {
    const client = createQueryClient();
    let connected = false;
    const queryFn = vi.fn(async () => {
      if (!connected) throw new TypeError('Failed to fetch');
      return ['a title'];
    });
    const observer = new QueryObserver(client, { queryKey: ['movie', 'list'], queryFn });
    const stop = observer.subscribe(() => {});
    expect(observer.getCurrentResult()).toMatchObject({ isLoading: true, fetchStatus: 'fetching' });
    await vi.advanceTimersByTimeAsync(3000);
    expect(observer.getCurrentResult()).toMatchObject({ isLoading: false, isError: true });
    expect(queryFn).toHaveBeenCalledTimes(2);

    connected = true;
    onlineManager.setOnline(true);
    await client.refetchQueries({ predicate: (q) => q.state.status === 'error' });
    expect(observer.getCurrentResult()).toMatchObject({ isError: false, data: ['a title'] });
    expect(queryFn).toHaveBeenCalledTimes(3);
    stop();
    client.clear();
  });
});
