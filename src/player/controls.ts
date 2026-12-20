type BackState = { menu: boolean; controls: boolean; playing: boolean; ended: boolean; isTV: boolean };

/** What the Android Back key does before it leaves the player; null lets the screen close. */
export function backStep({ menu, controls, playing, ended, isTV }: BackState): 'close-menu' | 'hide-controls' | null {
  if (menu) return 'close-menu';
  // On a phone the controls appear with every touch, so Back would need a second press each time.
  return isTV && controls && playing && !ended ? 'hide-controls' : null;
}

type HideState = { playing: boolean; busy: boolean; isTV: boolean; screenReader: boolean };

/**
 * How long the controls stay after the last touch, in ms; null keeps them. A screen reader can only
 * reach what is on the screen, and the film itself has nothing to press, so they stay for it.
 */
export function hideDelay({ playing, busy, isTV, screenReader }: HideState): number | null {
  if (!playing || busy || screenReader) return null;
  return isTV ? 5500 : 3500;
}

const WAKE_EVERY_MS = 250;
const WAKE_DISTANCE = 4;

/**
 * Tells a hand on the mouse from everything else that looks like it. A browser also reports a move
 * when only the page under a resting pointer changes, as it does when the controls hide.
 */
export class MouseWake {
  private at: { x: number; y: number } | null = null;
  private last = 0;

  moved(pointer: string, x: number, y: number, now: number): boolean {
    if (pointer !== 'mouse') return false;
    const from = (this.at ??= { x, y });
    if (Math.hypot(x - from.x, y - from.y) < WAKE_DISTANCE || now - this.last < WAKE_EVERY_MS) return false;
    this.at = { x, y };
    this.last = now;
    return true;
  }
}

/** A viewer who reaches for the mouse to click moves it first. That click asks for the controls the move has just shown. */
export const isRevealClick = (shownAt: number, clickedAt: number) => clickedAt - shownAt < 1000;
