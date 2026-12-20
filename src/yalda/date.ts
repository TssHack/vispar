/**
 * Yalda is the last night of Azar: the evening of 30 Azar until the morning of 1 Dey.
 *
 * Computed here because the Persian calendar in `Intl` is not available on every platform the app runs on.
 */
export type YaldaPhase = 'off' | 'before' | 'night' | 'after';

const DAY = 86_400_000;
/** Midnight at the start of 2 Dey 1405 in Tehran. From then on the app shows nothing of Yalda, in any year. */
export const YALDA_ENDS = Date.UTC(2026, 11, 22, 20, 30);
/** 1 Farvardin 1405. */
const ANCHOR = { year: 1405, at: Date.UTC(2026, 2, 21) };
/** Days from 1 Farvardin to 30 Azar: six months of 31 days, then 89 days of autumn. */
const TO_YALDA = 6 * 31 + 3 * 30 - 1;

/** The 33-year cycle, which matches the official calendar from 1343 to 1472 (1964 to 2094). */
const isLeap = (year: number) => [1, 5, 9, 13, 17, 22, 26, 30].includes(year % 33);

/** 30 Azar in the given Gregorian year, as midnight UTC of that calendar day. */
export function yaldaDay(gregorianYear: number): number {
  const year = gregorianYear - 621;
  let at = ANCHOR.at;
  for (let y = ANCHOR.year; y < year; y++) at += (isLeap(y) ? 366 : 365) * DAY;
  for (let y = ANCHOR.year - 1; y >= year; y--) at -= (isLeap(y) ? 366 : 365) * DAY;
  return at + TO_YALDA * DAY;
}

/** Where `now` falls, by the device's own clock: 28 Azar until the end of 1 Dey. */
export function yaldaPhase(now: Date): YaldaPhase {
  if (now.getTime() >= YALDA_ENDS) return 'off';
  const today = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  const days = Math.round((today - yaldaDay(now.getFullYear())) / DAY);
  if (days < -2 || days > 1) return 'off';
  if (days < 0) return 'before';
  // The gathering starts in the afternoon and lasts past midnight.
  if (days === 0) return now.getHours() < 15 ? 'before' : 'night';
  return now.getHours() < 5 ? 'night' : 'after';
}
