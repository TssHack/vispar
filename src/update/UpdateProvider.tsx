import AsyncStorage from '@react-native-async-storage/async-storage';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { AppState, Platform } from 'react-native';

import { api } from '@/api/client';
import type { GithubRelease } from '@/api/types';
import { repoUrl } from '@/config';
import { openLink } from '@/lib/openLink';
import { offerUpdate, type ServerRelease } from '@/notices/feed';
import { lastFeed, readFeed, useFeed } from '@/notices/store';

import type { CheckStatus } from './boot';
import { currentVersion } from './current';
import { readLinuxPackage, type LinuxPackage } from './linuxPackage';
import * as Updates from './ota';
import { releaseTarget } from './target';
import { pickAsset } from './version';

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
  /** Newer release from GitHub or our server (a new installer or access fix). */
  release: GithubRelease | null;
  /** The owner wants everyone on this update: it cannot be skipped, nor put off before trying it. */
  required: boolean;
  /** The download was opened from the sheet. A required update can then be left for this session. */
  tried: boolean;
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

const target = releaseTarget();
/** Android, iOS and the desktop apps update from GitHub releases; the web build is normally always the latest deploy. */
const releaseChecksSupported = target !== null;
const otaSupported = Platform.OS !== 'web' && Updates.isEnabled && !__DEV__;
/** With GitHub's answer in hand, a slow answer of our server is not worth more waiting: it is used when it comes. */
const FEED_GRACE_MS = 1000;

const offerFrom = (github: GithubRelease[], server: ServerRelease[], linuxPackage: LinuxPackage | null) =>
  offerUpdate(github, server, { version: currentVersion, target, tv: Platform.isTV, linuxPackage });

export function UpdateProvider({ children }: { children: ReactNode }) {
  const [check, setCheck] = useState<'idle' | 'checking' | 'done' | 'error'>('idle');
  /** GitHub's last answer; a failed check keeps it. */
  const [github, setGithub] = useState<GithubRelease[]>([]);
  const feed = useFeed();
  const [tried, setTried] = useState(false);
  const githubRef = useRef(github);
  githubRef.current = github;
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

  // Worked out from the latest answers, never stored: an update that the server takes back is gone at once,
  // from an open sheet too.
  const offer = useMemo(() => offerFrom(github, feed.releases, linuxPackage), [github, feed, linuxPackage]);
  const release = offer?.release ?? null;
  const required = offer?.required ?? false;
  const status: CheckStatus = check === 'idle' || check === 'checking' ? check : release ? 'available' : check === 'done' ? 'upToDate' : 'error';
  const offeredTag = release?.tagName ?? null;
  useEffect(() => {
    setTried(false);
    if (!offeredTag) setSheetOpen(false);
  }, [offeredTag]);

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
        setCheck('checking');
        try {
          const limit = timeoutMs ? { timeoutMs } : undefined;
          const asked = canCheckReleases ? readFeed({ force: true, ...limit }).then(() => true, () => false) : Promise.resolve(false);
          // Run OTA and GitHub release checks in parallel so a stalled OTA check never delays the release check.
          const [, releasesResult] = await Promise.allSettled([checkOta(), canCheckReleases ? api.releases(limit) : Promise.resolve(null)]);
          if (!canCheckReleases) {
            setCheck('done');
            return;
          }
          const answer = releasesResult.status === 'fulfilled' ? releasesResult.value : null;
          await (answer ? Promise.race([asked, new Promise((done) => setTimeout(done, FEED_GRACE_MS))]) : asked);
          if (answer) {
            setGithub(answer);
            const now = Date.now();
            setLastCheckedAt(now);
            AsyncStorage.setItem(LAST_CHECK, String(now)).catch(() => {});
          }
          const linux = target === 'linux' ? await readLinuxPackage().catch(() => null) : null;
          const found = offerFrom(answer ?? githubRef.current, lastFeed().releases, linux);
          const skipped = await AsyncStorage.getItem(SKIPPED).catch(() => null);
          setSkippedVersion(skipped);
          // Only GitHub lists every release, so without its answer "up to date" is not proven.
          setCheck(answer ? 'done' : 'error');
          // A manual check always shows the sheet; a deferred splash check lets Shell open it after the intro.
          if (found && (wantOpenRef.current || (!deferOpen && (!silent || found.required || skipped !== found.release.tagName)))) {
            setSheetOpen(true);
          }
        } catch {
          setCheck('error');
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
    if (required && !tried) return;
    setSheetOpen(false);
    if (release) setDismissedVersion(release.tagName);
  }, [release, required, tried]);

  const skipThisVersion = useCallback(() => {
    if (required) return;
    if (release) {
      setSkippedVersion(release.tagName);
      setDismissedVersion(release.tagName);
      AsyncStorage.setItem(SKIPPED, release.tagName).catch(() => {});
    }
    setSheetOpen(false);
  }, [release, required]);

  const install = useCallback(() => {
    const asset = release && target ? pickAsset(release, target, { tv: Platform.isTV, linuxPackage }) : null;
    const url = asset?.url || release?.htmlUrl || `${repoUrl}/releases/latest`;
    // The sheet is a window of its own on phones and TV: the message would be behind it.
    void openLink(url).then((opened) => {
      if (opened) setTried(true);
      else setSheetOpen(false);
    });
  }, [release, linuxPackage]);

  const value = useMemo<UpdateContextValue>(
    () => ({
      currentVersion,
      supported: releaseChecksSupported,
      otaSupported,
      status,
      release,
      required,
      tried,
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
    [status, release, required, tried, otaReady, sheetOpen, skippedVersion, dismissedVersion, lastCheckedAt, linuxPackage, checkNow, openSheet, install, dismiss, skipThisVersion],
  );

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

export function useUpdates() {
  const ctx = useContext(Ctx);
  if (!ctx) throw new Error('useUpdates must be used inside UpdateProvider');
  return ctx;
}
