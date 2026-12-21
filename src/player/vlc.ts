import type { Decoder } from './engine';

type Native = { play: () => void; pause: () => void; seek: (seconds: number) => void };
type Start = { paused: boolean; time: number; deferSeek: boolean };

/** Below this clock value an Android HLS seek can abort the segment that initializes video output. */
const SETTLED_MS = 500;

/**
 * Translates LibVLC events into decoder state for one playback attempt.
 *
 * LibVLC reports transitions, not state: it stays silent when asked to play while already playing, and
 * it rejects seeks before the input opens and after it stops. Both are remembered here.
 */
export class VlcSession {
  /** A paused start plays silently until the first frame exists, then freezes on it. */
  private preview: boolean;
  private pendingSeek: number;
  private target = 0;
  private running = false;
  private rejected = false;
  /** Android HLS: hold every seek until the clock passes SETTLED_MS, not only the start position. */
  private deferSeek: boolean;
  private clock = 0;

  constructor(private player: Decoder, private native: Native, start: Start) {
    this.preview = start.paused;
    this.deferSeek = start.deferSeek;
    this.pendingSeek = start.deferSeek ? start.time : 0;
  }

  pause() {
    this.preview = false;
    this.native.pause();
  }

  play() {
    const started = this.preview && this.running;
    this.preview = false;
    this.native.play();
    // The preview is already playing, so no event will announce it.
    if (started) this.playing();
  }

  seek(seconds: number) {
    this.target = seconds;
    // A resume or a tap on the seek bar right after the start is as early as the start position.
    const now = this.running && !(this.deferSeek && this.clock < SETTLED_MS);
    this.pendingSeek = now ? 0 : seconds;
    if (now) this.native.seek(seconds);
  }

  playing() {
    this.running = true;
    if (this.preview) return;
    this.player.setStatus('readyToPlay');
    this.player.setPlaying(true);
  }

  paused() {
    this.player.setStatus('readyToPlay');
    this.player.setPlaying(false);
  }

  buffering(value: number) {
    if (this.player.playing) this.player.setStatus(value >= 1 ? 'readyToPlay' : 'loading');
  }

  time(ms: number) {
    this.clock = ms;
    if (this.pendingSeek > 0) {
      if (ms < SETTLED_MS) return;
      this.running = true;
      this.player.currentTime = this.pendingSeek;
      return;
    }
    this.player.tick(ms / 1000);
    if (this.preview && ms > 0) this.player.pause();
  }

  // The engine reports a missing server, a refused request and an unknown codec alike: say no more
  // than that, so the explanation and the next try do not assume a cause.
  error(message: string) {
    if (message !== 'Media not seekable') return this.player.setStatus('error', 'Playback could not open the file');
    // A live stream, or an input that is still opening. Playback is healthy: try once more, then go on.
    if (!this.rejected) this.pendingSeek = this.target;
    this.rejected = true;
  }

  stopped() {
    this.running = false;
    this.rejected = false;
    // A replay opens the input again from the start.
    this.clock = 0;
    const { player } = this;
    if (player.duration && player.currentTime >= player.duration - 2) player.finish();
    else if (player.playing) player.setStatus('error', 'Playback stopped early');
  }
}
