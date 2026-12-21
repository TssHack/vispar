import { createRequire } from 'node:module';
import { EventEmitter } from 'node:events';
import { describe, expect, it, vi } from 'vitest';
import { Decoder } from '@/player/engine';
import { shouldTryDecoder } from '@/player/recovery';

vi.mock('expo', async () => ({ EventEmitter: (await import('node:events')).EventEmitter }));
const { mediaUrl, control, registerMpv } = createRequire(import.meta.url)('../desktop/mpv.js');

describe('decoder selection and transport', () => {
  it('only tries an alternative decoder for format errors within the recovery budget', () => {
    expect(shouldTryDecoder('MEDIA_ERR_SRC_NOT_SUPPORTED', 0)).toBe(true);
    expect(shouldTryDecoder('unsupported codec', 1)).toBe(true);
    for (const reason of ['network error', '404 unsupported', 'timeout', '401', '403', 'cleartext']) {
      expect(shouldTryDecoder(reason, 0)).toBe(false);
    }
    expect(shouldTryDecoder('decoder error', 2)).toBe(false);
  });

  it('uses seconds and clamps seeks and volume before sending them to the surface', () => {
    const player = new Decoder();
    player.send = vi.fn();
    player.duration = 90;
    player.tick(82);
    player.seekBy(12);
    player.volume = 2;
    player.muted = true;
    player.pause();
    player.play();
    expect(player.send).toHaveBeenCalledWith('seek', 90);
    expect(player.send).toHaveBeenCalledWith('volume', 1);
    expect(player.send).toHaveBeenCalledWith('mute', 1);
    expect(player.send).toHaveBeenCalledWith('pause', 1);
    expect(player.send).toHaveBeenLastCalledWith('pause', 0);
  });

  it('rejects stale handles and uses the selected track from the live list', () => {
    const player = new Decoder();
    const track = { id: 8, name: 'Farsi', language: 'fa', selected: true };
    player.send = vi.fn();
    player.tracks([track], [track]);
    const old = player.audioTrack;
    player.tracks([track], [track]);
    player.audioTrack = old;
    expect(player.send).not.toHaveBeenCalled();
    player.audioTrack = player.availableAudioTracks[0];
    player.subtitleTrack = null;
    expect(player.send).toHaveBeenCalledWith('aid', 8);
    expect(player.send).toHaveBeenCalledWith('sid', -1);
  });

  it('shows no language for tracks the engine marks undetermined', () => {
    const player = new Decoder();
    player.tracks(
      [{ id: 0, name: '', language: 'und', selected: true }, { id: 1, name: 'Track 2', language: 'UND', selected: false }],
      [{ id: 2, name: '', language: 'fa', selected: false }],
    );
    expect(player.availableAudioTracks.map((t) => [t.language, t.label])).toEqual([['', '1'], ['', 'Track 2']]);
    expect(player.availableSubtitleTracks[0]).toMatchObject({ language: 'fa', label: 'fa' });
  });

  it('does not resurrect a failed attempt when a decoder reports a late ready event', () => {
    const player = new Decoder();
    player.setStatus('error', 'decode');
    player.setStatus('readyToPlay');
    expect(player.status).toBe('error');
  });
});

describe('Electron mpv bridge', () => {
  it('keeps playback on in-page navigation and releases it on main frame replacement', () => {
    const ipc = Object.assign(new EventEmitter(), { handle: vi.fn() });
    const wc = Object.assign(new EventEmitter(), {
      ipc, mainFrame: {}, getURL: () => 'app://vispar/player',
    });
    const player = {
      initialize: () => ({ ok: true }), command: () => 0,
      observeProperty: vi.fn(), property: vi.fn(), destroy: vi.fn(),
    };
    const create = vi.fn(() => player);
    registerMpv({ webContents: wc }, undefined, create);
    const open = ipc.handle.mock.calls[0][1];
    const url = 'https://movies.example/file.mp4';
    expect(open({ senderFrame: {} }, 1, url)).toBe(false);
    expect(create).not.toHaveBeenCalled();
    expect(open({ senderFrame: wc.mainFrame }, 2, url)).toBe(true);
    expect(create).toHaveBeenCalledOnce();
    expect(player.property).toHaveBeenCalledWith('tls-verify', true);
    wc.emit('did-start-navigation', { isMainFrame: true, isSameDocument: true });
    wc.emit('did-start-navigation', { isMainFrame: false, isSameDocument: false });
    expect(player.destroy).not.toHaveBeenCalled();
    wc.emit('did-start-navigation', { isMainFrame: true, isSameDocument: false });
    wc.emit('destroyed');
    expect(player.destroy).toHaveBeenCalledOnce();
  });
  it('rejects files, command protocols, credentials and local address literals', () => {
    for (const input of ['file:///tmp/file', 'av://lavfi', 'http://localhost/test', 'https://user:pass@movies.org', 'http://127.1', 'https://192.168.0.2', 'http://[::1]', undefined]) {
      expect(mediaUrl(input)).toBeNull();
    }
    expect(mediaUrl('https://movies.example/media.mkv?key=1')).toBe('https://movies.example/media.mkv?key=1');
  });
  it('limits commands, values and mpv arguments', () => {
    const player = { command: vi.fn(), property: vi.fn() };
    control(player, 'run', 1);
    control(player, 'seek', '10');
    control(player, 'speed', Infinity);
    expect(player.command).not.toHaveBeenCalled();
    expect(player.property).not.toHaveBeenCalled();
    control(player, 'seek', 12.5);
    control(player, 'volume', 0.4);
    expect(player.command).toHaveBeenCalledWith('seek', 12.5, 'absolute+exact');
    expect(player.property).toHaveBeenCalledWith('volume', 40);
  });
});
