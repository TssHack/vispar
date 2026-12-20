import type { VideoPlayerStatus } from 'expo-video';

/** Longer than a pause to answer someone, a stall, the next episode's countdown or a quality change. */
const GRACE_MS = 10_000;

type Screen = { hold: () => Promise<unknown>; free: () => Promise<unknown> };

/** Holds the screen on for one player screen, across every file and engine it goes through. */
export class ScreenAwake {
  private held = false;
  private timer: ReturnType<typeof setTimeout> | null = null;
  /** One step at a time: a browser cannot free a lock that it has not granted yet. */
  private steps: Promise<unknown> = Promise.resolve();

  constructor(private screen: Screen) {}

  set(wanted: boolean) {
    if (!wanted) {
      if (this.held && !this.timer) this.timer = setTimeout(() => this.release(), GRACE_MS);
      return;
    }
    this.cancel();
    if (this.held) return;
    this.held = true;
    this.run(this.screen.hold);
  }

  release() {
    this.cancel();
    if (!this.held) return;
    this.held = false;
    this.run(this.screen.free);
  }

  private cancel() {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
  }

  private run(step: () => Promise<unknown>) {
    // Some browsers refuse the lock. The film plays all the same.
    this.steps = this.steps.then(step).catch(() => {});
  }
}

type Watching = { playing: boolean; status: VideoPlayerStatus; searching: boolean; paused: boolean; ended: boolean };

/** Is someone watching, or waiting for the film to come up? A paused film that still buffers is neither. */
export function needsScreen({ playing, status, searching, paused, ended }: Watching): boolean {
  if (ended) return false;
  return playing || searching || (status === 'loading' && !paused);
}
