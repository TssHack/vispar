import { useEffect, useState } from 'react';
import { AppState, Platform } from 'react-native';

import { yaldaPhase, type YaldaPhase } from './date';

const PHASES: YaldaPhase[] = ['off', 'before', 'night', 'after'];

/** On web, `?yalda=night` (or `before`, `after`, `off`) pins the phase, like `?splash=` and `?tv=1`. */
const pinned = (() => {
  if (Platform.OS !== 'web' || typeof window === 'undefined') return undefined;
  const value = new URLSearchParams(window.location.search).get('yalda');
  return PHASES.find((p) => p === value);
})();

const current = () => pinned ?? yaldaPhase(new Date());

/** The phase now. Follows the clock while the app stays open, so the theme also leaves by itself. */
export function useYaldaPhase(): YaldaPhase {
  const [phase, setPhase] = useState(current);
  useEffect(() => {
    const update = () => setPhase(current());
    const timer = setInterval(update, 5 * 60_000);
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'active') update();
    });
    return () => {
      clearInterval(timer);
      sub.remove();
    };
  }, []);
  return phase;
}
