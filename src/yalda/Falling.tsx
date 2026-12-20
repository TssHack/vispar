import { useEffect, useRef } from 'react';
import { Animated, Easing, StyleSheet, useWindowDimensions, View } from 'react-native';

import type { Particle } from './particles';
import { Pomegranate } from './Pomegranate';

const STEPS = [0, 0.25, 0.5, 0.75, 1];

function Piece({ kind, left, size, duration, start, sway, opacity, height, snow }: Particle & { height: number; snow: string }) {
  const fall = useRef(new Animated.Value(start)).current;
  useEffect(() => {
    const options = { easing: Easing.linear, useNativeDriver: true };
    let loop: Animated.CompositeAnimation | undefined;
    // Finish the first, partial fall, then repeat full ones.
    const first = Animated.timing(fall, { toValue: 1, duration: duration * (1 - start), ...options });
    first.start(({ finished }) => {
      if (!finished) return;
      fall.setValue(0);
      loop = Animated.loop(Animated.timing(fall, { toValue: 1, duration, ...options }));
      loop.start();
    });
    return () => {
      first.stop();
      loop?.stop();
    };
  }, [fall, duration, start]);
  const shape =
    kind === 'snow'
      ? { width: size, height: size, borderRadius: size, backgroundColor: snow }
      : kind === 'seed'
        ? { width: size, height: size * 1.3, borderRadius: size, borderTopLeftRadius: size * 0.3, backgroundColor: '#E8385C' }
        : null;
  return (
    <Animated.View
      style={[
        { position: 'absolute', top: 0, left: `${left * 100}%`, opacity },
        shape,
        {
          transform: [
            { translateY: fall.interpolate({ inputRange: [0, 1], outputRange: [-40, height + 40] }) },
            { translateX: fall.interpolate({ inputRange: STEPS, outputRange: [0, sway, 0, -sway, 0] }) },
            { rotate: kind === 'snow' ? '0deg' : fall.interpolate({ inputRange: [0, 1], outputRange: ['-30deg', kind === 'seed' ? '150deg' : '40deg'] }) },
          ],
        },
      ]}
    >
      {kind === 'pomegranate' ? <Pomegranate size={size} /> : null}
    </Animated.View>
  );
}

/**
 * Things drifting down over an area, without taking touches or focus. Runs on the native driver, so it
 * does not compete with scrolling. Leave it out when the viewer asked for less motion.
 */
export function Falling({ pieces, snow = '#FFFFFF' }: { pieces: Particle[]; snow?: string }) {
  const { height } = useWindowDimensions();
  return (
    <View pointerEvents="none" accessible={false} importantForAccessibility="no-hide-descendants" accessibilityElementsHidden style={[StyleSheet.absoluteFill, { overflow: 'hidden' }]}>
      {pieces.map((p, i) => (
        <Piece key={`${p.kind}-${i}`} {...p} height={height} snow={snow} />
      ))}
    </View>
  );
}
