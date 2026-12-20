import { useEffect, useRef, type ReactNode } from 'react';
import { Animated, Easing, Platform, type StyleProp, type ViewStyle } from 'react-native';

import { useReducedMotion } from '@/hooks/useReducedMotion';

/** Rocks its children like a pendulum, around their top or their foot. Still when motion is reduced. */
export function Swing({ children, degrees = 5, duration = 2600, from = 'top', style }: { children: ReactNode; degrees?: number; duration?: number; from?: 'top' | 'bottom'; style?: StyleProp<ViewStyle> }) {
  const still = useReducedMotion();
  const swing = useRef(new Animated.Value(0.5)).current;
  useEffect(() => {
    if (still) return swing.setValue(0.5);
    const to = (toValue: number) => Animated.timing(swing, { toValue, duration, easing: Easing.inOut(Easing.sin), useNativeDriver: Platform.OS !== 'web' });
    const loop = Animated.loop(Animated.sequence([to(1), to(0)]));
    loop.start();
    return () => loop.stop();
  }, [swing, duration, still]);
  return (
    <Animated.View style={[style, { transformOrigin: `${from} center`, transform: [{ rotate: swing.interpolate({ inputRange: [0, 1], outputRange: [`${-degrees}deg`, `${degrees}deg`] }) }] } as ViewStyle]}>
      {children}
    </Animated.View>
  );
}
