import { describe, expect, it } from 'vitest';

import { detailState } from '@/api/lookup';

describe('what a title page shows', () => {
  const idle = { data: undefined as unknown, isLoading: false, isError: false, isPaused: false };

  it('shows the title as soon as there is one, even if a later request failed', () => {
    expect(detailState({ ...idle, data: { id: 1 } })).toBe('ready');
    expect(detailState({ ...idle, data: { id: 1 }, isError: true })).toBe('ready');
  });

  it('never calls a title missing because the request failed', () => {
    expect(detailState({ ...idle, isError: true })).toBe('error');
    expect(detailState({ ...idle, isPaused: true })).toBe('error');
  });

  it('shows the spinner while loading and while trying again', () => {
    expect(detailState({ ...idle, isLoading: true })).toBe('loading');
  });

  it('says not found when the catalogue answered without it, or the link has no id', () => {
    expect(detailState({ ...idle, data: null })).toBe('missing');
    expect(detailState(idle)).toBe('missing');
  });
});
