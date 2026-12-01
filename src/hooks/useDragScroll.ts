/**
 * Mouse drag for horizontal lists and the home slider. Touch screens already scroll and swipe
 * natively, so on Android, iOS and Android TV these hooks do nothing; the web build (website,
 * PWA and desktop app) uses useDragScroll.web.ts.
 */

/** Ref for a horizontal FlatList or ScrollView: drag it with the mouse to scroll. */
export function useDragScroll(): ((instance: unknown) => void) | undefined {
  return undefined;
}

/** Ref for a view: a mouse drag across it of at least `SWIPE_DISTANCE` px calls `onSwipe`. */
export function useDragSwipe(_onSwipe: (direction: 'next' | 'prev') => void): ((instance: unknown) => void) | undefined {
  return undefined;
}
