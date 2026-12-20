import { useIsFocused } from 'expo-router';
import { useMemo } from 'react';

import { useLayout } from '@/hooks/useLayout';
import { useReducedMotion } from '@/hooks/useReducedMotion';
import { useTheme } from '@/theme/ThemeProvider';

import { Falling } from './Falling';
import { particles, snowCount } from './particles';

/** Snow over the home screen on the Yalda days, only while that screen is the one being looked at. */
export function YaldaSnow() {
  const { yalda, name } = useTheme();
  const still = useReducedMotion();
  const focused = useIsFocused();
  const { width, isTV } = useLayout();
  const count = snowCount(width, isTV);
  const pieces = useMemo(() => [...particles('snow', count), ...particles('seed', isTV ? 2 : 4)], [count, isTV]);
  if (yalda === 'off' || still || !focused) return null;
  // White flakes cannot be seen on the light theme's paper.
  return <Falling pieces={pieces} snow={name === 'dark' ? '#F4F1FF' : '#A9B8D4'} />;
}
