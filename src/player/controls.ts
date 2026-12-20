type BackState = { menu: boolean; controls: boolean; playing: boolean; ended: boolean; isTV: boolean };

/** What the Android Back key does before it leaves the player; null lets the screen close. */
export function backStep({ menu, controls, playing, ended, isTV }: BackState): 'close-menu' | 'hide-controls' | null {
  if (menu) return 'close-menu';
  // On a phone the controls appear with every touch, so Back would need a second press each time.
  return isTV && controls && playing && !ended ? 'hide-controls' : null;
}
