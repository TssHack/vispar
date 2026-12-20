import { describe, expect, it } from 'vitest';

import { imageToShow } from '@/lib/artImage';

describe('poster and cover images', () => {
  it('shows the placeholder for an image that failed, and still loads the next one', () => {
    expect(imageToShow('https://example.org/broken.jpg', null)).toBe('https://example.org/broken.jpg');
    expect(imageToShow('https://example.org/broken.jpg', 'https://example.org/broken.jpg')).toBeNull();
    expect(imageToShow('https://example.org/next.jpg', 'https://example.org/broken.jpg')).toBe('https://example.org/next.jpg');
  });

  it('loads nothing without an address', () => {
    expect(imageToShow('', null)).toBeNull();
    expect(imageToShow(undefined, null)).toBeNull();
  });
});
