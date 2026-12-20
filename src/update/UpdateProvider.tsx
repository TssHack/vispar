import AsyncStorage from '@react-native-async-storage/async-storage';
import * as Application from 'expo-application';
import Constants from 'expo-constants';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { AppState, Platform } from 'react-native';

import { api } from '@/api/client';
import type { GithubRelease } from '@/api/types';
import { repoUrl } from '@/config';
import { openLink } from '@/lib/openLink';

import type { CheckStatus } from './boot';
import { readLinuxPackage, type LinuxPackage } from './linuxPackage';
import * as Updates from './ota';
import { releaseTarget } from './target';
import { findUpdate, pickAsset } from './version';

export type { CheckStatus } from './boot';

const LAST_CHECK = 'vispar.update.lastCheck';
const SKIPPED = 'vispar.update.skipped';
const AUTO_INTERVAL = 12 * 60 * 60 * 1000;

export type CheckOptions = {
  silent?: boolean;
  /** Allow checking GitHub releases even on plain web (fallback when the content server is unreachable). */
  allowWeb?: boolean;
  /** Do not open UpdateSheet immediately; lets the boot splash open it after its intro finishes. */
  deferOpen?: boolean;
  /** Override fetch timeout for the GitHub Releases request. */
  timeoutMs?: number;
};

type UpdateContextValue = {
  currentVersion: string;
  /** This build can check GitHub releases and install from them (Android, iOS and desktop). */
  supported: boolean;
  /** This build can pull Expo over-the-air JS updates. */
  otaSupported: boolean;
  status: CheckStatus;
  /** Newer GitHub release (a new installer or access fix). */
  release: GithubRelease | null;
  /** An over-the-air JS update was downloaded and applies on restart. */
  otaReady: boolean;
  /** The release sheet is open. */
  sheetOpen: boolean;
  /** Tag name the user asked to skip while online (still surfaced if the content server is unreachable). */
  skippedVersion: string | null;
  /** Tag name the user dismissed during this session (still accessible via the BootScreen button). */
  dismissedVersion: string | null;
  lastCheckedAt: number | null;
  /** Linux desktop only: how this copy was installed (null when unknown or not Linux). */
  linuxPackage: LinuxPackage | null;
  checkNow: (opts?: CheckOptions) => Promise<void>;
  openSheet: () => void;
  install: () => void;
  dismiss: () => void;
  skipThisVersion: () => void;
  applyOta: () => void;
};

const Ctx = createContext<UpdateContextValue | null>(null);

export const currentVersion = Application.nativeApplicationVersion ?? Constants.expoConfig?.version ?? '0.0.0';

const target = releaseTarget();
/** Android, iOS and the desktop apps update from GitHub releases; the web build is normally always the latest deploy. */
const releaseChecksSupported = target !== null;
const otaSupported = Platform.OS !== 'web' && Updates.isEnabled && !__DEV__;

export function UpdateProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<CheckStatus>('idle');
  const [release, setRelease] = useState<GithubRelease | null>(null);
  const [sheetOpen, setSheetOpen] = useState(false);
  const [otaReady, setOtaReady] = useState(false);
  const [skippedVersion, setSkippedVersion] = useState<string | null>(null);
  const [dismissedVersion, setDismissedVersion] = useState<string | null>(null);
  const [lastCheckedAt, setLastCheckedAt] = useState<number | null>(null);
  const [linuxPackage, setLinuxPackage] = useState<LinuxPackage | null>(null);
  const inflight = useRef<Promise<void> | null>(null);
  const wantOpenRef = useRef(false);

  // The desktop shell knows whether it is an AppImage or a deb/rpm/pacman install.
  useEffect(() => {
    if (target !== 'linux') return;
    let alive = true;
    readLinuxPackage().then((kind) => {
      if (alive) setLinuxPackage(kind);
    });
    return () => {
      alive = false;
    };
  }, []);

  const checkOta = useCallback(async () => {
    if (!otaSupported) return;
    try {
      const res = await Updates.checkForUpdateAsync();
      if (res.isAvailable) {
        const fetched = await Updates.fetchUpdateAsync();
        if (fetched.isNew) setOtaReady(true);
      }
    } catch {
      // OTA failures are non-fatal; the GitHub check still runs.
    }
  }, []);

  const checkNow = useCallback(
    async ({ silent = false, allowWeb = false, deferOpen = false, timeoutMs }: CheckOptions = {}) => {
      if (!silent && !deferOpen) wantOpenRef.current = true;
      if (inflight.current) return inflight.current;

      const canCheckReleases = releaseChecksSupported || allowWeb;
      const run = (async () => {
        setStatus('checking');
        try {
          // Run OTA and GitHub release checks in parallel so a stalled OTA check never delays the release check.
          const [, releasesResult] = await Promise.allSettled([
            checkOta(),
            canCheckReleases ? api.releases(timeoutMs ? { timeoutMs } : undefined) : Promise.resolve(null),
          ]);
          if (!canCheckReleases) {
            setStatus('upToDate');
            return;
          }
          if (releasesResult.status === 'rejected' || !releasesResult.value) {
            setStatus('error');
            return;
          }
          const next = findUpdate(releasesResult.value, currentVersion);
          const now = Date.now();
          setLastCheckedAt(now);
          AsyncStorage.setItem(LAST_CHECK, String(now)).catch(() => {});
          if (!next) {
            setRelease(null);
            setStatus('upToDate');
            return;
          }
          const skipped = await AsyncStorage.getItem(SKIPPED).catch(() => null);
          setSkippedVersion(skipped);
          setRelease(next);
          setStatus('available');
          // A manual check always shows the sheet; a deferred splash check lets Shell open it after the intro.
          if (wantOpenRef.current || (!deferOpen && (!silent || skipped !== next.tagName))) {
            setSheetOpen(true);
          }
        } catch {
          setStatus('error');
        } finally {
          inflight.current = null;
          wantOpenRef.current = false;
        }
      })();

      inflight.current = run;
      return run;
    },
    [checkOta],
  );

  // Load saved metadata on mount; Shell triggers the launch check from the splash as soon as internet is verified.
  // Returning to the foreground later re-checks at most every 12h.
  useEffect(() => {
    let alive = true;
    Promise.all([
      AsyncStorage.getItem(LAST_CHECK).catch(() => null),
      AsyncStorage.getItem(SKIPPED).catch(() => null),
    ]).then(([lastRaw, skipped]) => {
      if (!alive) return;
      const last = Number(lastRaw ?? 0);
      if (last) setLastCheckedAt(last);
      if (skipped) setSkippedVersion(skipped);
    });

    const sub = AppState.addEventListener('change', (s) => {
      if (s !== 'active') return;
      void (async () => {
        const last = Number((await AsyncStorage.getItem(LAST_CHECK).catch(() => null)) ?? 0);
        if (last && alive) setLastCheckedAt(last);
        if (Date.now() - last > AUTO_INTERVAL) void checkNow({ silent: true });
        else void checkOta();
      })();
    });
    return () => {
      alive = false;
      sub.remove();
    };
  }, [checkNow, checkOta]);

  const openSheet = useCallback(() => {
    setSheetOpen(true);
  }, []);

  const dismiss = useCallback(() => {
    setSheetOpen(false);
    if (release) setDismissedVersion(release.tagName);
  }, [release]);

  const skipThisVersion = useCallback(() => {
    if (release) {
      setSkippedVersion(release.tagName);
      setDismissedVersion(release.tagName);
      AsyncStorage.setItem(SKIPPED, release.tagName).catch(() => {});
    }
    setSheetOpen(false);
  }, [release]);

  const install = useCallback(() => {
    const asset = release && target ? pickAsset(release, target, { tv: Platform.isTV, linuxPackage }) : null;
    const url = asset?.url ?? release?.htmlUrl ?? `${repoUrl}/releases/latest`;
    // The sheet is a window of its own on phones and TV: the message would be behind it.
    void openLink(url).then((opened) => {
      if (!opened) setSheetOpen(false);
    });
  }, [release, linuxPackage]);

  const value = useMemo<UpdateContextValue>(
    () => ({
      currentVersion,
      supported: releaseChecksSupported,
      otaSupported,
      status,
      release,
      otaReady,
      sheetOpen,
      skippedVersion,
      dismissedVersion,
      lastCheckedAt,
      linuxPackage,
      checkNow,
      openSheet,
      install,
      dismiss,
      skipThisVersion,
      applyOta: () => {
        Updates.reloadAsync().catch(() => {});
      },
    }),
    [status, release, otaReady, sheetOpen, skippedVersion, dismissedVersion, lastCheckedAt, linuxPackage, checkNow, openSheet, install, dismiss, skipThisVersion],
  );

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

export function useUpdates() {
  const ctx = useContext(Ctx);
  if (!ctx) throw new Error('useUpdates must be used inside UpdateProvider');
  return ctx;
}
