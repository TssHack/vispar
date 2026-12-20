import { useId } from 'react';
import Svg, { Circle, Defs, Ellipse, G, LinearGradient, Path, RadialGradient, Stop } from 'react-native-svg';

/** Seeds inside the open pomegranate: centre and size. */
const ARILS: [number, number, number][] = [
  [62, 62, 6], [74, 58, 6], [86, 62, 5.5], [56, 74, 6], [68, 72, 6.5], [80, 73, 6.5], [92, 75, 5.5],
  [60, 86, 6], [73, 86, 6.5], [86, 87, 6], [67, 98, 5.5], [80, 99, 5.5],
];
const PIPS: [number, number][] = [[122, 106], [137, 108], [155, 107], [171, 106], [131, 119], [147, 122], [163, 119]];

/** An open pomegranate and a slice of watermelon, the two fruits of the Yalda table. */
export function YaldaArt({ width }: { width: number }) {
  // A gradient in a hidden copy of the screen cannot be referenced, so ids are unique per instance.
  const id = useId().replace(/[^a-zA-Z0-9]/g, '');
  return (
    <Svg width={width} height={(width * 160) / 200} viewBox="0 0 200 160" pointerEvents="none" aria-hidden>
      <Defs>
        <RadialGradient id={`skin${id}`} cx="58" cy="54" r="72" gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor="#FF7A7F" />
          <Stop offset="0.45" stopColor="#D42F50" />
          <Stop offset="1" stopColor="#7C1030" />
        </RadialGradient>
        <RadialGradient id={`aril${id}`} cx="0.35" cy="0.3" r="0.8">
          <Stop offset="0" stopColor="#FFB3BC" />
          <Stop offset="0.5" stopColor="#E8385C" />
          <Stop offset="1" stopColor="#9C0F35" />
        </RadialGradient>
        <LinearGradient id={`flesh${id}`} x1="0" y1="0" x2="0" y2="1">
          <Stop offset="0" stopColor="#FF6F78" />
          <Stop offset="1" stopColor="#DE2F4B" />
        </LinearGradient>
      </Defs>
      <Path d="M61 30 L54 10 L66 18 L73 5 L81 18 L93 11 L86 31 Z" fill="#A91C40" stroke="#7C1030" strokeWidth={1.5} strokeLinejoin="round" />
      <Circle cx="73" cy="78" r="52" fill={`url(#skin${id})`} />
      <Path d="M49 58 Q60 45 75 48 Q92 45 101 61 Q109 79 96 98 Q84 113 69 108 Q51 103 47 84 Q44 69 49 58 Z" fill="#FFE3CF" />
      <G>
        {ARILS.map(([x, y, r]) => (
          <Ellipse key={`${x}-${y}`} cx={x} cy={y} rx={r} ry={r * 1.12} fill={`url(#aril${id})`} />
        ))}
      </G>
      <G>
        <Path d="M96 96 A54 54 0 0 0 198 96 Z" fill="#1F6B3B" />
        <Path d="M101 96 A49 49 0 0 0 193 96 Z" fill="#DDF2C4" />
        <Path d="M106 96 A44 44 0 0 0 188 96 Z" fill={`url(#flesh${id})`} />
        {PIPS.map(([x, y]) => (
          <Ellipse key={`${x}-${y}`} cx={x} cy={y} rx={2} ry={3.2} fill="#2A0A12" />
        ))}
      </G>
    </Svg>
  );
}
