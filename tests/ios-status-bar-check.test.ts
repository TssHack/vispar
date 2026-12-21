import { createRequire } from 'node:module';
import { describe, expect, it } from 'vitest';

const { check } = createRequire(import.meta.url)('../e2e/ios/status-bar.cjs') as { check: (bmp: Buffer, theme: 'light' | 'dark') => { ok: boolean } };

/** A 100x60 bitmap of one grey, with a 10x10 "clock" of another near the top or the bottom. */
function image(page: number, clock: number, options: { depth?: 24 | 32; topDown?: boolean; clockAt?: number } = {}) {
  const { depth = 24, topDown = false, clockAt = 10 } = options;
  const [w, h, bytes] = [100, 60, depth / 8];
  const stride = Math.ceil((w * bytes) / 4) * 4;
  const bmp = Buffer.alloc(54 + stride * h, page);
  bmp.write('BM', 0, 'latin1');
  bmp.writeUInt32LE(54, 10);
  bmp.writeInt32LE(w, 18);
  bmp.writeInt32LE(topDown ? -h : h, 22);
  bmp.writeUInt16LE(depth, 28);
  for (let y = clockAt; y < clockAt + 10; y++) {
    const row = 54 + (topDown ? y : h - 1 - y) * stride;
    bmp.fill(clock, row + 20 * bytes, row + 30 * bytes);
  }
  return bmp;
}

describe('the status bar check of the iOS simulator run', () => {
  it('accepts text that stands out from the page, in every row order and depth', () => {
    for (const depth of [24, 32] as const) {
      for (const topDown of [false, true]) {
        expect(check(image(245, 20, { depth, topDown }), 'light').ok).toBe(true);
        expect(check(image(9, 255, { depth, topDown }), 'dark').ok).toBe(true);
      }
    }
  });

  it('refuses white text on a light page (#94) and black text on a dark one', () => {
    expect(check(image(246, 255), 'light').ok).toBe(false);
    expect(check(image(9, 0), 'dark').ok).toBe(false);
  });

  it('refuses a page in the other theme', () => {
    expect(check(image(9, 255), 'light').ok).toBe(false);
    expect(check(image(246, 20), 'dark').ok).toBe(false);
  });

  it('ignores dark content below the status bar', () => {
    expect(check(image(245, 20, { clockAt: 50 }), 'light').ok).toBe(false);
  });
});
