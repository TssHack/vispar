import { QueryClient } from '@tanstack/react-query';

/**
 * `networkMode: 'always'`: by default a query that starts without a connection is paused, with neither
 * a loading nor an error state, and screens say that nothing was found. A request that fails says what is
 * wrong; the root layout loads failed queries again when the connection is back.
 */
export const createQueryClient = () =>
  new QueryClient({
    defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false, networkMode: 'always' } },
  });
