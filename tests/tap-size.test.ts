import { describe, expect, it } from 'vitest';

import { MIN_TAP, tapSlop } from '@/theme/tokens';

describe('tapSlop', () => {
  it('brings a small control up to the minimum touch size on every side', () => {
    expect(tapSlop(36)).toEqual({ top: 4, bottom: 4, left: 0, right: 0 });
    const s = tapSlop(28, 32);
    expect(28 + s.top + s.bottom).toBe(MIN_TAP);
    expect(32 + s.left + s.right).toBe(MIN_TAP);
  });

  it('adds nothing to a control that is already large enough', () => {
    expect(tapSlop(52, 120)).toEqual({ top: 0, bottom: 0, left: 0, right: 0 });
  });
});
