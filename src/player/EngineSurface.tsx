import { requireOptionalNativeModule } from 'expo';
import type { LibVlcPlayerViewRef, MediaTracks, PlayerProps } from 'expo-libvlc-player';
import { useLayoutEffect, useRef, useState } from 'react';
import { Platform } from 'react-native';
import type { Engine, SurfaceProps } from './engine';

// Older OTA runtimes and Expo Go do not include the native view.
export const alternative: Engine | null = requireOptionalNativeModule('ExpoLibVlcPlayer') ? 'vlc' : null;
const Vlc = alternative ? (require('expo-libvlc-player') as typeof import('expo-libvlc-player')).LibVlcPlayerView : null;
// Android's accelerated VLC path can keep advancing audio while the HLS picture
// stays frozen after a rendition change. Keep the system engine as the fast path.
const androidHlsOptions = ['--codec=avcodec,all', '--avcodec-hw=none'];

export function EngineSurface({ player, url, fit, hls, startPaused = false, startTime = 0, muted = false }: SurfaceProps) {
  const ref = useRef<LibVlcPlayerViewRef>(null);
  // Starting adaptive streams paused can leave VLC without a decoded frame after a seek.
  // Let VLC establish its clock silently before freezing the preview.
  const preview = useRef(startPaused);
  const deferSeek = Platform.OS === 'android' && hls;
  const pendingSeek = useRef(deferSeek ? startTime : 0);
  const [silent, setSilent] = useState(startPaused);
  const [props, update] = useState<Partial<PlayerProps>>({});
  useLayoutEffect(() => {
    let alive = true;
    const fail = () => { if (alive) player.setStatus('error', 'VLC playback failed'); };
    player.send = (action, value) => {
      switch (action) {
        case 'pause':
          preview.current = false;
          if (!value) setSilent(false);
          void (value ? ref.current?.pause() : ref.current?.play())?.catch(fail);
          break;
        case 'seek':
          pendingSeek.current = 0;
          void ref.current?.setTime(Math.round(value * 1000)).catch(fail);
          break;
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
    <Vlc ref={ref} style={{ width: '100%', height: '100%' }} source={url} contentFit={fit}
      options={deferSeek ? androidHlsOptions : undefined}
      autoplay startTime={deferSeek ? 0 : Math.round(startTime * 1000)}
      {...props} mute={silent || (props.mute ?? muted)}
      onLengthChanged={({ value }) => {
        if (value > 0) player.duration = value / 1000;
      }}
      onPlaying={() => {
        if (!preview.current) { player.setStatus('readyToPlay'); player.setPlaying(true); }
      }}
      onPaused={() => { player.setStatus('readyToPlay'); player.setPlaying(false); }}
      onBuffering={({ value }) => {
        if (value >= 1 && player.playing) player.setStatus('readyToPlay');
        else if (player.playing) player.setStatus('loading');
      }}
      onTimeChanged={({ value }) => {
        // An early Android HLS seek can abort the segment that initializes video output.
        if (pendingSeek.current > 0) {
          if (value >= 500) player.currentTime = pendingSeek.current;
          return;
        }
        player.tick(value / 1000);
        if (preview.current && value > 0) player.pause();
      }}
      onESAdded={tracks} onESDeleted={tracks} onESSelected={tracks}
      onEncounteredError={() => player.setStatus('error', 'VLC decoder error')}
      onStopped={() => {
        if (player.duration && player.currentTime >= player.duration - 2) player.finish();
        else if (player.playing) player.setStatus('error', 'VLC stopped');
      }}
    />
  );
}
