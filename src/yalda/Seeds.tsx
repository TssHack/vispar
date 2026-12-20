import { useEffect, useRef } from 'react';
import { Animated, Easing, Platform, StyleSheet, useWindowDimensions, View } from 'react-native';

const COUNT = Platform.isTV ? 8 : 14;
/** Fixed, spread-out values: the fall looks irregular and is the same on every launch. */
const SEEDS = Array.from({ length: COUNT }, (_, i) => ({
  left: ((i * 37 + 9) % 100) / 100,
  size: 7 + ((i * 5) % 6),
  duration: 5200 + ((i * 731) % 3600),
  start: ((i * 43) % 100) / 100,
}));

function Seed({ left, size, duration, start, height }: (typeof SEEDS)[number] & { height: number }) {
  const fall = useRef(new Animated.Value(start)).current;
  useEffect(() => {
    const options = { easing: Easing.linear, useNativeDriver: Platform.OS !== 'web' };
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
  return (
    <Animated.View
      style={{
        position: 'absolute',
        left: `${left * 100}%`,
        width: size,
        height: size * 1.3,
        borderRadius: size,
        borderTopLeftRadius: size * 0.3,
        backgroundColor: '#E8385C',
        opacity: 0.5,
        transform: [{ translateY: fall.interpolate({ inputRange: [0, 1], outputRange: [-30, height + 30] }) }, { rotate: '28deg' }],
      }}
    />
  );
}

/** Pomegranate seeds drifting down behind the splash. The caller leaves them out for reduced motion. */
export function Seeds() {
  const { height } = useWindowDimensions();
  return (
    <View pointerEvents="none" style={[StyleSheet.absoluteFill, { overflow: 'hidden' }]}>
      {SEEDS.map((s, i) => (
        <Seed key={i} {...s} height={height} />
      ))}
    </View>
  );
}
