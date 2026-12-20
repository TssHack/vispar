import { useReducedMotion } from '@/hooks/useReducedMotion';
import { useScreenReader } from '@/hooks/useScreenReader';

/**
 * Whether the decorations should keep still. With a screen reader they say nothing, and Android reports
 * every one of their movements to it.
 */
export function useStill(): boolean {
  const reduced = useReducedMotion();
  const reader = useScreenReader();
  return reduced || reader;
}
