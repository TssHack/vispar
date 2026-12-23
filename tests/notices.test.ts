import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { GithubRelease } from '@/api/types';
import { isAppPage, noticesFor, offerUpdate, parseFeed } from '@/notices/feed';

const app = vi.hoisted(() => ({ fetchJson: vi.fn(), notify: vi.fn(), permission: { value: 'granted' }, settings: { notifyNotices: true } }));
vi.mock('react-native', () => ({ AppState: { addEventListener: vi.fn() }, Platform: { OS: 'android', isTV: false } }));
vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));
vi.mock('@/api/client', () => ({ fetchJson: app.fetchJson }));
vi.mock('@/config', () => ({ config: { noticesUrl: 'https://own.test/api/notices' } }));
vi.mock('@/update/current', () => ({ currentVersion: '2.7.1' }));
vi.mock('@/settings/store', () => ({ settingsStore: { ready: Promise.resolve(), get: () => app.settings } }));
vi.mock('@/notifications', () => ({ notifyLocal: app.notify, getPermission: async () => app.permission.value }));

const NOW = Date.parse('2026-12-22T09:00:00Z');
const notice = { id: 'a', title: 'سلام', body: 'متن', notify: true, startsAt: '2026-12-22T08:00:00Z' };
const file = { name: 'Vispar-2.8.0-android.apk', url: 'https://github.com/x/Vispar-2.8.0-android.apk', size: 5 };
const update = { version: '2.8.0', notes: 'n', publishedAt: '2026-12-22T08:00:00Z', required: false, files: [file] };
const github = (tagName: string, assets = [{ ...file, url: 'https://github.com/other.apk' }]): GithubRelease => ({ tagName, name: tagName, body: '', htmlUrl: 'https://github.com/r', publishedAt: '', prerelease: false, draft: false, assets, apkUrl: null, apkSize: null });
const phone = { platform: 'android' as const, version: '2.7.1', now: NOW };
const device = { version: '2.7.1', target: 'android' as const, tv: false, linuxPackage: null };

describe('reading the feed', () => {
  it('leaves out what it cannot read and keeps the rest', () => {
    const feed = parseFeed({ notices: [notice, null, { ...notice, title: 5 }, { ...notice, startsAt: 'x' }, { ...notice, platforms: 'android' }, { ...notice, maxVersion: 'x' }], releases: [update, { ...update, files: [] }, { ...update, version: 'x' }, { ...update, files: [{ name: 'a', url: 'http://x.org/a' }] }] });
    expect(feed.notices).toHaveLength(1);
    expect(feed.releases.map((r) => r.tagName)).toEqual(['v2.8.0']);
    for (const bad of [null, [], 'x', {}, { notices: 'x' }]) expect(parseFeed(bad)).toEqual({ notices: [], releases: [] });
  });

  it('opens only pages of the app and https addresses', () => {
    const urls = ['/movie/12', 'https://example.org/a', '//evil.test', '/\\evil.test', 'http://x.org', 'javascript:alert(1)', 'intent://x', 'https://a@evil.test/'];
    expect(parseFeed({ notices: urls.map((url, i) => ({ ...notice, id: String(i), url, button: 'x' })), releases: [] }).notices.map((n) => n.url)).toEqual(['/movie/12', 'https://example.org/a', null, null, null, null, null, null]);
    expect(isAppPage('//evil.test')).toBe(false);
  });
});

describe('who sees a message', () => {
  const shown = (o: object, d: Partial<typeof phone> = {}) => noticesFor(parseFeed({ notices: [{ ...notice, ...o }], releases: [] }).notices, { ...phone, ...d }).length === 1;

  it('follows the platform, the version and the dates', () => {
    expect(shown({})).toBe(true);
    expect(shown({ platforms: ['tv', 'ios'] })).toBe(false);
    expect(shown({ platforms: ['android'] })).toBe(true);
    expect(shown({ maxVersion: '2.7.1' })).toBe(true);
    expect(shown({ maxVersion: '2.7.0' })).toBe(false);
    expect(shown({ minVersion: '2.8.0' })).toBe(false);
    expect(shown({ endsAt: '2026-12-22T09:00:00Z' })).toBe(false);
    expect(shown({}, { now: NOW - 2 * 3_600_000 })).toBe(false);
  });

  it('puts the newest first', () => {
    const { notices } = parseFeed({ notices: [notice, { ...notice, id: 'b', startsAt: '2026-12-22T08:30:00Z' }], releases: [] });
    expect(noticesFor(notices, phone).map((n) => n.id)).toEqual(['b', 'a']);
  });
});

describe('updates from the server', () => {
  const server = (o: object = {}) => parseFeed({ notices: [], releases: [{ ...update, ...o }] }).releases;

  it('are offered when GitHub is silent, and win over its entry for the same version', () => {
    expect(offerUpdate([], server(), device)?.release.tagName).toBe('v2.8.0');
    expect(offerUpdate([github('v2.8.0')], server(), device)?.release.assets[0]!.url).toBe(file.url);
    expect(offerUpdate([github('v2.9.0')], server(), device)?.release.tagName).toBe('v2.9.0');
    expect(offerUpdate([github('v2.7.1')], [], device)).toBeNull();
    expect(offerUpdate([], server({ version: '2.7.1' }), device)).toBeNull();
  });

  it('are required for older versions, with the file that was sent even beside a newer release', () => {
    expect(offerUpdate([], server({ required: true }), device)?.required).toBe(true);
    expect(offerUpdate([github('v2.9.0')], server({ required: true }), device)).toMatchObject({ release: { tagName: 'v2.8.0', assets: [{ url: file.url }] }, required: true });
    expect(offerUpdate([github('v2.9.0')], server({ version: '2.7.0', required: true }), device)?.required).toBe(false);
  });

  it('reach only the devices they have a file for', () => {
    const ios = { ...device, target: 'ios' as const };
    expect(offerUpdate([], server({ required: true }), ios)).toBeNull();
    expect(offerUpdate([github('v2.8.0')], server({ required: true }), ios)).toMatchObject({ release: { htmlUrl: 'https://github.com/r' }, required: false });
    expect(offerUpdate([], server({ required: true }), { ...device, target: null })).toBeNull();
  });

  it('reach phones and TVs with one APK', () => {
    for (const tv of [false, true]) expect(offerUpdate([], server({ required: true, files: [{ ...file, name: 'Vispar-2.8.0-android.apk' }] }), { ...device, tv })?.required).toBe(true);
  });

  it('do not settle for the file of another kind of device', () => {
    const sent = (name: string) => server({ required: true, files: [{ ...file, name }] });
    const [phoneApk, tvApk, deb, appImage] = ['Vispar-2.8.0-android-phone.apk', 'Vispar-2.8.0-android-tv.apk', 'Vispar-2.8.0-linux-amd64.deb', 'Vispar-2.8.0-linux-x86_64.AppImage'];
    const tv = { ...device, tv: true };
    const linux = (linuxPackage: 'deb' | 'rpm' | 'pacman' | 'appimage' | null) => ({ ...device, target: 'linux' as const, linuxPackage });
    expect([offerUpdate([], sent(phoneApk), tv), offerUpdate([], sent(tvApk), device), offerUpdate([], sent(deb), linux('rpm')), offerUpdate([], sent(deb), linux('pacman')), offerUpdate([], sent(deb), linux(null)), offerUpdate([], sent(appImage), linux('deb'))]).toEqual([null, null, null, null, null, null]);
    for (const [name, on] of [[tvApk, tv], [deb, linux('deb')], [appImage, linux(null)]] as const) expect(offerUpdate([], sent(name), on)?.required).toBe(true);
  });
});

describe('announcing messages', () => {
  const answer = (...notices: object[]) => app.fetchJson.mockResolvedValue({ notices, releases: [] });
  const recent = (id: string, minutesAgo: number, more = {}) => ({ ...notice, id, startsAt: new Date(Date.now() - minutesAgo * 60_000).toISOString(), ...more });
  beforeEach(() => {
    vi.resetModules();
    vi.clearAllMocks();
    app.notify.mockResolvedValue(true);
    app.permission.value = 'granted';
    app.settings.notifyNotices = true;
  });
  const load = () => import('@/notices/store');

  it('notifies the newest once and only marks the older ones', async () => {
    const store = await load();
    answer(recent('old', 60), recent('new', 1, { url: '/movie/3' }), recent('quiet', 0, { notify: false }));
    await store.checkNotices();
    await store.checkNotices();
    await store.readFeed({ force: true });
    await store.announceNotices();
    expect(app.notify.mock.calls).toEqual([[{ title: notice.title, body: notice.body, url: '/movie/3' }]]);
  });

  it('sends one notification when two looks overlap', async () => {
    const store = await load();
    answer(recent('a', 1));
    await store.readFeed();
    await Promise.all([store.announceNotices(), store.announceNotices()]);
    expect(app.notify).toHaveBeenCalledTimes(1);
  });

  it('tries again later when the notification could not be shown', async () => {
    const store = await load();
    answer(recent('a', 1));
    app.notify.mockResolvedValueOnce(false);
    await store.checkNotices();
    await store.announceNotices();
    await store.announceNotices();
    expect(app.notify).toHaveBeenCalledTimes(2);
  });

  it('waits for permission, and says nothing about a closed message or with the switch off', async () => {
    const store = await load();
    answer(recent('a', 1), recent('b', 2));
    app.permission.value = 'default';
    await store.checkNotices();
    app.permission.value = 'granted';
    app.settings.notifyNotices = false;
    await store.announceNotices();
    expect(app.notify).not.toHaveBeenCalled();
    app.settings.notifyNotices = true;
    store.closeNotice('a');
    store.closeNotice('b');
    await store.announceNotices();
    expect(app.notify).not.toHaveBeenCalled();
  });

  it('asks quietly, not again within minutes, and keeps what it knows when the server is silent', async () => {
    const store = await load();
    answer(recent('a', 1));
    await store.readFeed();
    await store.readFeed();
    expect(app.fetchJson).toHaveBeenCalledTimes(1);
    expect(app.fetchJson.mock.calls[0]![1]).toMatchObject({ reportNetworkFailure: false });
    app.fetchJson.mockRejectedValue(new Error('HTTP 404'));
    await expect(store.readFeed({ force: true })).rejects.toThrow();
    await store.checkNotices();
    expect((await store.readFeed()).notices).toHaveLength(1);
  });
});
