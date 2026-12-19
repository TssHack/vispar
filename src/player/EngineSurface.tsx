import { requireOptionalNativeModule } from 'expo';
import type { LibVlcPlayerViewRef, MediaTracks, PlayerProps } from 'expo-libvlc-player';
import { useLayoutEffect, useRef, useState } from 'react';
import type { Engine, SurfaceProps } from './engine';

// Older OTA runtimes and Expo Go do not include the native view.
export const alternative: Engine | null = requireOptionalNativeModule('ExpoLibVlcPlayer') ? 'vlc' : null;
const Vlc = alternative ? (require('expo-libvlc-player') as typeof import('expo-libvlc-player')).LibVlcPlayerView : null;

export function EngineSurface({ player, url, fit }: SurfaceProps) {
  const ref = useRef<LibVlcPlayerViewRef>(null);
  const [props, update] = useState<Partial<PlayerProps>>({});
  useLayoutEffect(() => {
    let alive = true;
    const fail = () => { if (alive) player.setStatus('error', 'VLC playback failed'); };
    player.send = (action, value) => {
      switch (action) {
        case 'pause': void (value ? ref.current?.pause() : ref.current?.play())?.catch(fail); break;
        case 'seek': void ref.current?.setTime(Math.round(value * 1000)).catch(fail); break;
        case 'speed': update(p => ({ ...p, rate: value })); break;
        case 'mute': update(p => ({ ...p, mute: !!value })); break;
        case 'volume': update(p => ({ ...p, volume: Math.round(value * 100) })); break;
        default: update(p => ({ ...p, tracks: { ...p.tracks, [action === 'aid' ? 'audio' : 'subtitle']: value } }));
      }
    };
    return () => { alive = false; player.send = () => {}; };
  }, [player]);
  const tracks = (data: MediaTracks) => player.tracks(data.audio, data.subtitle);
  if (!Vlc) return null;
  return (
    <Vlc ref={ref} style={{ flex: 1 }} source={url} contentFit={fit} autoplay={false} {...props}
      onLengthChanged={({ value }) => {
        if (value > 0) player.duration = value / 1000;
        if (player.duration) player.setStatus('readyToPlay');
      }}
      onPlaying={() => { player.setStatus('readyToPlay'); player.setPlaying(true); }}
      onPaused={() => { player.setStatus('readyToPlay'); player.setPlaying(false); }}
      onBuffering={({ value }) => {
        if (value >= 1) player.setStatus('readyToPlay');
        else if (player.playing) player.setStatus('loading');
      }}
      onTimeChanged={({ value }) => player.tick(value / 1000)}
      onESAdded={tracks} onESDeleted={tracks} onESSelected={tracks}
      onEncounteredError={() => player.setStatus('error', 'VLC decoder error')}
      onStopped={() => {
        if (player.duration && player.currentTime >= player.duration - 2) player.finish();
        else if (player.playing) player.setStatus('error', 'VLC stopped');
      }}
    />
  );
}
