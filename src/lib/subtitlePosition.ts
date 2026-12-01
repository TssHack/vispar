import { faNum } from '@/lib/format';

/**
 * How far above its usual place the subtitle sits, in percent of the player's height. 0 is the
 * usual place (just above the seek bar); each step raises it by a tenth of the screen, so it can
 * be moved clear of text burnt into the picture or a TV's overscan.
 */
export const SUBTITLE_LIFTS = [0, 10, 20, 30, 40] as const;
export type SubtitleLift = (typeof SUBTITLE_LIFTS)[number];

export function isSubtitleLift(v: unknown): v is SubtitleLift {
  return typeof v === 'number' && (SUBTITLE_LIFTS as readonly number[]).includes(v);
}

/** The next level up (`+1`) or down (`-1`), staying within the range. */
export function stepLift(current: SubtitleLift, dir: 1 | -1): SubtitleLift {
  const i = SUBTITLE_LIFTS.indexOf(current);
  const next = Math.min(SUBTITLE_LIFTS.length - 1, Math.max(0, (i < 0 ? 0 : i) + dir));
  return SUBTITLE_LIFTS[next];
}

export function liftLabel(v: SubtitleLift): string {
  return v === 0 ? 'پیش‌فرض' : `${faNum(v)}٪ بالاتر`;
}

/** Extra distance from the bottom, in px, for a player `height` px tall. */
export function liftPx(v: SubtitleLift, height: number): number {
  return Math.round((height * v) / 100);
}
