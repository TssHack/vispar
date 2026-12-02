import { QueryClient, QueryClientProvider, useQueryClient } from '@tanstack/react-query';
import { useFonts } from 'expo-font';
import { router, Stack } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useRef, useState } from 'react';
import { Platform, View } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { BootScreen, OfflineBanner } from '@/components/BootScreen';
import { CrashScreen } from '@/components/CrashScreen';
import { toast, ToastHost } from '@/components/Toast';
import { useBackShortcuts } from '@/hooks/useBackShortcuts';
import { startPersistLifecycle } from '@/lib/persistLifecycle';
import { onNotificationTap } from '@/notifications';
import { startContentWatcher } from '@/notifications/watcher';
import { InstallPrompt } from '@/pwa/InstallPrompt';
import { registerPwa } from '@/pwa/register';
import { checkConnection, startMonitor, useNetStatus } from '@/net/connectivity';
import { ExternalSheetHost } from '@/external/ExternalSheet';
import { fontFiles } from '@/theme/fonts';
import { ThemeProvider, useTheme } from '@/theme/ThemeProvider';
import { UpdateProvider } from '@/update/UpdateProvider';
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
/** …and, once it can be drawn (fonts loaded), for at least this long. */
const BOOT_MIN_VISIBLE_MS = 600;
registerPwa();
startPersistLifecycle();

function Shell() {
  const { colors, name, ready } = useTheme();
  const [fontsLoaded, fontError] = useFonts(fontFiles);
  const done = (fontsLoaded || !!fontError) && ready;
  const net = useNetStatus();
  const queries = useQueryClient();
  const [minShown, setMinShown] = useState(false);
  const [offlineOk, setOfflineOk] = useState(false);
  const wasDown = useRef(false);
  // Once the app has started (online once, or the user chose to continue offline) a later drop only
  // shows the banner: the full-screen boot page is for launch, and replacing the app loses the user's place.
  const booted = useRef(false);
  if ((net === 'online' && minShown) || offlineOk) booted.current = true;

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
    const wait = Math.max(BOOT_MIN_MS - (Date.now() - startedAt), BOOT_MIN_VISIBLE_MS);
    const t = setTimeout(() => setMinShown(true), wait);
    return () => clearTimeout(t);
  }, [done]);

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

  // `?splash=hold` / `?splash=offline` pin the splash for design review and screenshots.
  const hold = Platform.OS === 'web' && typeof window !== 'undefined' ? new URLSearchParams(window.location.search).get('splash') : null;
  const booting = !booted.current && (!minShown || net === 'checking');
  const shownNet = hold === 'offline' ? 'offline' : net;
  if (hold === 'hold' || hold === 'offline' || booting || (!booted.current && (net === 'offline' || net === 'server'))) {
    return (
      <View style={{ flex: 1, backgroundColor: colors.bg }}>
        <StatusBar style={name === 'dark' ? 'light' : 'dark'} />
        <BootScreen
          status={booting || hold === 'hold' ? 'checking' : (shownNet as 'offline' | 'server')}
          onRetry={() => void checkConnection()}
          onContinue={() => setOfflineOk(true)}
        />
      </View>
    );
  }

  return (
    <View
      style={{ flex: 1, backgroundColor: colors.bg }}
      {...(Platform.OS === 'web' ? ({ dir: 'rtl', lang: 'fa' } as object) : {})}
    >
      <StatusBar style={name === 'dark' ? 'light' : 'dark'} />
      <Stack
        screenOptions={{
          headerShown: false,
          contentStyle: { backgroundColor: colors.bg },
          animation: Platform.isTV ? 'fade' : 'default',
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
      <OfflineBanner status={net} onRetry={() => void checkConnection()} />
      <InstallPrompt />
      <UpdateSheet />
      <OtaBanner />
      <ExternalSheetHost />
      <ToastHost />
    </View>
  );
}

export default function RootLayout() {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } },
      }),
  );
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
