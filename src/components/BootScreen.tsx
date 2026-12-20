import { useEffect, useRef } from 'react';
import { ActivityIndicator, Animated, Easing, Platform, ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Circle, Defs, Path, RadialGradient, Stop } from 'react-native-svg';

import { repoUrl } from '@/config';
import { useReducedMotion } from '@/hooks/useReducedMotion';
import { faVersion } from '@/lib/format';
import { openLink } from '@/lib/openLink';
import { usePhase, type NetStatus } from '@/net/connectivity';
import { useTheme } from '@/theme/ThemeProvider';
import { alertBar } from '@/theme/tokens';
import { getBootSteps, type BootStepState } from '@/update/boot';
import { useUpdates } from '@/update/UpdateProvider';
import { Falling } from '@/yalda/Falling';
import { SeedBurst, SplashGreeting } from '@/yalda/Greeting';
import { Ornaments } from '@/yalda/Ornaments';
import { particles } from '@/yalda/particles';
import { useStill } from '@/yalda/useStill';
import { GREETING } from '@/yalda/text';

import { Button } from './Button';
import { Focusable } from './Focusable';
import { Icon } from './Icon';
import { Text } from './Text';

const native = Platform.OS !== 'web';
const YALDA_SKY = [...particles('snow', Platform.isTV ? 10 : 20), ...particles('seed', Platform.isTV ? 5 : 9), ...particles('pomegranate', 3)];
const AnimatedPath = Animated.createAnimatedComponent(Path);
const V_LENGTH = 106;

const ERR: Record<'offline' | 'server', { title: string; body: string; tips: string[] }> = {
  offline: {
    title: 'اینترنت وصل نیست',
    body: 'اتصال دستگاهتان را بررسی کنید. تا وصل شدن، خودکار دوباره تلاش می‌کنیم.',
    tips: ['Wi‑Fi یا داده‌ی همراه را روشن کنید', 'اگر VPN دارید، قطع و وصلش کنید'],
  },
  server: {
    title: 'سرور در دسترس نیست',
    body: 'اینترنت وصل است اما به سرور محتوا نرسیدیم. ممکن است آدرس سرور تغییر کرده یا فیلتر شده باشد.',
    tips: ['در صورت انتشار نسخه‌ی جدید، همین‌جا به شما اطلاع داده می‌شود', 'چند ثانیه صبر و دوباره تلاش کنید', 'کتابخانه‌ی شما بدون اینترنت هم باز می‌شود'],
  },
};

/** Soft amber glow painted with an SVG radial gradient (no blur filter needed, so it is cheap on TV). */
function Glow({ size, color, opacity }: { size: number; color: string; opacity: number }) {
  return (
    <Svg width={size} height={size} viewBox="0 0 100 100" pointerEvents="none">
      <Defs>
        <RadialGradient id="glow" cx="50" cy="50" r="50" gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor={color} stopOpacity={opacity} />
          <Stop offset="1" stopColor={color} stopOpacity={0} />
        </RadialGradient>
      </Defs>
      <Circle cx="50" cy="50" r="50" fill="url(#glow)" />
    </Svg>
  );
}

function StepRow({ label, state, highlight }: { label: string; state: BootStepState; highlight?: boolean }) {
  const { colors } = useTheme();
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8, opacity: state === 'wait' ? 0.4 : 1 }}>
      {state === 'warn' ? (
        <View style={{ width: 18, height: 18, alignItems: 'center', justifyContent: 'center' }}>
          <Icon name="alert" size={18} color="muted" strokeWidth={1.8} />
        </View>
      ) : (
        <View
          style={{
            width: 18,
            height: 18,
            borderRadius: 9,
            alignItems: 'center',
            justifyContent: 'center',
            backgroundColor: state === 'done' ? colors.accent : 'transparent',
            borderWidth: state === 'done' ? 0 : 2,
            borderColor: state === 'run' ? colors.accent : colors.lineStrong,
          }}
        >
          {state === 'done' ? <Icon name="check" size={12} color={colors.onAccent} strokeWidth={3} /> : null}
        </View>
      )}
      <Text
        size={13}
        weight={state === 'run' || highlight ? 700 : 500}
        color={highlight ? 'accentText' : state === 'wait' ? 'muted' : 'text2'}
      >
        {label}
      </Text>
    </View>
  );
}

/**
 * Splash with the connection and update test: the V strokes itself in, the play mark pops, the
 * name rises and steps (internet, update check, server) tick off. On failure it becomes an offline
 * / server-down page with update notifications (when available), Retry and "continue offline".
 */
export function BootScreen({ status, onRetry, onContinue }: { status: Exclude<NetStatus, 'online'>; onRetry: () => void; onContinue: () => void }) {
  const { colors, name, yalda } = useTheme();
  const insets = useSafeAreaInsets();
  const reduce = useReducedMotion();
  const still = useStill();
  const phase = usePhase();
  const up = useUpdates();
  const failed = status !== 'checking';
  const serverDown = status === 'server';
  const hasRelease = serverDown && up.status === 'available' && !!up.release;
  const hasOta = serverDown && up.otaReady;

  const draw = useRef(new Animated.Value(reduce ? 1 : 0)).current;
  const pop = useRef(new Animated.Value(reduce ? 1 : 0)).current;
  const rise = useRef(new Animated.Value(reduce ? 1 : 0)).current;
  const drift = useRef(new Animated.Value(0)).current;
  const sweep = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    if (reduce) return [draw, pop, rise].forEach((v) => v.setValue(1));
    Animated.sequence([
      Animated.timing(draw, { toValue: 1, duration: 650, easing: Easing.out(Easing.cubic), useNativeDriver: false }),
      Animated.spring(pop, { toValue: 1, friction: 5, tension: 120, useNativeDriver: native }),
      Animated.timing(rise, { toValue: 1, duration: 500, easing: Easing.out(Easing.cubic), useNativeDriver: native }),
    ]).start();
    const loops = [
      Animated.loop(Animated.sequence([Animated.timing(drift, { toValue: 1, duration: 6000, easing: Easing.inOut(Easing.sin), useNativeDriver: native }), Animated.timing(drift, { toValue: 0, duration: 6000, easing: Easing.inOut(Easing.sin), useNativeDriver: native })])),
      Animated.loop(Animated.timing(sweep, { toValue: 1, duration: 1500, easing: Easing.inOut(Easing.quad), useNativeDriver: native })),
    ];
    loops.forEach((l) => l.start());
    return () => loops.forEach((l) => l.stop());
  }, [draw, pop, rise, drift, sweep, reduce]);

  const dash = draw.interpolate({ inputRange: [0, 1], outputRange: [V_LENGTH, 0] });
  const gx = drift.interpolate({ inputRange: [0, 1], outputRange: [-40, 40] });
  const gy = drift.interpolate({ inputRange: [0, 1], outputRange: [20, -20] });
  const festive = yalda !== 'off';
  const tint = failed ? colors.danger : festive ? '#E8385C' : '#F2B544';
  const risen = { opacity: rise, transform: [{ translateY: rise.interpolate({ inputRange: [0, 1], outputRange: [16, 0] }) }] };
  const err = failed ? ERR[status as 'offline' | 'server'] : null;

  const showUpdateStep = up.supported || up.otaSupported || up.status === 'checking' || up.status === 'available';
  const steps = getBootSteps({
    phase,
    net: status,
    showUpdateStep,
    updateStatus: up.status,
    updateVersionLabel: up.release ? faVersion(up.release.tagName) : null,
  });

  return (
    <View
      accessibilityLiveRegion="polite"
      style={{ flex: 1, backgroundColor: colors.bg, overflow: 'hidden' }}
    >
      {/* Ambient light */}
      <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, { alignItems: 'center', justifyContent: 'center', transform: [{ translateX: gx }, { translateY: gy }] }]}>
        <View style={{ position: 'absolute', top: '8%', right: '-18%' }}>
          <Glow size={560} color={tint} opacity={0.22} />
        </View>
        <View style={{ position: 'absolute', bottom: '-12%', left: '-22%' }}>
          <Glow size={520} color={failed ? '#FF6B6B' : festive ? '#9C0F35' : '#DB8520'} opacity={0.16} />
        </View>
        <Glow size={380} color={tint} opacity={0.2} />
      </Animated.View>

      {festive && !failed ? (
        <>
          {still ? null : <Falling pieces={YALDA_SKY} snow={name === 'dark' ? '#F4F1FF' : '#A9B8D4'} />}
          <Ornaments />
        </>
      ) : null}

      <ScrollView
        style={{ flex: 1 }}
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{
          flexGrow: 1,
          alignItems: 'center',
          justifyContent: 'center',
          paddingHorizontal: 32,
          paddingTop: insets.top + 24,
          paddingBottom: insets.bottom + 56,
        }}
      >
        {/* Mark */}
        <View style={{ width: 150, height: 150, alignItems: 'center', justifyContent: 'center' }}>
          {failed ? (
            <Animated.View style={{ opacity: rise }}>
              <Icon name="wifiOff" size={96} color="danger" strokeWidth={1.5} />
            </Animated.View>
          ) : (
            <>
              {festive ? <SeedBurst /> : null}
              <Svg width={150} height={150} viewBox="0 0 100 100" style={{ position: 'absolute' }}>
                <Defs>
                  <RadialGradient id="vg" cx="50" cy="50" r="60" gradientUnits="userSpaceOnUse">
                    <Stop offset="0" stopColor="#FFE0A0" />
                    <Stop offset="0.55" stopColor="#F2B544" />
                    <Stop offset="1" stopColor="#DB8520" />
                  </RadialGradient>
                </Defs>
                <AnimatedPath d="M24 27 L50 73 L76 27" fill="none" stroke="url(#vg)" strokeWidth={11} strokeLinecap="round" strokeLinejoin="round" strokeDasharray={V_LENGTH} strokeDashoffset={dash} />
              </Svg>
              <Animated.View style={{ position: 'absolute', opacity: pop, transform: [{ scale: pop.interpolate({ inputRange: [0, 1], outputRange: [0.2, 1] }) }] }}>
                <Svg width={150} height={150} viewBox="0 0 100 100">
                  <Path d="M43.5 31 L43.5 47 L57 39 Z" fill="#F7F3EA" stroke="#F7F3EA" strokeWidth={3.2} strokeLinejoin="round" />
                </Svg>
              </Animated.View>
            </>
          )}
        </View>

        <Animated.View style={[{ alignItems: 'center', gap: 8, width: '100%', maxWidth: 440, marginTop: 6 }, risen]}>
          {failed && err ? (
            <>
              <Text size={24} weight={800} align="center" accessibilityRole="header">
                {err.title}
              </Text>
              <Text size={14} color="text2" align="center">
                {err.body}
              </Text>

              {hasRelease && up.release ? (
                <View
                  style={{
                    alignSelf: 'stretch',
                    marginTop: 10,
                    padding: 14,
                    borderRadius: 16,
                    backgroundColor: colors.surface,
                    borderWidth: 1.5,
                    borderColor: colors.accent,
                    gap: 6,
                  }}
                >
                  <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
                    <Icon name="download" size={18} color="accentText" />
                    <Text size={14} weight={800} color="accentText" style={{ flex: 1 }}>
                      نسخه‌ی جدید ویسپار ({faVersion(up.release.tagName)}) آماده است
                    </Text>
                  </View>
                  <Text size={12} color="text2" line={1.7}>
                    ممکن است آدرس سرور یا مشکل دسترسی در این نسخه برطرف شده باشد. تغییرات نسخه را ببینید و به‌روزرسانی کنید.
                  </Text>
                </View>
              ) : null}

              {hasOta ? (
                <View
                  style={{
                    alignSelf: 'stretch',
                    marginTop: 8,
                    padding: 14,
                    borderRadius: 16,
                    backgroundColor: colors.surface,
                    borderWidth: 1.5,
                    borderColor: colors.accent,
                    gap: 10,
                  }}
                >
                  <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
                    <Icon name="refresh" size={18} color="accentText" />
                    <Text size={13} weight={700} style={{ flex: 1 }}>
                      به‌روزرسانی دریافت شد. برای اعمال، برنامه را دوباره باز کنید.
                    </Text>
                  </View>
                  <Button label="اعمال به‌روزرسانی" icon="refresh" onPress={up.applyOta} />
                </View>
              ) : null}

              {serverDown && up.status === 'checking' ? (
                <View
                  style={{
                    flexDirection: 'row',
                    alignItems: 'center',
                    gap: 8,
                    marginTop: 10,
                    paddingHorizontal: 14,
                    paddingVertical: 10,
                    borderRadius: 14,
                    backgroundColor: colors.surface,
                    borderWidth: 1,
                    borderColor: colors.line,
                    alignSelf: 'stretch',
                  }}
                >
                  <ActivityIndicator size="small" color={colors.accent} />
                  <Text size={12} weight={600} color="text2" style={{ flex: 1 }}>
                    در حال بررسی نسخه‌ی جدید برای رفع مشکل دسترسی…
                  </Text>
                </View>
              ) : null}

              {serverDown && up.status === 'error' ? (
                <View
                  style={{
                    alignSelf: 'stretch',
                    marginTop: 10,
                    padding: 12,
                    borderRadius: 14,
                    backgroundColor: colors.surface,
                    borderWidth: 1,
                    borderColor: colors.line,
                    gap: 8,
                  }}
                >
                  <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
                    <Icon name="alert" size={16} color="muted" />
                    <Text size={12} color="text2" style={{ flex: 1 }}>
                      بررسی خودکار به‌روزرسانی ناموفق بود. می‌توانید آخرین نسخه را مستقیم از گیت‌هاب ببینید.
                    </Text>
                  </View>
                  <Button
                    label="مشاهده‌ی نسخه‌ها در گیت‌هاب"
                    icon="github"
                    variant="ghost"
                    onPress={() => void openLink(`${repoUrl}/releases/latest`)}
                  />
                </View>
              ) : null}

              {!hasRelease ? (
                <View style={{ gap: 6, marginTop: 10, alignSelf: 'stretch', padding: 14, borderRadius: 16, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.line }}>
                  {err.tips.map((t) => (
                    <View key={t} style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
                      <Icon name="info" size={14} color="muted" />
                      <Text size={12} color="text2" style={{ flex: 1 }}>
                        {t}
                      </Text>
                    </View>
                  ))}
                </View>
              ) : null}

              <View style={{ flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center', gap: 12, marginTop: 18 }}>
                {hasRelease ? (
                  <Button label="مشاهده و دریافت به‌روزرسانی" icon="download" size="lg" onPress={up.openSheet} hasTVPreferredFocus />
                ) : null}
                <Button
                  label="تلاش دوباره"
                  icon="refresh"
                  variant={hasRelease ? 'surface' : 'primary'}
                  size="lg"
                  onPress={onRetry}
                  hasTVPreferredFocus={!hasRelease}
                />
                <Button label="ادامه بدون اتصال" variant={hasRelease ? 'ghost' : 'surface'} size="lg" onPress={onContinue} />
              </View>
            </>
          ) : (
            <>
              <Text size={44} weight={800} align="center" line={1.2} accessibilityRole="header">
                ویسپار
              </Text>
              <Text size={festive ? 18 : 14} weight={festive ? 700 : 400} color={festive ? 'accentText' : 'text2'} align="center">
                {yalda === 'off' ? 'فیلم و سریال، هر جا و هر دستگاه' : GREETING[yalda].title}
              </Text>
              {yalda !== 'off' ? <SplashGreeting phase={yalda} /> : null}
              <View style={{ gap: 10, marginTop: 28 }}>
                {steps.map((step) => (
                  <StepRow key={step.id} label={step.label} state={step.state} highlight={step.highlight} />
                ))}
              </View>
              <View style={{ marginTop: 22, width: 160, height: 3, borderRadius: 2, backgroundColor: colors.line, overflow: 'hidden' }}>
                <Animated.View style={{ width: 64, height: 3, borderRadius: 2, backgroundColor: colors.accent, transform: [{ translateX: sweep.interpolate({ inputRange: [0, 1], outputRange: [-64, 160] }) }] }} />
              </View>
            </>
          )}
        </Animated.View>
      </ScrollView>

      <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: 0, right: 0, bottom: insets.bottom + 16, alignItems: 'center' }, { opacity: rise }]}>
        <Text size={11} color="muted" align="center">
          ehsanfazli.ir
        </Text>
      </Animated.View>
    </View>
  );
}

/**
 * Slim strip above the app when the connection drops after launch. It takes its own space: laid over the
 * page it covered the Back button and the buttons of the header.
 */
export function OfflineBanner({ status, onRetry }: { status: NetStatus; onRetry: () => void }) {
  const insets = useSafeAreaInsets();
  return (
    <View
      accessibilityRole="alert"
      style={{ paddingTop: insets.top + (Platform.isTV ? 12 : 4), paddingBottom: 4, paddingHorizontal: 16, backgroundColor: alertBar.bg, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 10 }}
    >
      <Icon name="wifiOff" size={16} color={alertBar.fg} />
      <Text size={13} weight={700} color={alertBar.fg}>
        {status === 'checking' ? 'در حال بررسی اتصال…' : status === 'server' ? 'سرور در دسترس نیست' : 'اینترنت قطع است'}
      </Text>
      <Focusable onPress={onRetry} accessibilityRole="button" accessibilityLabel="تلاش دوباره" ring={false}>
        {({ focused }) => (
          <View style={{ minHeight: 40, paddingHorizontal: 12, borderRadius: 12, justifyContent: 'center', backgroundColor: focused ? alertBar.fg : 'transparent' }}>
            <Text size={13} weight={800} color={focused ? alertBar.bg : alertBar.fg} style={{ textDecorationLine: 'underline' }}>
              تلاش دوباره
            </Text>
          </View>
        )}
      </Focusable>
    </View>
  );
}
