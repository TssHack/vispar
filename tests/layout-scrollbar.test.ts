import { describe, expect, it } from 'vitest';

import { scrollbarWidth } from '@/hooks/useLayout';

describe('scrollbarWidth', () => {
  it('is 0 outside a browser (native, tests)', () => {
    expect(scrollbarWidth()).toBe(0);
  });
});
