import { AppState, Platform } from 'react-native';
import { useSyncExternalStore } from 'react';

import { fetchJson } from '@/api/client';
import { config } from '@/config';
import { createPersistedStore } from '@/lib/persist';
import { getPermission, notifyLocal } from '@/notifications';
import { settingsStore } from '@/settings/store';
import { releaseTarget } from '@/update/target';
import { currentVersion } from '@/update/current';

import { EMPTY_FEED, noticesFor, parseFeed, type Feed, type Notice, type NoticePlatform } from './feed';

const CHECK_EVERY = 30 * 60_000;
/** Coming back to the app does not ask again within this time. */
const MIN_GAP = 5 * 60_000;
const TIMEOUT_MS = 10_000;
/** Ids to remember, far more than are ever live at once. */
const KEEP = 100;

type Seen = { closed: string[]; notified: string[] };
export const seenNotices = createPersistedStore<Seen>('vispar.notices', { closed: [], notified: [] });

const remember = (ids: string[], more: string[]) => [...new Set([...more, ...ids])].slice(0, KEEP);

let feed: Feed = EMPTY_FEED;
let askedAt = 0;
let asking: Promise<Feed> | null = null;
const listeners = new Set<() => void>();

const platform = (): NoticePlatform => (Platform.isTV ? 'tv' : (releaseTarget() ?? 'web'));
const live = (now = Date.now()) => noticesFor(feed.notices, { platform: platform(), version: currentVersion, now });

/**
 * Asks the server for its messages and updates. Calls at the same time share one request, and a failure
 * keeps what is known: the feed is an extra and must never show an error or a connection warning.
 */
export function readFeed({ force = false, timeoutMs = TIMEOUT_MS }: { force?: boolean; timeoutMs?: number } = {}): Promise<Feed> {
  if (asking) return asking;
  if (!force && askedAt && Date.now() - askedAt < MIN_GAP) return Promise.resolve(feed);
  asking = fetchJson(config.noticesUrl, { timeoutMs, reportNetworkFailure: false })
    .then((json) => {
      feed = parseFeed(json);
      askedAt = Date.now();
      listeners.forEach((l) => l());
      return feed;
    })
    .finally(() => {
      asking = null;
    });
  return asking;
}

/** Sends the notification of the newest new message. The others are only marked, so they never come as a flood. */
export async function announceNotices(): Promise<Notice | null> {
  await Promise.all([seenNotices.ready, settingsStore.ready]);
  if (!settingsStore.get().notifyNotices || (await getPermission()) !== 'granted') return null;
  const { closed, notified } = seenNotices.get();
  const fresh = live().filter((n) => n.notify && !closed.includes(n.id) && !notified.includes(n.id));
  const newest = fresh[0];
  if (!newest) return null;
  // Marked first: a second run while this one waits must not send it again.
  seenNotices.set((s) => ({ ...s, notified: remember(s.notified, fresh.map((n) => n.id)) }));
  if (await notifyLocal({ title: newest.title, body: newest.body, url: newest.url ?? '/' })) return newest;
  // It never showed, so a later look may try again.
  seenNotices.set((s) => ({ ...s, notified: s.notified.filter((id) => id !== newest.id) }));
  return null;
}

export async function checkNotices(): Promise<void> {
  try {
    await readFeed();
    await announceNotices();
  } catch {
    // No answer: the next look tries again.
  }
}

export const closeNotice = (id: string) => seenNotices.set((s) => ({ ...s, closed: remember(s.closed, [id]) }));

let started = false;
/** Looks at launch, on every return to the app and every half hour while it is open. */
export function startNotices() {
  if (started) return;
  started = true;
  const look = () => void checkNotices();
  look();
  AppState.addEventListener('change', (state) => {
    if (state === 'active') look();
  });
  setInterval(look, CHECK_EVERY);
}

export const lastFeed = (): Feed => feed;

/** The feed as it was last read. The object only changes with a new answer, as useSyncExternalStore needs. */
export const useFeed = (): Feed =>
  useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => feed,
    () => feed,
  );

/** The message to show now, or null. */
export function useNotice(): Notice | null {
  useFeed();
  const closed = seenNotices.use((s) => s.closed);
  return live().find((n) => !closed.includes(n.id)) ?? null;
}
