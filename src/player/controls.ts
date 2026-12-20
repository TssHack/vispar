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
