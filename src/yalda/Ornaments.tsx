import { View } from 'react-native';

import { useLayout } from '@/hooks/useLayout';

import { Pomegranate } from './Pomegranate';
import { Swing } from './Swing';

/** Strings of different lengths, as shares of the window's height, so the splash text stays clear. */
const HANGING = [
  { at: '10%', size: 34, string: 0.1, degrees: 6, duration: 2300 },
  { at: '25%', size: 26, string: 0.05, degrees: 8, duration: 1900 },
  { at: '72%', size: 28, string: 0.06, degrees: 7, duration: 2100 },
  { at: '86%', size: 38, string: 0.12, degrees: 5, duration: 2600 },
] as const;

/** Pomegranates hanging from the top edge of the splash and swinging gently. */
export function Ornaments() {
  const { height, isTV, isWide } = useLayout();
  const scale = isTV || isWide ? 1.35 : 1;
  return (
    <View pointerEvents="none" aria-hidden style={{ position: 'absolute', top: 0, left: 0, right: 0, height: '35%' }}>
      {HANGING.map(({ at, size, string, degrees, duration }) => (
        <Swing key={at} degrees={degrees} duration={duration} style={{ position: 'absolute', top: 0, left: at, alignItems: 'center' }}>
          <View style={{ width: 1.5, height: height * string, backgroundColor: 'rgba(212,47,80,0.55)' }} />
          <Pomegranate size={size * scale} />
        </Swing>
      ))}
    </View>
  );
}
