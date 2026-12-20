import { useRef } from 'react';

export type FocusClaim = {
  /** True while the item at `index` should ask for focus: at first the first item, until anything in the group was focused. */
  prefer: (index: number) => boolean;
  /** Call when any item in the group gains focus. */
  claim: () => void;
  /** The item at `index` asks next, once, when it appears: for when the focused view is about to go away. */
  handTo: (index: number) => void;
};

/**
 * One-shot initial focus for a list on Android TV.
 *
 * `hasTVPreferredFocus` asks for focus whenever the view mounts. A virtualised list unmounts its
 * first item when it scrolls far away and mounts it again on the way back, so a plain
 * `hasTVPreferredFocus={index === 0}` pulls focus to the top of the list in the middle of
 * scrolling. With a claim, the first item asks only until the group has been focused once.
 */
export function createFocusClaim(enabled: boolean): FocusClaim {
  let next: number | null = 0;
  return {
    prefer: (index) => enabled && index === next,
    claim: () => {
      next = null;
    },
    handTo: (index) => {
      next = index;
    },
  };
}

/** `createFocusClaim` kept for the lifetime of the component. */
export function useFocusClaim(enabled: boolean): FocusClaim {
  const ref = useRef<{ enabled: boolean; claim: FocusClaim } | null>(null);
  if (!ref.current || ref.current.enabled !== enabled) ref.current = { enabled, claim: createFocusClaim(enabled) };
  return ref.current.claim;
}
