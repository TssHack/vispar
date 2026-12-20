import type { Palette, ThemeName } from '@/theme/tokens';

/** Pomegranate colours laid over the viewer's own light or dark theme. */
const YALDA: Record<ThemeName, Partial<Palette>> = {
  dark: {
    bg: '#10050B',
    surface: '#1C0A14',
    surface2: '#2A111D',
    text2: '#D8C6CE',
    muted: '#A78F9A',
    accent: '#D42F50',
    onAccent: '#FFF6F2',
    accentText: '#FF8A9E',
    accentSoft: 'rgba(224,60,92,0.22)',
    navBar: 'rgba(18,6,12,0.94)',
    chipActiveText: '#10050B',
  },
  light: {
    bg: '#FBF4F1',
    surface2: '#F5E5E1',
    muted: '#6F5C65',
    accent: '#C4264A',
    onAccent: '#FFF6F2',
    accentText: '#A8163A',
    accentSoft: 'rgba(196,38,74,0.14)',
    navBar: 'rgba(255,251,249,0.94)',
    chipActiveText: '#FBF4F1',
  },
};

export const withYalda = (base: Palette, theme: ThemeName): Palette => ({ ...base, ...YALDA[theme] });
