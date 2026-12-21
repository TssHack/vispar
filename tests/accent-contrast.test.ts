import { describe, expect, it } from 'vitest';

import { accents, palettes } from '@/theme/tokens';

const rgb = (hex: string) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
const channel = (c: number) => {
  const v = c / 255;
  return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
};
const luminance = ([r, g, b]: number[]) => 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
const contrast = (a: number[], b: number[]) => {
  const [x, y] = [luminance(a), luminance(b)].sort((p, q) => q - p);
  return (x + 0.05) / (y + 0.05);
};
/** `rgba(r,g,b,a)` drawn over an opaque colour. */
const over = (rgba: string, base: number[]) => {
  const [r, g, b, a] = rgba.match(/[\d.]+/g)!.map(Number);
  return [r, g, b].map((v, i) => Math.round(v * a + base[i] * (1 - a)));
};

describe('accent text in the light theme', () => {
  const { bg, surface, surface2 } = palettes.light;
  const surfaces = { bg, surface, surface2 };

  for (const [name, spec] of Object.entries(accents)) {
    it(`${name} keeps 4.5:1 on every surface and under its own tint`, () => {
      for (const [where, hex] of Object.entries(surfaces)) {
        const base = rgb(hex);
        expect(contrast(rgb(spec.textLight), base), `${name} on ${where}`).toBeGreaterThanOrEqual(4.5);
        expect(contrast(rgb(spec.textLight), over(spec.soft, base)), `${name} on tinted ${where}`).toBeGreaterThanOrEqual(4.5);
      }
    });
  }

  it('the default palette uses the amber shade', () => {
    expect(palettes.light.accentText).toBe(accents.amber.textLight);
  });
});
