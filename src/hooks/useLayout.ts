import { Platform, useWindowDimensions } from 'react-native';

import { useSetting } from '@/settings/store';

/** On web, `?tv=1` previews the Android TV layout (for design review in a browser). */
const tvPreview =
  Platform.OS === 'web' && typeof window !== 'undefined' && new URLSearchParams(window.location.search).get('tv') === '1';

export type Breakpoint = 'phone' | 'tablet' | 'desktop' | 'tv';

const DENSITY = { compact: 0.84, normal: 1, large: 1.2 } as const;

export function useLayout() {
  const { width, height } = useWindowDimensions();
  const density = useSetting('density');
  const isTV = Platform.isTV || tvPreview;
  const isWeb = Platform.OS === 'web';
  const bp: Breakpoint = isTV ? 'tv' : width >= 900 ? 'desktop' : width >= 600 ? 'tablet' : 'phone';
  /** Desktop/large-tablet layout: top navigation, wider content. */
  const isWide = bp === 'desktop';
  const isTablet = bp === 'tablet';
  // Desktop sizes grow past 1600px so a full-screen window on a large or 4K monitor fills with bigger
  // cards instead of the same small ones spread thin (1440px and below keep their old sizes).
  const gutter = isTV ? 48 : isWide ? Math.round(Math.min(64, Math.max(20, width * 0.03))) : isTablet ? 24 : 16;
  const base = isTV ? 150 : isWide ? Math.round(Math.min(232, Math.max(172, width / 11))) : isTablet ? 140 : 118;
  const posterWidth = Math.round(base * DENSITY[density]);
  /** Width of wide "landscape" cards (continue watching, series rails). */
  const cardWidth = Math.round((isTV ? 300 : isWide ? Math.min(400, Math.max(300, width / 6.4)) : isTablet ? 260 : 232) * DENSITY[density]);
  /** Pages use the whole window: no centered column with empty bands beside it on wide screens. */
  const maxContent = width;
  return { width, height, bp, isTV, isWeb, isWide, isTablet, gutter, posterWidth, cardWidth, maxContent, landscape: width > height };
}
