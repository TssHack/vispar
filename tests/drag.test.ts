import { describe, expect, it } from 'vitest';

import { decay, MIN_SPEED, nextVelocity, SWIPE_DISTANCE, swipeDirection } from '@/lib/drag';

describe('swipeDirection', () => {
  it('drag to the left brings the next slide, to the right the previous one (RTL, like a touch swipe)', () => {
    expect(swipeDirection(-SWIPE_DISTANCE)).toBe('next');
    expect(swipeDirection(-300)).toBe('next');
    expect(swipeDirection(SWIPE_DISTANCE)).toBe('prev');
  });
  it('a short drag changes nothing', () => {
    expect(swipeDirection(0)).toBeNull();
    expect(swipeDirection(SWIPE_DISTANCE - 1)).toBeNull();
    expect(swipeDirection(-(SWIPE_DISTANCE - 1))).toBeNull();
  });
});

describe('glide', () => {
  it('slows down and stops', () => {
    let v = 2;
    let steps = 0;
    while (v && steps < 1000) {
      v = decay(v, 16);
      steps++;
    }
    expect(v).toBe(0);
    expect(steps).toBeGreaterThan(20);
    expect(steps).toBeLessThan(400);
  });
  it('keeps direction while slowing', () => {
    expect(decay(-1, 16)).toBeLessThan(0);
    expect(Math.abs(decay(-1, 16))).toBeLessThan(1);
    expect(decay(MIN_SPEED / 2, 16)).toBe(0);
  });
  it('velocity follows the pointer and ignores zero-length intervals', () => {
    expect(nextVelocity(0, 10, 10)).toBeCloseTo(0.8);
    expect(nextVelocity(0.5, 10, 0)).toBe(0.5);
  });
});
