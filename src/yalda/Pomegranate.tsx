import { useId } from 'react';
import Svg, { Circle, Defs, Path, RadialGradient, Stop } from 'react-native-svg';

/** A small closed pomegranate, for hanging and falling. */
export function Pomegranate({ size }: { size: number }) {
  const id = useId().replace(/[^a-zA-Z0-9]/g, '');
  return (
    <Svg width={size} height={size * 1.16} viewBox="0 0 100 116" aria-hidden>
      <Defs>
        <RadialGradient id={`p${id}`} cx="36" cy="48" r="66" gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor="#FF8A8C" />
          <Stop offset="0.45" stopColor="#D42F50" />
          <Stop offset="1" stopColor="#7C1030" />
        </RadialGradient>
      </Defs>
      <Path d="M37 24 L29 3 L42 12 L50 0 L58 12 L71 3 L63 24 Z" fill="#A91C40" strokeLinejoin="round" />
      <Circle cx="50" cy="68" r="47" fill={`url(#p${id})`} />
      <Path d="M22 52 Q28 34 44 31" stroke="rgba(255,255,255,0.45)" strokeWidth={6} strokeLinecap="round" fill="none" />
    </Svg>
  );
}
