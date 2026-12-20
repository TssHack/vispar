/**
 * Pure observer for `<video>` load errors on web (#60).
 *
 * `expo-video`'s web player attaches `video.onerror` inside `VideoView`'s mount effect, after the
 * `<video src>` element has already started loading, and does not inspect a pre-existing
 * `video.error` or reset `status` on source replacement. Observing the element directly (both via
 * `error` events and an initial/polling check) ensures a broken or unsupported file surfaces the
 * error screen promptly.
 */

import { describeWebMediaError } from '@/lib/playbackError';

import { desktopFileProblem } from './fileProblem';

export type WebVideoLike = {
  error?: { code?: number; message?: string } | null;
  readyState?: number;
  networkState?: number;
  getAttribute?: (name: string) => string | null;
  addEventListener: (type: string, listener: () => void) => void;
  removeEventListener: (type: string, listener: () => void) => void;
};

export type ObserveWebVideoOptions = {
  getVideo: () => WebVideoLike | null;
  onError: (message: string | null) => void;
  /** Interval in ms between fallback polls while the video has neither loaded nor errored. */
  pollMs?: number;
  /** Consecutive polls with `NETWORK_NO_SOURCE` (3) and a non-empty `src` before reporting error. */
  noSourceTicks?: number;
  /** Finds out why a file did not open, where that is possible. Null keeps the browser's own error. */
  findProblem?: (src: string) => Promise<string | null>;
};

const NETWORK_NO_SOURCE = 3;

export function observeWebVideoError({ getVideo, onError, pollMs = 400, noSourceTicks = 5, findProblem = desktopFileProblem }: ObserveWebVideoOptions): () => void {
  let attached: WebVideoLike | null = null;
  let noSourceCount = 0;
  let stopped = false;
  let asked: { src: string; answer?: string } | null = null;

  const report = (video: WebVideoLike) => {
    const msg = describeWebMediaError(video.error) ?? 'MEDIA_ERR_SRC_NOT_SUPPORTED';
    const src = video.getAttribute?.('src');
    if (!findProblem || !src || !msg.startsWith('MEDIA_ERR_SRC_NOT_SUPPORTED')) return onError(msg);
    if (asked?.src === src) {
      if (asked.answer) onError(asked.answer);
      return;
    }
    const mine: { src: string; answer?: string } = { src };
    asked = mine;
    void findProblem(src).then((problem) => {
      mine.answer = problem ?? msg;
      if (!stopped && asked === mine) onError(mine.answer);
    });
  };

  const handleError = () => {
    if (stopped || !attached) return;
    report(attached);
  };

  const handleReady = () => {
    if (stopped) return;
    noSourceCount = 0;
    asked = null;
    onError(null);
  };

  const detach = () => {
    if (!attached) return;
    attached.removeEventListener('error', handleError);
    attached.removeEventListener('loadeddata', handleReady);
    attached.removeEventListener('canplay', handleReady);
    attached.removeEventListener('playing', handleReady);
    attached = null;
  };

  const check = () => {
    if (stopped) return;
    const video = getVideo();
    if (!video) return;
    if (video !== attached) {
      detach();
      attached = video;
      noSourceCount = 0;
      attached.addEventListener('error', handleError);
      attached.addEventListener('loadeddata', handleReady);
      attached.addEventListener('canplay', handleReady);
      attached.addEventListener('playing', handleReady);
    }

    if (video.error) {
      report(video);
      return;
    }

    if ((video.readyState ?? 0) >= 2) {
      noSourceCount = 0;
      return;
    }

    if (video.networkState === NETWORK_NO_SOURCE && video.getAttribute?.('src')) {
      noSourceCount += 1;
      if (noSourceCount >= noSourceTicks) report(video);
    } else {
      noSourceCount = 0;
    }
  };

  check();
  const timer = setInterval(check, pollMs);

  return () => {
    stopped = true;
    clearInterval(timer);
    detach();
  };
}
