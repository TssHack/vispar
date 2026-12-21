import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { describe, expect, it, vi } from 'vitest';
import { Decoder } from '@/player/engine';
import { VlcSession } from '@/player/vlc';

vi.mock('expo', async () => ({ EventEmitter: (await import('node:events')).EventEmitter }));

function start(options: Partial<{ paused: boolean; time: number; deferSeek: boolean }> = {}) {
  const player = new Decoder();
  const native = { play: vi.fn(), pause: vi.fn(), seek: vi.fn() };
  const session = new VlcSession(player, native, { paused: false, time: 0, deferSeek: false, ...options });
  player.send = (action, value) => {
    if (action === 'pause') value ? session.pause() : session.play();
    if (action === 'seek') session.seek(value);
  };
  return { player, native, session };
}

describe('VLC playback session', () => {
  it('freezes a paused start on its first frame', () => {
    const { player, native, session } = start({ paused: true });
    session.playing();
    expect(player.playing).toBe(false);
    session.time(0);
    expect(native.pause).not.toHaveBeenCalled();
    session.time(40);
    expect(native.pause).toHaveBeenCalledOnce();
    session.paused();
    expect(player.status).toBe('readyToPlay');
  });

  it('reports playback when the viewer presses play during the silent preview', () => {
    // LibVLC is already playing, so it never sends another Playing event.
    const { player, native, session } = start({ paused: true });
    session.playing();
    player.play();
    expect(player.playing).toBe(true);
    expect(player.status).toBe('readyToPlay');
    session.time(900);
    expect(native.pause).not.toHaveBeenCalled();
    player.pause();
    expect(native.pause).toHaveBeenCalledOnce();
  });

  it('waits for the native event when play is pressed before the input opens', () => {
    const { player, session } = start({ paused: true });
    player.play();
    expect(player.playing).toBe(false);
    session.playing();
    expect(player.playing).toBe(true);
  });

  it('replays a finished title without seeking a stopped input', () => {
    const { player, native, session } = start();
    const ended = vi.fn();
    player.addListener('playToEnd', ended);
    player.duration = 10;
    session.playing();
    session.time(9800);
    session.stopped();
    expect(ended).toHaveBeenCalledOnce();
    player.currentTime = 0;
    player.play();
    expect(native.seek).not.toHaveBeenCalled();
    session.playing();
    session.time(300);
    expect(player.playing).toBe(true);
    expect(player.currentTime).toBe(0.3);
  });

  it('holds a seek made before the input opens and applies it once', () => {
    const { player, native, session } = start();
    player.currentTime = 42;
    expect(native.seek).not.toHaveBeenCalled();
    session.playing();
    session.time(100);
    expect(player.currentTime).toBe(42);
    session.time(600);
    expect(native.seek).toHaveBeenCalledExactlyOnceWith(42);
    session.time(42100);
    expect(player.currentTime).toBe(42.1);
  });

  it('keeps playing a stream that cannot seek', () => {
    const { player, native, session } = start();
    session.playing();
    player.currentTime = 30;
    session.error('Media not seekable');
    session.time(5000);
    session.error('Media not seekable');
    session.time(5200);
    expect(native.seek).toHaveBeenCalledTimes(2);
    expect(player.status).toBe('readyToPlay');
    expect(player.currentTime).toBe(5.2);
  });

  it('defers the Android HLS start position and still reports decoder errors', () => {
    const { player, native, session } = start({ time: 12, deferSeek: true });
    session.playing();
    session.time(499);
    expect(native.seek).not.toHaveBeenCalled();
    session.time(500);
    expect(native.seek).toHaveBeenCalledExactlyOnceWith(12);
    session.error('Player encountered an error');
    expect(player.status).toBe('error');
  });

  it('holds an Android HLS seek made right after the start, such as an automatic resume', () => {
    const { player, native, session } = start({ deferSeek: true });
    session.playing();
    session.time(100);
    player.currentTime = 30;
    expect(native.seek).not.toHaveBeenCalled();
    session.time(499);
    expect(native.seek).not.toHaveBeenCalled();
    session.time(500);
    expect(native.seek).toHaveBeenCalledExactlyOnceWith(30);
    player.currentTime = 90;
    expect(native.seek).toHaveBeenLastCalledWith(90);
  });

  it('seeks at once outside Android HLS', () => {
    const { player, native, session } = start();
    session.playing();
    session.time(100);
    player.currentTime = 30;
    expect(native.seek).toHaveBeenCalledExactlyOnceWith(30);
  });
});

describe('Android picture-in-picture activity lookup', () => {
  const { patchSource, managerFile } = createRequire(import.meta.url)('../plugins/withLivePictureInPictureActivity.js') as {
    patchSource: (src: string) => string; managerFile: (root: string) => string;
  };
  const patched = patchSource(readFileSync(managerFile(process.cwd()), 'utf8'));

  it('matches the installed expo-video and is safe to run twice', () => {
    expect(patched).toContain('private val mainActivity get()');
    expect(patched).not.toContain('WeakReference(appContext.currentActivity)');
    expect(patchSource(patched)).toBe(patched);
  });

  it('fails loudly when the library changes', () => {
    expect(() => patchSource('class PictureInPictureManager')).toThrow(/expo-video changed/);
  });

  it('is registered and compiled from source', () => {
    expect(readFileSync('app.json', 'utf8')).toContain('./plugins/withLivePictureInPictureActivity.js');
    expect(JSON.parse(readFileSync('package.json', 'utf8')).expo.autolinking.android.buildFromSource).toContain('expo-video');
  });
});
