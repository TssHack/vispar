import { describe, expect, it } from 'vitest';
import type { Poster } from '../src/api/types';
import { migrateSettings } from '../src/settings/store';
import { accents, palettes, withAccent, type ThemeName } from '../src/theme/tokens';
import { yaldaDay, yaldaPhase } from '../src/yalda/date';
import { familyPicks } from '../src/yalda/family';
import { drawVerse, VERSES } from '../src/yalda/hafez';
import { particles, snowCount } from '../src/yalda/particles';
import { withYalda } from '../src/yalda/theme';

const persian = new Intl.DateTimeFormat('en-u-ca-persian', { year: 'numeric', month: 'numeric', day: 'numeric', timeZone: 'UTC' });

describe('the date of Yalda', () => {
  it('is 30 Azar in every year of the cycle, as Intl counts it', () => {
    for (let year = 1965; year <= 2090; year++) {
      const parts = Object.fromEntries(persian.formatToParts(new Date(yaldaDay(year))).map((p) => [p.type, p.value]));
      expect([year, parts.month, parts.day]).toEqual([year, '9', '30']);
      expect(new Date(yaldaDay(year)).getUTCFullYear()).toBe(year);
    }
  });

  it.each([
    [new Date(2026, 11, 18, 23, 59), 'off'],
    [new Date(2026, 11, 19, 0, 0), 'before'],
    [new Date(2026, 11, 21, 14, 59), 'before'],
    [new Date(2026, 11, 21, 15, 0), 'night'],
    [new Date(2026, 11, 22, 4, 59), 'night'],
    [new Date(2026, 11, 22, 5, 0), 'after'],
    // The local evening of 1 Dey is already past the end west of Tehran: noon is before it everywhere.
    [new Date(2026, 11, 22, 12, 0), 'after'],
    [new Date(2026, 11, 23, 0, 0), 'off'],
    [new Date(2027, 0, 1), 'off'],
    // Shown this once: from 2 Dey 1405 in Tehran, never again.
    [new Date(2027, 11, 21, 20, 0), 'off'],
    [new Date(2028, 11, 20, 20, 0), 'off'],
  ])('%s is %s', (now, phase) => expect(yaldaPhase(now)).toBe(phase));
});

describe('Yalda colours', () => {
  const channel = (v: number) => (v / 255 <= 0.03928 ? v / 255 / 12.92 : ((v / 255 + 0.055) / 1.055) ** 2.4);
  const luminance = (hex: string) =>
    [1, 3, 5].map((i) => channel(parseInt(hex.slice(i, i + 2), 16))).reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i]!, 0);
  const contrast = (a: string, b: string) => {
    const [x, y] = [luminance(a), luminance(b)].sort((p, q) => q - p) as [number, number];
    return (x + 0.05) / (y + 0.05);
  };

  it.each(['dark', 'light'] as ThemeName[])('keeps text readable in the %s theme', (theme) => {
    const c = withYalda(withAccent(palettes[theme], theme, accents.teal), theme);
    for (const background of [c.bg, c.surface, c.surface2])
      for (const text of [c.text, c.text2, c.muted, c.accentText]) expect(contrast(text, background)).toBeGreaterThanOrEqual(4.5);
    expect(contrast(c.onAccent, c.accent)).toBeGreaterThanOrEqual(4.5);
    expect(contrast(c.chipActiveText, c.chipActiveBg)).toBeGreaterThanOrEqual(4.5);
    expect(contrast(c.accent, c.bg)).toBeGreaterThanOrEqual(3);
  });

  it('can be turned off, and stays on for settings saved by older versions', () => {
    expect(migrateSettings({ accent: 'teal' }).yaldaMood).toBe(true);
    expect(migrateSettings({ yaldaMood: false }).yaldaMood).toBe(false);
    expect(migrateSettings({ yaldaMood: 'no' }).yaldaMood).toBe(true);
  });
});

describe('the Hafez verse', () => {
  it('never repeats the one on screen and reaches every verse', () => {
    expect(new Set(VERSES.map((v) => v.ghazal)).size).toBe(VERSES.length);
    const drawn = new Set(VERSES.map((_, i) => drawVerse(null, i / VERSES.length)));
    expect(drawn.size).toBe(VERSES.length);
    for (const v of VERSES) for (const r of [0, 0.5, 0.999999, 1]) expect(drawVerse(v, r)).not.toBe(v);
  });
});

describe('family picks', () => {
  const poster = (id: number, ...titles: string[]) => ({ id, genres: titles.map((title, i) => ({ id: i, title })) }) as unknown as Poster;

  it('keeps animated and family titles and leaves out frightening ones', () => {
    const items = [poster(1, 'انیمیشن', 'کمدی'), poster(2, 'درام'), poster(3, 'خانوادگی'), poster(4, 'انیمیشن', 'ترسناک'), poster(5)];
    expect(familyPicks(items).map((p) => p.id)).toEqual([1, 3]);
    expect(familyPicks(items, 1)).toHaveLength(1);
  });
});

describe('falling snow and seeds', () => {
  it.each(['snow', 'seed', 'pomegranate'] as const)('spreads %s over the whole width, already under way', (kind) => {
    const all = particles(kind, 40);
    expect(particles(kind, 40)).toEqual(all);
    for (const p of all) {
      for (const share of [p.left, p.start]) {
        expect(share).toBeGreaterThanOrEqual(0);
        expect(share).toBeLessThan(1);
      }
      expect(p.duration).toBeGreaterThan(5000);
      expect(p.opacity).toBeLessThanOrEqual(1);
    }
    // No quarter of the screen is empty or crowded.
    for (let q = 0; q < 4; q++) {
      const inside = all.filter((p) => Math.floor(p.left * 4) === q).length;
      expect(inside).toBeGreaterThanOrEqual(8);
      expect(inside).toBeLessThanOrEqual(12);
    }
  });

  it('stays light on a TV and bounded on a large monitor', () => {
    expect(snowCount(960, true)).toBe(12);
    expect(snowCount(320, false)).toBe(16);
    expect(snowCount(5120, false)).toBe(44);
  });
});

describe('the end of Yalda in the app', () => {
  it('is midnight at the start of 2 Dey 1405 in Tehran, whatever the device time zone', async () => {
    const { YALDA_ENDS } = await import('../src/yalda/date');
    expect(new Date(YALDA_ENDS).toISOString()).toBe('2026-12-22T20:30:00.000Z');
    const parts = Object.fromEntries(
      new Intl.DateTimeFormat('en-u-ca-persian', { year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', hourCycle: 'h23', timeZone: 'Asia/Tehran' })
        .formatToParts(new Date(YALDA_ENDS))
        .map((p) => [p.type, p.value]),
    );
    expect([parts.year, parts.month, parts.day, parts.hour, parts.minute]).toEqual(['1405', '10', '2', '00', '00']);
    expect(yaldaPhase(new Date(YALDA_ENDS - 1))).not.toBe('off');
    expect(yaldaPhase(new Date(YALDA_ENDS))).toBe('off');
  });
});

describe('the signed greeting on the start screen', () => {
  it('wishes the people of Iran a happy Yalda in every phase, and is signed', async () => {
    const { SPLASH_WISH, SPLASH_HOPE, SPLASH_SIGNATURE } = await import('../src/yalda/text');
    for (const wish of Object.values(SPLASH_WISH)) expect(wish).toMatch(/یلدا بر همه‌ی مردم ایران مبارک$/);
    expect(SPLASH_HOPE).toMatch(/شادی و خوشبختی/);
    expect(SPLASH_SIGNATURE).toBe('احسان فضلی');
  });
});
