import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

import { afterFade } from '@/lib/toastState';

describe('toasts', () => {
  const first = { id: 1 };
  const second = { id: 2 };

  it('a toast that has faded out leaves the screen', () => {
    expect(afterFade(first, first)).toBeNull();
    expect(afterFade(null, first)).toBeNull();
  });

  it('one that arrived during the fade stays', () => {
    expect(afterFade(second, first)).toBe(second);
  });

  it('the host clears a toast only through that rule', () => {
    const src = readFileSync('src/components/Toast.tsx', 'utf8');
    expect(src).toMatch(/setMsg\(\(shown\) => afterFade\(shown, msg\)\)/);
    expect(src).not.toMatch(/setMsg\(null\)/);
  });
});
