import { useCallback, useEffect, useRef } from 'react';

import { DRAG_THRESHOLD, decay, nextVelocity, swipeDirection } from '@/lib/drag';
import { settingsStore } from '@/settings/store';

/*
 * Mouse dragging for the web build (website, PWA, desktop app). A mouse can't swipe a horizontal
 * list the way a finger can, and most mice have no horizontal wheel, so without this a rail is only
 * scrollable with Shift+wheel or the keyboard.
 *
 * - Only the mouse is handled (`pointerType === 'mouse'`, left button); touch and pen keep the
 *   browser's own scrolling.
 * - A press that moves less than DRAG_THRESHOLD px stays a click, so cards still open.
 * - After a real drag the click the browser fires on release is swallowed (capture phase, once),
 *   so letting go over a card does not open it. react-native-web's Pressable fires onPress from
 *   that click.
 * - A quick drag glides to a stop, unless reduced motion is on (app setting or system).
 */

type Cleanup = () => void;

function scrollNode(instance: unknown): HTMLElement | null {
  if (!instance) return null;
  const i = instance as { getScrollableNode?: () => unknown };
  const node = typeof i.getScrollableNode === 'function' ? i.getScrollableNode() : instance;
  return node instanceof HTMLElement ? node : null;
}

function reducedMotion(): boolean {
  if (settingsStore.get().reduceMotion) return true;
  return typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/** Stops the click that the browser fires right after a drag ends. */
function swallowNextClick(node: HTMLElement) {
  const stop = (e: Event) => {
    e.preventDefault();
    e.stopPropagation();
  };
  node.addEventListener('click', stop, { capture: true, once: true });
  // If the release happened outside the node there is no click to eat; don't eat a later real one.
  setTimeout(() => node.removeEventListener('click', stop, { capture: true }), 0);
}

type DragHandlers = {
  /** May this press start a drag? */
  canStart?: () => boolean;
  onStart?: () => void;
  onMove: (dx: number, e: PointerEvent) => void;
  onEnd: (dx: number, velocity: number) => void;
};

function attachDrag(node: HTMLElement, h: DragHandlers): Cleanup {
  let startX = 0;
  let lastX = 0;
  let lastT = 0;
  let velocity = 0;
  let dragging = false;
  let savedCursor = '';
  let savedSelect = '';

  const end = (e: PointerEvent) => {
    window.removeEventListener('pointermove', move);
    window.removeEventListener('pointerup', end);
    window.removeEventListener('pointercancel', end);
    if (!dragging) return;
    dragging = false;
    node.style.cursor = savedCursor;
    document.body.style.userSelect = savedSelect;
    // A pointer that stopped before letting go shouldn't glide.
    if (e.timeStamp - lastT > 80) velocity = 0;
    swallowNextClick(node);
    h.onEnd(e.clientX - startX, velocity);
  };
  const move = (e: PointerEvent) => {
    const dx = e.clientX - startX;
    if (!dragging) {
      if (Math.abs(dx) < DRAG_THRESHOLD) return;
      dragging = true;
      savedCursor = node.style.cursor;
      savedSelect = document.body.style.userSelect;
      node.style.cursor = 'grabbing';
      document.body.style.userSelect = 'none';
      h.onStart?.();
    }
    velocity = nextVelocity(velocity, e.clientX - lastX, e.timeStamp - lastT);
    lastX = e.clientX;
    lastT = e.timeStamp;
    h.onMove(dx, e);
  };
  const down = (e: PointerEvent) => {
    if (e.pointerType !== 'mouse' || e.button !== 0) return;
    if (h.canStart && !h.canStart()) return;
    startX = lastX = e.clientX;
    lastT = e.timeStamp;
    velocity = 0;
    dragging = false;
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', end);
    window.addEventListener('pointercancel', end);
  };
  // Images and links inside cards would otherwise start the browser's own drag-and-drop.
  const noNativeDrag = (e: DragEvent) => e.preventDefault();

  node.addEventListener('pointerdown', down);
  node.addEventListener('dragstart', noNativeDrag);
  return () => {
    node.removeEventListener('pointerdown', down);
    node.removeEventListener('dragstart', noNativeDrag);
    window.removeEventListener('pointermove', move);
    window.removeEventListener('pointerup', end);
    window.removeEventListener('pointercancel', end);
  };
}

function useAttach(attach: (node: HTMLElement) => Cleanup, pick: (instance: unknown) => HTMLElement | null) {
  const cleanup = useRef<Cleanup | null>(null);
  const attachRef = useRef(attach);
  attachRef.current = attach;
  const ref = useCallback(
    (instance: unknown) => {
      cleanup.current?.();
      cleanup.current = null;
      const node = pick(instance);
      if (node) cleanup.current = attachRef.current(node);
    },
    [pick],
  );
  useEffect(() => () => cleanup.current?.(), []);
  return ref;
}

export function useDragScroll(): (instance: unknown) => void {
  return useAttach((node) => {
    let startLeft = 0;
    let frame = 0;
    const stopGlide = () => {
      if (frame) cancelAnimationFrame(frame);
      frame = 0;
    };
    const detach = attachDrag(node, {
      canStart: () => node.scrollWidth > node.clientWidth,
      onStart: () => {
        stopGlide();
        startLeft = node.scrollLeft;
      },
      // The content follows the pointer; this holds in both LTR and RTL, where scrollLeft runs negative.
      onMove: (dx) => {
        node.scrollLeft = startLeft - dx;
      },
      onEnd: (_dx, v) => {
        if (!v || reducedMotion()) return;
        let speed = v;
        let t = performance.now();
        const step = (now: number) => {
          const dt = Math.min(48, now - t);
          t = now;
          const before = node.scrollLeft;
          node.scrollLeft = before - speed * dt;
          speed = decay(speed, dt);
          // Stop at either end instead of pushing against it.
          frame = speed && node.scrollLeft !== before ? requestAnimationFrame(step) : 0;
        };
        frame = requestAnimationFrame(step);
      },
    });
    // Grabbing the list again (or wheeling it) stops the glide where it is.
    node.addEventListener('wheel', stopGlide, { passive: true });
    return () => {
      stopGlide();
      node.removeEventListener('wheel', stopGlide);
      detach();
    };
  }, scrollNode);
}

export function useDragSwipe(onSwipe: (direction: 'next' | 'prev') => void): (instance: unknown) => void {
  const onSwipeRef = useRef(onSwipe);
  onSwipeRef.current = onSwipe;
  return useAttach(
    (node) =>
      attachDrag(node, {
        onMove: () => {},
        onEnd: (dx) => {
          const dir = swipeDirection(dx);
          if (dir) onSwipeRef.current(dir);
        },
      }),
    scrollNode,
  );
}
