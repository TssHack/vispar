import { beforeEach, describe, expect, it, vi } from 'vitest';

const native = vi.hoisted(() => ({
  Platform: { OS: 'android' },
  listeners: [] as ((state: string) => void)[],
  icon: vi.fn(async (_pkg: string) => ''),
  openURL: vi.fn(async (_url: string) => true),
  toast: vi.fn(),
}));
vi.mock('react-native', () => ({
  Platform: native.Platform,
  Linking: { openURL: native.openURL },
  Share: {},
  AppState: { addEventListener: (_: string, listener: (state: string) => void) => native.listeners.push(listener) },
}));
vi.mock('expo-clipboard', () => ({}));
vi.mock('expo-intent-launcher', () => ({ getApplicationIconAsync: native.icon, startActivityAsync: vi.fn() }));
vi.mock('@/components/Toast', () => ({ toast: native.toast }));

const state = (next: string) => native.listeners.forEach((listener) => listener(next));

async function load(os: string) {
  vi.resetModules();
  native.listeners.length = 0;
  native.Platform.OS = os;
  return { ...(await import('@/external/launch')), ...(await import('@/external/apps')) };
}

beforeEach(() => vi.clearAllMocks());

describe('installed apps on Android', () => {
  it('notices an app installed while this one was in the background', async () => {
    const { detectInstalled } = await load('android');
    native.icon.mockImplementation(async () => '');
    expect((await detectInstalled()).has('vlc')).toBe(false);
    native.icon.mockImplementation(async (pkg) => (pkg === 'org.videolan.vlc' ? 'icon' : ''));
    state('background');
    expect((await detectInstalled()).has('vlc')).toBe(false);
    state('active');
    expect((await detectInstalled()).has('vlc')).toBe(true);
  });

  it('looks the apps up once while the app stays open', async () => {
    const { detectInstalled } = await load('android');
    await Promise.all([detectInstalled(), detectInstalled()]);
    const calls = native.icon.mock.calls.length;
    await detectInstalled();
    expect(native.icon.mock.calls.length).toBe(calls);
    expect(new Set(native.icon.mock.calls.map(([pkg]) => pkg)).size).toBe(calls);
  });

  it('does not keep the answer of a check that the return interrupted', async () => {
    const { detectInstalled } = await load('android');
    let finish = (_: string) => {};
    native.icon.mockImplementation(() => new Promise((resolve) => (finish = resolve)));
    const first = native.icon.mock.calls.length;
    void detectInstalled();
    state('active');
    finish('');
    native.icon.mockImplementation(async () => 'icon');
    expect((await detectInstalled()).has('vlc')).toBe(true);
    expect(native.icon.mock.calls.length).toBeGreaterThan(first);
  });
});

describe('a missing player on iOS', () => {
  const open = async (id: string) => {
    const { openInApp, findApp } = await load('ios');
    native.openURL.mockImplementation(async (url) => (url.startsWith('https://apps.apple.com') ? true : Promise.reject(new Error('no handler'))));
    expect(await openInApp(findApp(id)!, 'https://example.test/a.mp4', 'a')).toBe(false);
    return { said: native.toast.mock.calls[0][0] as string, pages: native.openURL.mock.calls.filter(([url]) => url.startsWith('https://apps.apple.com')) };
  };

  it.each(['nplayer', 'outplayer'])('does not promise a page for %s, which has none here', async (id) => {
    const { said, pages } = await open(id);
    expect(pages).toEqual([]);
    expect(said).toContain('نصب نیست');
    expect(said).not.toContain('باز می‌شود');
  });

  it('still opens the page it knows', async () => {
    const { said, pages } = await open('vlc');
    expect(pages).toHaveLength(1);
    expect(said).toContain('باز می‌شود');
  });
});
