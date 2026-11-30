import { join } from 'node:path';

import sharp from 'sharp';
import { describe, expect, it } from 'vitest';

// Where the system shows the icon as it is, it must have rounded (transparent) corners; where the
// system rounds or masks it itself (iOS, maskable PWA icons, Android 8+ adaptive layers), it must
// stay a full square: iOS rejects transparent corners and masks would cut into a rounded shape.
const ROOT = join(__dirname, '..');

async function pixels(file: string) {
  const { data, info } = await sharp(join(ROOT, file)).ensureAlpha().raw().toBuffer({ resolveWithObject: true });
  const alpha = (x: number, y: number) => data[(y * info.width + x) * 4 + 3];
  const w = info.width - 1;
  const h = info.height - 1;
  return {
    corners: [alpha(0, 0), alpha(w, 0), alpha(0, h), alpha(w, h)],
    centre: alpha(Math.floor(info.width / 2), Math.floor(info.height / 2)),
  };
}

const ROUNDED = [
  'desktop/build/icon.png',
  'desktop/build/icon-mac.png',
  ...[16, 24, 32, 48, 64, 128, 256, 512].map((n) => `desktop/build/icons/${n}x${n}.png`),
  'assets/android-icon.png',
  'assets/favicon.png',
  'public/icons/icon-192.png',
  'public/icons/icon-512.png',
  'public/icons/favicon-32.png',
];
const SQUARE = ['assets/icon.png', 'public/icons/apple-touch-icon.png', 'public/icons/maskable-512.png'];

describe('app icons', () => {
  it.each(ROUNDED)('%s has rounded, transparent corners', async (file) => {
    const { corners, centre } = await pixels(file);
    expect(corners).toEqual([0, 0, 0, 0]);
    expect(centre).toBe(255);
  });

  it.each(SQUARE)('%s stays a full square (the system rounds it)', async (file) => {
    const { corners, centre } = await pixels(file);
    expect(corners).toEqual([255, 255, 255, 255]);
    expect(centre).toBe(255);
  });

  it('leaves room around the macOS icon for Apple’s grid', async () => {
    // The squircle body is 824 of 1024 px: the middle of each edge is outside it (shadow at most).
    const { data, info } = await sharp(join(ROOT, 'desktop/build/icon-mac.png')).ensureAlpha().raw().toBuffer({ resolveWithObject: true });
    const alpha = (x: number, y: number) => data[(y * info.width + x) * 4 + 3];
    for (const [x, y] of [[512, 40], [40, 512], [984, 512]]) expect(alpha(x, y)).toBeLessThan(40);
    expect(alpha(512, 140)).toBe(255);
  });
});
