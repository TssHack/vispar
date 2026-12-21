import { QueryClientProvider, useQueryClient } from '@tanstack/react-query';
import { useFonts } from 'expo-font';
import { router, Stack, usePathname } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useRef, useState } from 'react';
import { Platform, View } from 'react-native';
import { SafeAreaInsetsContext, SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';

import { createQueryClient } from '@/api/queryClient';
import { BootScreen, OfflineBanner } from '@/components/BootScreen';
import { CrashScreen } from '@/components/CrashScreen';
import { toast, ToastHost } from '@/components/Toast';
import { ExternalSheetHost } from '@/external/ExternalSheet';
import { useBackShortcuts } from '@/hooks/useBackShortcuts';
import { startPersistLifecycle } from '@/lib/persistLifecycle';
import { checkConnection, startMonitor, useCheckedAt, useNetStatus, usePhase } from '@/net/connectivity';
import { isCutOff } from '@/net/connectivity-rules';
import { onNotificationTap } from '@/notifications';
import { startContentWatcher } from '@/notifications/watcher';
import { InstallPrompt } from '@/pwa/InstallPrompt';
import { registerPwa } from '@/pwa/register';
import { fontFiles } from '@/theme/fonts';
import { ThemeProvider, useTheme } from '@/theme/ThemeProvider';
import {
  autoOpenKeyForBootUpdate,
  BOOT_UPDATE_FETCH_TIMEOUT_MS,
  BOOT_UPDATE_WAIT_MS,
  isBootWaitingForUpdate,
  shouldTriggerBootUpdateCheck,
} from '@/update/boot';
import { UpdateProvider, useUpdates } from '@/update/UpdateProvider';
import { getSettings } from '@/settings/store';
import { yaldaPhase } from '@/yalda/date';
import { OtaBanner, UpdateSheet } from '@/update/UpdateSheet';

/** Replaces the app when any route throws while rendering, instead of leaving a blank screen. */
export function ErrorBoundary({ error, retry }: { error: Error; retry: () => Promise<void> }) {
  return <CrashScreen error={error} retry={() => void retry()} />;
}

SplashScreen.preventAutoHideAsync().catch(() => {});
/** When the app started: the boot screen's minimum time counts from here, not from when fonts arrived. */
const startedAt = Date.now();
/** The boot screen shows for at least this long after launch (so it doesn't flash)… */
const BOOT_MIN_MS = 2000;
/** On the days of Yalda, long enough to read the greeting. */
const YALDA_BOOT_MIN_MS = 5200;
/** …and, once it can be drawn (fonts loaded), for at least this long. */
const BOOT_MIN_VISIBLE_MS = 600;
registerPwa();
startPersistLifecycle();

function Shell() {
  const pathname = usePathname();
  const { colors, name, ready } = useTheme();
  const [fontsLoaded, fontError] = useFonts(fontFiles);
  const done = (fontsLoaded || !!fontError) && ready;
  const net = useNetStatus();
  const phase = usePhase();
  const checkedAt = useCheckedAt();
  const up = useUpdates();
  const queries = useQueryClient();
  const [minShown, setMinShown] = useState(false);
  const [updateWaitDone, setUpdateWaitDone] = useState(false);
  const [offlineOk, setOfflineOk] = useState(false);
  const wasDown = useRef(false);
  const checkedUpdateOnBoot = useRef(false);
  const lastUpdateAttemptAt = useRef(0);
  const autoOpenedKey = useRef<string | null>(null);

  // `?splash=hold` / `?splash=offline` / `?splash=server` pin the splash for design review and screenshots.
  const hold = Platform.OS === 'web' && typeof window !== 'undefined' ? new URLSearchParams(window.location.search).get('splash') : null;
  const effectiveNet = hold === 'offline' ? 'offline' : hold === 'server' ? 'server' : net;
  const showUpdateStep = up.supported || up.otaSupported;

  // Once the app has started (online once, or the user chose to continue offline) a later drop only
  // shows the banner: the full-screen boot page is for launch, and replacing the app loses the user's place.
  const booted = useRef(false);
  const waitingForUpdate =
    !booted.current &&
    isBootWaitingForUpdate({
      net,
      showUpdateStep,
      updateStatus: up.status,
      waitTimedOut: updateWaitDone,
    });
  if ((net === 'online' && minShown && !waitingForUpdate) || offlineOk) booted.current = true;
  const cutOff = useRef(false);
  cutOff.current = isCutOff(cutOff.current, net);
  const insets = useSafeAreaInsets();

  // The connection check doesn't need the fonts: start it right away, in parallel with them.
  useEffect(() => {
    startMonitor();
    void checkConnection();
  }, []);

  useEffect(() => {
    if (!done) return;
    SplashScreen.hideAsync().catch(() => {});
    // Previously a flat 2 s from this point, added on top of however long the fonts took. On a slow
    // connection that was 2 s of extra waiting after everything was ready.
    const least = yaldaPhase(new Date()) !== 'off' && getSettings().yaldaMood ? YALDA_BOOT_MIN_MS : BOOT_MIN_MS;
    const wait = Math.max(least - (Date.now() - startedAt), BOOT_MIN_VISIBLE_MS);
    const tMin = setTimeout(() => setMinShown(true), wait);
    const cap = Math.max(BOOT_UPDATE_WAIT_MS - (Date.now() - startedAt), wait);
    const tCap = setTimeout(() => setUpdateWaitDone(true), cap);
    return () => {
      clearTimeout(tMin);
      clearTimeout(tCap);
    };
  }, [done]);

  // Run the update check from the splash as soon as internet is verified, in parallel with the
  // content-server probe, so an update announcing a new server domain still reaches blocked users.
  useEffect(() => {
    const now = Date.now();
    if (
      !shouldTriggerBootUpdateCheck({
        net: effectiveNet,
        phase,
        supported: up.supported,
        otaSupported: up.otaSupported,
        checkedThisBoot: checkedUpdateOnBoot.current,
        updateStatus: up.status,
        lastAttemptAt: lastUpdateAttemptAt.current,
        now,
      })
    ) {
      return;
    }
    checkedUpdateOnBoot.current = true;
    lastUpdateAttemptAt.current = now;
    void up.checkNow({
      silent: true,
      allowWeb: effectiveNet === 'server',
      deferOpen: true,
      timeoutMs: BOOT_UPDATE_FETCH_TIMEOUT_MS,
    });
    // `checkedAt`: while the server stays down, each new look at it is also the moment to retry a failed check.
  }, [effectiveNet, phase, checkedAt, up.supported, up.otaSupported, up.status, up.checkNow]);

  // Open UpdateSheet once the splash intro finishes (or immediately if the content server is down).
  useEffect(() => {
    const key = autoOpenKeyForBootUpdate({
      status: up.status,
      releaseTag: up.release?.tagName ?? null,
      skippedTag: up.skippedVersion,
      minShown,
      serverDown: effectiveNet === 'server',
      dismissedTag: up.dismissedVersion,
      lastAutoOpenedKey: autoOpenedKey.current,
    });
    if (!key) return;
    autoOpenedKey.current = key;
    up.openSheet();
  }, [up.status, up.release, up.skippedVersion, up.dismissedVersion, up.openSheet, minShown, effectiveNet]);

  useEffect(() => {
    if (net !== 'online') return;
    startContentWatcher();
  }, [net]);

  useEffect(() => onNotificationTap((url) => router.push(url as never)), []);
  useBackShortcuts();

  useEffect(() => {
    if (net === 'online' && wasDown.current) {
      wasDown.current = false;
      toast('اتصال برقرار شد', 'check');
      // Rows that failed while we were offline load again without a manual refresh.
      void queries.refetchQueries({ predicate: (q) => q.state.status === 'error' });
    } else if (net === 'offline' || net === 'server') wasDown.current = true;
  }, [net, queries]);

  if (!done) return null;

  const booting = !booted.current && (!minShown || net === 'checking' || waitingForUpdate);
  const showBoot =
    hold === 'hold' ||
    hold === 'offline' ||
    hold === 'server' ||
    booting ||
    (!booted.current && (net === 'offline' || net === 'server'));

  const banner = !showBoot && cutOff.current && pathname !== '/player';

  const retryBoot = () => {
    void checkConnection();
    if (effectiveNet !== 'offline') {
      checkedUpdateOnBoot.current = true;
      lastUpdateAttemptAt.current = Date.now();
      void up.checkNow({
        silent: true,
        allowWeb: effectiveNet === 'server',
        deferOpen: true,
        timeoutMs: BOOT_UPDATE_FETCH_TIMEOUT_MS,
      });
    }
  };

  const barStyle = name === 'dark' || banner ? 'light' : 'dark';

  return (
    <View
      style={{ flex: 1, backgroundColor: colors.bg }}
      {...(Platform.OS === 'web' ? ({ dir: 'rtl', lang: 'fa' } as object) : {})}
    >
      <StatusBar style={barStyle} />
      {showBoot ? (
        <BootScreen
          status={
            hold === 'offline' || hold === 'server'
              ? hold
              : booting || hold === 'hold'
                ? 'checking'
                : (effectiveNet as 'offline' | 'server')
          }
          onRetry={retryBoot}
          onContinue={() => setOfflineOk(true)}
        />
      ) : (
        <>
          {banner ? <OfflineBanner status={net} onRetry={() => void checkConnection()} /> : null}
          {/* Under the banner a page starts below the status bar already. */}
          <SafeAreaInsetsContext.Provider value={banner ? { ...insets, top: 0 } : insets}>
            <Stack
              screenOptions={{
                headerShown: false,
                contentStyle: { backgroundColor: colors.bg },
                animation: Platform.isTV ? 'fade' : 'default',
                // iOS asks the page on top, not the StatusBar above (#94).
                ...(Platform.OS === 'ios' ? { statusBarStyle: barStyle } : {}),
              }}
            >
              <Stack.Screen name="(tabs)" />
              <Stack.Screen name="movie/[id]" />
              <Stack.Screen name="series/[id]" />
              {/*
                iOS: not a native modal. Everything the app shows on top of a screen lives in this root view
                (the "play with…" sheet, toasts, the update sheet), and iOS cannot present a sheet while a
                modal is up, nor draw root views over it: the sheet only appeared after leaving the player,
                and the player's toasts never showed (#91). A plain full-screen push behaves the same for
                the user. Android and the web never made it a separate window anyway.
              */}
              <Stack.Screen
                name="player"
                options={{ animation: 'fade', presentation: Platform.OS === 'ios' ? 'card' : 'fullScreenModal', gestureEnabled: Platform.OS !== 'ios' }}
              />
            </Stack>
          </SafeAreaInsetsContext.Provider>
          <InstallPrompt />
          <ExternalSheetHost />
        </>
      )}
      <UpdateSheet />
      {!showBoot || effectiveNet !== 'server' ? <OtaBanner /> : null}
      <ToastHost />
    </View>
  );
}

export default function RootLayout() {
  const [client] = useState(createQueryClient);
  return (
    <SafeAreaProvider>
      <QueryClientProvider client={client}>
        <ThemeProvider>
          <UpdateProvider>
            <Shell />
          </UpdateProvider>
        </ThemeProvider>
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}
