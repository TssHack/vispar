import { describe, expect, it } from 'vitest';

import { genreRoute } from '@/lib/catalogRoutes';

describe('genre chips', () => {
  it('open the list of the same kind as the title they are on', () => {
    expect(genreRoute('serie', 'درام')).toMatchObject({ pathname: '/series', params: { genre: 'درام' } });
    expect(genreRoute('movie', 'درام')).toMatchObject({ pathname: '/movies', params: { genre: 'درام' } });
  });
});
