import { useSyncExternalStore } from 'react';
import { AccessibilityInfo, Platform } from 'react-native';

import { useSetting } from '@/settings/store';

/** What the device asks for. Browsers say so at once; phones and TVs answer shortly after launch. */
let system = Platform.OS === 'web' && typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
const listeners = new Set<() => void>();
const update = (on: boolean) => {
  if (on === system) return;
  system = on;
  listeners.forEach((l) => l());
};
// Asked while the app is loading, so the splash already knows. Follows a change made while it is open.
AccessibilityInfo.isReduceMotionEnabled().then(update, () => {});
AccessibilityInfo.addEventListener('reduceMotionChanged', update);

export const systemReducesMotion = () => system;
export const subscribeReducedMotion = (listener: () => void) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

/** Whether to leave animations out: the viewer asked for it here in the settings, or on the device. */
export function useReducedMotion(): boolean {
  const device = useSyncExternalStore(subscribeReducedMotion, systemReducesMotion, () => false);
  return useSetting('reduceMotion') || device;
}
