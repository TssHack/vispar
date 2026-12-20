import { describe, expect, it } from 'vitest';

import { genreRoute, searchRoute } from '@/lib/catalogRoutes';

describe('genre chips', () => {
  it('open the list of the same kind as the title they are on', () => {
    expect(genreRoute('serie', 'درام')).toMatchObject({ pathname: '/series', params: { genre: 'درام' } });
    expect(genreRoute('movie', 'درام')).toMatchObject({ pathname: '/movies', params: { genre: 'درام' } });
  });
});

describe('the same request a second time', () => {
  it('changes the parameters, so the open page applies it again', () => {
    expect(genreRoute('movie', 'درام', 1).params).not.toEqual(genreRoute('movie', 'درام', 2).params);
    expect(searchRoute('matrix', 1).params).not.toEqual(searchRoute('matrix', 2).params);
    expect(searchRoute('matrix', 1)).toMatchObject({ pathname: '/search', params: { q: 'matrix' } });
  });
});
