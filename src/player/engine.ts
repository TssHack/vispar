import { EventEmitter } from 'expo';
import type { AudioTrack, SubtitleTrack, VideoPlayerEvents, VideoPlayerStatus } from 'expo-video';
import type { VideoFit } from '@/settings/store';

export type Engine = 'system' | 'vlc' | 'mpv';
export type Command = 'pause' | 'seek' | 'speed' | 'volume' | 'mute' | 'aid' | 'sid';
export type Track = { id: number; name: string; language: string; selected: boolean };
export type SurfaceProps = {
  player: Decoder;
  url: string;
  fit: VideoFit;
  hls?: boolean;
  startPaused?: boolean;
  startTime?: number;
  muted?: boolean;
  /** Shift of the subtitles the engine draws itself, in ms; positive shows them later. */
  subtitleDelayMs?: number;
};
export const engineLabel = { system: 'پلیر داخلی', vlc: 'VLC', mpv: 'mpv' };

// The shared controls use seconds and normalized volume. Native views own the decoder
// and translate their own event and command formats at the platform boundary.
export class Decoder extends EventEmitter<VideoPlayerEvents> {
  status: VideoPlayerStatus = 'loading';
  duration = 0;
  bufferedPosition = 0;
  playing = false;
  private time = 0;
  private speed = 1;
  private gain = 1;
  private silent = false;
  private audio: AudioTrack | null = null;
  private subtitle: SubtitleTrack | null = null;
  availableAudioTracks: AudioTrack[] = [];
  availableSubtitleTracks: SubtitleTrack[] = [];
  send: (action: Command, value: number) => void = () => {};

  get currentTime() { return this.time; }
  set currentTime(value: number) {
    if (!Number.isFinite(value)) return;
    this.time = Math.max(0, Math.min(value, this.duration || Infinity));
    this.send('seek', this.time);
  }
  get volume() { return this.gain; }
  set volume(value: number) {
    this.gain = Math.min(1, Math.max(0, value));
    this.send('volume', this.gain);
  }
  get muted() { return this.silent; }
  set muted(muted: boolean) {
    const oldMuted = this.silent;
    this.silent = muted;
    this.send('mute', Number(muted));
    this.emit('mutedChange', { muted, oldMuted });
  }
  get playbackRate() { return this.speed; }
  set playbackRate(playbackRate: number) {
    const oldPlaybackRate = this.speed;
    this.speed = playbackRate;
    this.send('speed', playbackRate);
    this.emit('playbackRateChange', { playbackRate, oldPlaybackRate });
  }
  play() { this.send('pause', 0); }
  pause() { this.send('pause', 1); }
  seekBy(delta: number) { this.currentTime += delta; }
  setPlaying(isPlaying: boolean) {
    const oldIsPlaying = this.playing;
    this.playing = isPlaying;
    if (isPlaying !== oldIsPlaying) this.emit('playingChange', { isPlaying, oldIsPlaying });
  }
  setStatus(status: VideoPlayerStatus, message?: string) {
    if (this.status === 'error' || status === this.status) return;
    this.status = status;
    this.emit('statusChange', { status, error: message ? { message } : undefined });
  }
  tick(seconds: number) {
    if (!Number.isFinite(seconds) || seconds < 0) return;
    this.time = seconds;
    this.emit('timeUpdate', { currentTime: seconds, currentLiveTimestamp: null, currentOffsetFromLive: null, bufferedPosition: this.bufferedPosition });
  }
  finish() {
    this.setPlaying(false);
    this.emit('playToEnd');
  }
  get audioTrack() { return this.audio; }
  set audioTrack(track: AudioTrack | null) {
    if (track && this.availableAudioTracks.includes(track)) this.send('aid', Number(track.id));
  }
  get subtitleTrack() { return this.subtitle; }
  set subtitleTrack(track: SubtitleTrack | null) {
    if (!track || this.availableSubtitleTracks.includes(track)) this.send('sid', track ? Number(track.id) : -1);
  }
  tracks(audio: Track[], subtitles: Track[]) {
    const convert = (t: Track, index: number) => {
      // Engines report "und" (ISO 639-2 "undetermined") for a track without a language; the menus
      // would show it as if it were one.
      const language = /^und$/i.test(t.language ?? '') ? '' : t.language || '';
      return { id: String(t.id), language, label: t.name || language || String(index + 1) };
    };
    const valid = (t: Track) => t.id >= 0;
    this.availableAudioTracks = audio.filter(valid).map(convert);
    this.availableSubtitleTracks = subtitles.filter(valid).map(convert);
    this.audio = this.availableAudioTracks.find(t => t.id === String(audio.find(a => a.selected)?.id)) ?? null;
    this.subtitle = this.availableSubtitleTracks.find(t => t.id === String(subtitles.find(s => s.selected)?.id)) ?? null;
    this.emit('availableAudioTracksChange', { availableAudioTracks: this.availableAudioTracks });
    this.emit('availableSubtitleTracksChange', { availableSubtitleTracks: this.availableSubtitleTracks });
    this.emit('audioTrackChange', { audioTrack: this.audio });
    this.emit('subtitleTrackChange', { subtitleTrack: this.subtitle });
  }
}
