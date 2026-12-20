import { useEffect, useRef } from 'react';
import { Animated, Easing, Platform, View } from 'react-native';

import { Text } from '@/components/Text';
import { useTheme } from '@/theme/ThemeProvider';

import type { YaldaPhase } from './date';
import { SPLASH_HOPE, SPLASH_SIGNATURE, SPLASH_WISH } from './text';
import { useStill } from './useStill';

const native = Platform.OS !== 'web';
const SEEDS = 14;

/**
 * Pomegranate seeds that burst out of the mark and then turn slowly around it, like an opened
 * pomegranate. Sized for the start screen's 150-point mark.
 */
export function SeedBurst({ size = 150, delay = 900 }: { size?: number; delay?: number }) {
  const still = useStill();
  const open = useRef(new Animated.Value(still ? 1 : 0)).current;
  const turn = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    if (still) {
      open.setValue(1);
      return;
    }
    const burst = Animated.sequence([
      Animated.delay(delay),
      Animated.spring(open, { toValue: 1, friction: 6, tension: 60, useNativeDriver: native }),
    ]);
    const spin = Animated.loop(Animated.timing(turn, { toValue: 1, duration: 24_000, easing: Easing.linear, useNativeDriver: native }));
    burst.start();
    spin.start();
    return () => {
      burst.stop();
      spin.stop();
    };
  }, [still, delay, open, turn]);

  const radius = size * 0.5;
  const rotate = turn.interpolate({ inputRange: [0, 1], outputRange: ['0deg', '360deg'] });
  return (
    <Animated.View pointerEvents="none" aria-hidden style={{ position: 'absolute', width: size, height: size, transform: [{ rotate }] }}>
      {Array.from({ length: SEEDS }, (_, i) => {
        const angle = (i / SEEDS) * Math.PI * 2;
        const far = radius * (i % 2 ? 0.86 : 1);
        const x = open.interpolate({ inputRange: [0, 1], outputRange: [0, Math.cos(angle) * far] });
        const y = open.interpolate({ inputRange: [0, 1], outputRange: [0, Math.sin(angle) * far] });
        const seed = i % 3 === 0 ? 9 : 7;
        return (
          <Animated.View
            key={i}
            style={{
              position: 'absolute',
              left: size / 2 - seed / 2,
              top: size / 2 - seed * 0.65,
              width: seed,
              height: seed * 1.3,
              borderRadius: seed,
              backgroundColor: i % 4 === 0 ? '#F2546F' : '#C81E45',
              opacity: open,
              transform: [{ translateX: x }, { translateY: y }, { rotate: `${(angle * 180) / Math.PI + 90}deg` }, { scale: open }],
            }}
          >
            <View style={{ position: 'absolute', top: 1.5, left: 1.5, width: seed / 3, height: seed / 3, borderRadius: seed, backgroundColor: 'rgba(255,255,255,0.7)' }} />
          </Animated.View>
        );
      })}
    </Animated.View>
  );
}

/** The signed Yalda greeting: the wish, the hope and the name rise in turn, then a line draws under the name. */
export function SplashGreeting({ phase, delay = 1500 }: { phase: Exclude<YaldaPhase, 'off'>; delay?: number }) {
  const { colors } = useTheme();
  const still = useStill();
  const parts = useRef([0, 1, 2, 3].map(() => new Animated.Value(still ? 1 : 0))).current;

  useEffect(() => {
    if (still) {
      parts.forEach((p) => p.setValue(1));
      return;
    }
    const show = Animated.sequence([
      Animated.delay(delay),
      Animated.stagger(
        420,
        parts.map((p) => Animated.timing(p, { toValue: 1, duration: 700, easing: Easing.out(Easing.cubic), useNativeDriver: native })),
      ),
    ]);
    show.start();
    return () => show.stop();
  }, [still, delay, parts]);

  const rise = (p: Animated.Value) => ({ opacity: p, transform: [{ translateY: p.interpolate({ inputRange: [0, 1], outputRange: [14, 0] }) }] });
  const wish = SPLASH_WISH[phase];
  return (
    <View
      accessible
      accessibilityLabel={`${wish}. ${SPLASH_HOPE} ${SPLASH_SIGNATURE}`}
      style={{
        alignSelf: 'stretch',
        alignItems: 'center',
        gap: 8,
        marginTop: 18,
        paddingVertical: 16,
        paddingHorizontal: 18,
        borderRadius: 20,
        backgroundColor: colors.surface,
        borderWidth: 1,
        borderColor: colors.line,
      }}
    >
      <Animated.View style={rise(parts[0]!)}>
        <Text size={16} weight={800} color="accentText" align="center">
          {wish}
        </Text>
      </Animated.View>
      <Animated.View style={rise(parts[1]!)}>
        <Text size={13} color="text2" align="center" line={1.9}>
          {SPLASH_HOPE}
        </Text>
      </Animated.View>
      <Animated.View style={[{ alignItems: 'center', marginTop: 2 }, rise(parts[2]!)]}>
        <Text size={14} weight={700} align="center">
          {SPLASH_SIGNATURE}
        </Text>
        <Animated.View style={{ marginTop: 4, width: 88, height: 2, borderRadius: 1, backgroundColor: '#E8385C', opacity: parts[3], transform: [{ scaleX: parts[3]! }] }} />
      </Animated.View>
    </View>
  );
}
