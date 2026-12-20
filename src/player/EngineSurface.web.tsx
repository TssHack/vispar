import { useEffect, useRef } from 'react';
import type { Command, SurfaceProps } from './engine';

type MpvTrack = { id: number; type: string; selected: boolean; title?: string; lang?: string };
type MpvEvent = { type: string; reason?: string; name?: string; value?: number | boolean | MpvTrack[] };
type Send = (key: Command | 'fit' | 'close', value: number) => void;

declare global {
  interface Window {
    visparMpv?: { open: (url: string, receive: (event: MpvEvent) => void) => Send };
  }
}
export const alternative = typeof window !== 'undefined' && window.visparMpv ? 'mpv' : null;
export const only = null;

export function EngineSurface({ player, url, fit }: SurfaceProps) {
  const send = useRef<Send | null>(null);
  useEffect(() => {
    let alive = true;
    let loaded = false;
    let ended = false;
    let lastTick = 0;
    const fail = () => player.setStatus('error', 'mpv unavailable or unsupported stream');
    if (!window.visparMpv) { fail(); return; }
    const command = window.visparMpv.open(url, ({ type, reason, name, value }) => {
      if (!alive) return;
      if (type === 'failed' || (type === 'end-file' && reason === 'error')) return fail();
      if (type === 'file-loaded') loaded = true;
      if (type === 'playback-restart' || type === 'file-loaded') player.setStatus('readyToPlay');
      if (type !== 'property-change' || value == null) return;
      if (name === 'pause') player.setPlaying(!value);
      if (name === 'paused-for-cache' && loaded) player.setStatus(value ? 'loading' : 'readyToPlay');
      if (name === 'duration' && typeof value === 'number') player.duration = value;
      if (name === 'time-pos' && typeof value === 'number' && (!player.playing || Date.now() - lastTick >= 250)) {
        player.tick(value);
        lastTick = Date.now();
      }
      if (name === 'demuxer-cache-duration' && typeof value === 'number') player.bufferedPosition = player.currentTime + value;
      if (name === 'eof-reached' && loaded) {
        if (value && !ended) player.finish();
        ended = !!value;
      }
      if (name === 'track-list' && Array.isArray(value)) {
        const list = (kind: string) => value.filter(t => t.type === kind).map(t => ({
          id: t.id, language: t.lang ?? '', name: t.title ?? '', selected: t.selected,
        }));
        player.tracks(list('audio'), list('sub'));
      }
    });
    player.send = command;
    send.current = command;
    return () => {
      alive = false;
      command('close', 0);
      send.current = null;
      player.send = () => {};
    };
  }, [player, url]);
  useEffect(() => { send.current?.('fit', fit === 'contain' ? 0 : fit === 'cover' ? 1 : 2); }, [fit]);
  return <canvas data-vispar-mpv="" style={{ width: '100%', height: '100%', objectFit: fit, display: 'block' }} />;
}
