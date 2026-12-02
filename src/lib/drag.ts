/** Pure parts of mouse dragging (src/hooks/useDragScroll.web.ts), kept here so they can be tested. */

/** Movement before a press becomes a drag; below it a click stays a click. */
export const DRAG_THRESHOLD = 6;
/** A slider drag shorter than this snaps back instead of changing the slide. */
export const SWIPE_DISTANCE = 60;
/** Per-millisecond decay of the glide after a quick drag (≈0.95 per 60 Hz frame). */
const FRICTION_PER_MS = 0.9968;
/** Below this speed (px/ms) the glide stops. */
export const MIN_SPEED = 0.02;

/** Pointer speed in px/ms, smoothed so a single jittery event doesn't decide the glide. */
export function nextVelocity(prev: number, dx: number, dt: number): number {
  if (dt <= 0) return prev;
  const v = dx / dt;
  return prev * 0.2 + v * 0.8;
}

/** Speed after `dt` ms of glide. */
export function decay(v: number, dt: number): number {
  const out = v * Math.pow(FRICTION_PER_MS, dt);
  return Math.abs(out) < MIN_SPEED ? 0 : out;
}

/**
 * Which slide a horizontal drag asks for, in the app's right-to-left layout: dragging to the left
 * brings in the next slide (the same as a touch swipe), dragging to the right the previous one.
 */
export function swipeDirection(dx: number): 'next' | 'prev' | null {
  if (dx <= -SWIPE_DISTANCE) return 'next';
  if (dx >= SWIPE_DISTANCE) return 'prev';
  return null;
}
