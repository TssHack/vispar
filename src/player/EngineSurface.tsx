import { requireOptionalNativeModule } from 'expo';
import type { LibVlcPlayerViewRef, MediaTracks, PlayerProps } from 'expo-libvlc-player';
import { useLayoutEffect, useMemo, useRef, useState } from 'react';
import { Platform } from 'react-native';
import type { Engine, SurfaceProps } from './engine';
import { VlcSession } from './vlc';

// Older OTA runtimes and Expo Go do not include the native view.
export const alternative: Engine | null = requireOptionalNativeModule('ExpoLibVlcPlayer') ? 'vlc' : null;
/** The installed apps play every file with one engine, and offer no choice. */
export const only: Engine | null = alternative === 'vlc' ? alternative : null;
const Vlc = alternative ? (require('expo-libvlc-player') as typeof import('expo-libvlc-player')).LibVlcPlayerView : null;
// Android's accelerated VLC path can keep advancing audio while the HLS picture
// stays frozen after a rendition change. Keep the system engine as the fast path.
const androidHlsOptions = ['--codec=avcodec,all', '--avcodec-hw=none'];

export function EngineSurface({ player, url, fit, hls, startPaused = false, startTime = 0, muted = false, subtitleDelayMs = 0 }: SurfaceProps) {
  const ref = useRef<LibVlcPlayerViewRef>(null);
  const deferSeek = Platform.OS === 'android' && !!hls;
  const delayMs = Math.round(subtitleDelayMs);
  const delays = useMemo(() => ({ subtitle: delayMs }), [delayMs]);
  // Starting adaptive streams paused can leave VLC without a decoded frame after a seek.
  // Let VLC establish its clock silently before freezing the preview.
  const [silent, setSilent] = useState(startPaused);
  const [props, update] = useState<Partial<PlayerProps>>({});
  const [session] = useState(() => {
    const run = (request?: Promise<void>) => void request?.catch(() => player.setStatus('error', 'Playback request failed'));
    return new VlcSession(player, {
      play: () => run(ref.current?.play()),
      pause: () => run(ref.current?.pause()),
      seek: seconds => run(ref.current?.setTime(Math.round(seconds * 1000))),
    }, { paused: startPaused, time: startTime, deferSeek });
  });
  useLayoutEffect(() => {
    player.send = (action, value) => {
      switch (action) {
        case 'pause':
          if (value) session.pause();
          else {
            setSilent(false);
            session.play();
          }
          break;
        case 'seek': session.seek(value); break;
        case 'speed': update(p => ({ ...p, rate: value })); break;
        case 'mute': update(p => ({ ...p, mute: !!value })); break;
        case 'volume': update(p => ({ ...p, volume: Math.round(value * 100) })); break;
        default: update(p => ({ ...p, tracks: { ...p.tracks, [action === 'aid' ? 'audio' : 'subtitle']: value } }));
      }
    };
    return () => { player.send = () => {}; };
  }, [player, session]);
  const tracks = (data: MediaTracks) => player.tracks(data.audio, data.subtitle);
  if (!Vlc) return null;
  return (
    <Vlc ref={ref} style={{ width: '100%', height: '100%' }} source={url} contentFit={fit}
      options={deferSeek ? androidHlsOptions : undefined}
      autoplay startTime={deferSeek ? 0 : Math.round(startTime * 1000)}
      delays={delays}
      {...props} mute={silent || (props.mute ?? muted)}
      onLengthChanged={({ value }) => {
        if (value > 0) player.duration = value / 1000;
      }}
      onPlaying={() => session.playing()}
      onPaused={() => session.paused()}
      onBuffering={({ value }) => session.buffering(value)}
      onTimeChanged={({ value }) => session.time(value)}
      onESAdded={tracks} onESDeleted={tracks} onESSelected={tracks}
      onEncounteredError={({ message }) => session.error(message)}
      onStopped={() => session.stopped()}
    />
  );
}
