import { readFileSync } from 'node:fs';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { describeWebMediaError, explainPlaybackError } from '@/lib/playbackError';
import { fileProblem } from '@/player/fileProblem';
import { failureKind, shouldTryDecoder } from '@/player/recovery';
import { observeWebVideoError, type WebVideoLike } from '@/player/webVideoError';

function fakeVideo(init?: Partial<Pick<WebVideoLike, 'error' | 'readyState' | 'networkState'>> & { src?: string | null }) {
  const listeners = new Map<string, Set<() => void>>();
  let src = init?.src ?? null;
  const video: WebVideoLike & { emit: (type: string) => void; setSrc: (v: string | null) => void } = {
    error: init?.error ?? null,
    readyState: init?.readyState ?? 0,
    networkState: init?.networkState ?? 0,
    getAttribute: (name: string) => (name === 'src' ? src : null),
    addEventListener: (type, fn) => {
      if (!listeners.has(type)) listeners.set(type, new Set());
      listeners.get(type)!.add(fn);
    },
    removeEventListener: (type, fn) => {
      listeners.get(type)?.delete(fn);
    },
    emit: (type) => {
      listeners.get(type)?.forEach((fn) => fn());
    },
    setSrc: (v) => {
      src = v;
    },
  };
  return video;
}

afterEach(() => {
  vi.useRealTimers();
});

describe('describeWebMediaError (#60)', () => {
  it('returns null when there is no error', () => {
    expect(describeWebMediaError(null)).toBeNull();
    expect(describeWebMediaError(undefined)).toBeNull();
  });

  it('names standard MediaError codes even when message is empty', () => {
    expect(describeWebMediaError({ code: 4, message: '' })).toBe('MEDIA_ERR_SRC_NOT_SUPPORTED');
    expect(describeWebMediaError({ code: 3, message: '' })).toBe('MEDIA_ERR_DECODE');
    expect(describeWebMediaError({ code: 2, message: '' })).toBe('MEDIA_ERR_NETWORK');
    expect(describeWebMediaError({ code: 1, message: '' })).toBe('MEDIA_ERR_ABORTED');
  });

  it('combines code name and browser detail without duplicating the name', () => {
    expect(describeWebMediaError({ code: 4, message: 'DEMUXER_ERROR_COULD_NOT_OPEN' })).toBe(
      'MEDIA_ERR_SRC_NOT_SUPPORTED: DEMUXER_ERROR_COULD_NOT_OPEN',
    );
    expect(describeWebMediaError({ code: 4, message: 'MEDIA_ERR_SRC_NOT_SUPPORTED: bad' })).toBe(
      'MEDIA_ERR_SRC_NOT_SUPPORTED: bad',
    );
  });

  it('maps MediaError strings to actionable Persian hints', () => {
    expect(explainPlaybackError('MEDIA_ERR_SRC_NOT_SUPPORTED').title).toMatch(/کدک/);
    expect(explainPlaybackError('MEDIA_ERR_DECODE').title).toMatch(/کدک/);
    expect(explainPlaybackError('MEDIA_ERR_NETWORK').title).toMatch(/سرور/);
  });
});

describe('why a file did not open in the desktop app', () => {
  const answer = (status: number) => vi.fn(async () => new Response(null, { status })) as unknown as typeof fetch;

  it('asks the relay, for https files too', async () => {
    const load = answer(404);
    await fileProblem('https://example.test/a.mp4?k=1', load);
    expect(load).toHaveBeenLastCalledWith('app://vispar/_media?u=https%3A%2F%2Fexample.test%2Fa.mp4%3Fk%3D1', expect.anything());
    await fileProblem('app://vispar/_media?u=x', load);
    expect(load).toHaveBeenLastCalledWith('app://vispar/_media?u=x', expect.anything());
  });

  it.each([[404, /پیدا نشد/], [410, /پیدا نشد/], [403, /اجازه/], [502, /نرسیدیم/], [503, /نرسیدیم/]])('explains %i as what it is, and does not try another decoder', async (status, title) => {
    const problem = await fileProblem('https://example.test/a.mp4', answer(status));
    expect(explainPlaybackError(problem).title).toMatch(title);
    expect(shouldTryDecoder(problem!, 0)).toBe(false);
    expect(failureKind(problem!)).toBe(status >= 500 ? 'network' : status === 410 ? 'unknown' : 'source');
  });

  it('says nothing when the server delivers the file or the relay itself fails', async () => {
    expect(await fileProblem('https://example.test/a.mp4', answer(206))).toBeNull();
    expect(await fileProblem('https://example.test/a.mp4', vi.fn(async () => Promise.reject(new TypeError('failed'))))).toBeNull();
  });

  it('gives up on a server that never answers', async () => {
    vi.useFakeTimers();
    const load = vi.fn((_: unknown, init?: RequestInit) => new Promise<Response>((_, reject) => init!.signal!.addEventListener('abort', () => reject(new Error('aborted')))));
    const problem = fileProblem('https://example.test/a.mp4', load as unknown as typeof fetch);
    await vi.advanceTimersByTimeAsync(6000);
    expect(explainPlaybackError(await problem).title).toMatch(/نرسیدیم/);
  });

  const unsupported = { code: 4, message: 'PipelineStatus::DEMUXER_ERROR_COULD_NOT_OPEN' };

  it('reports the reason found, asking once however often the element is polled', async () => {
    vi.useFakeTimers();
    const onError = vi.fn();
    const findProblem = vi.fn(async () => 'Response code: 404');
    const stop = observeWebVideoError({ getVideo: () => fake, onError, pollMs: 100, findProblem });
    await vi.advanceTimersByTimeAsync(500);
    expect(findProblem).toHaveBeenCalledOnce();
    expect(onError).toHaveBeenLastCalledWith('Response code: 404');
    stop();
  });
  const fake = fakeVideo({ error: unsupported, src: 'https://example.test/a.mp4' });

  it('keeps the codec error for a file that is there, and decode errors are not looked up', async () => {
    vi.useFakeTimers();
    const onError = vi.fn();
    const findProblem = vi.fn(async () => null);
    let stop = observeWebVideoError({ getVideo: () => fake, onError, findProblem });
    await vi.advanceTimersByTimeAsync(0);
    expect(onError).toHaveBeenLastCalledWith(`MEDIA_ERR_SRC_NOT_SUPPORTED: ${unsupported.message}`);
    stop();
    findProblem.mockClear();
    stop = observeWebVideoError({ getVideo: () => fakeVideo({ error: { code: 3, message: '' }, src: 'https://example.test/a.mp4' }), onError, findProblem });
    expect(onError).toHaveBeenLastCalledWith('MEDIA_ERR_DECODE');
    expect(findProblem).not.toHaveBeenCalled();
    stop();
  });

  it('drops an answer that arrives after the player closed', async () => {
    vi.useFakeTimers();
    const onError = vi.fn();
    observeWebVideoError({ getVideo: () => fake, onError, findProblem: async () => 'Response code: 404' })();
    await vi.advanceTimersByTimeAsync(0);
    expect(onError).not.toHaveBeenCalled();
  });
});

describe('observeWebVideoError (#60)', () => {
  it('reports an error that already happened before mounting the observer', () => {
    vi.useFakeTimers();
    const video = fakeVideo({ error: { code: 4, message: '' }, src: 'https://example.test/bad.mkv' });
    const onError = vi.fn();

    const stop = observeWebVideoError({ getVideo: () => video, onError });
    expect(onError).toHaveBeenCalledWith('MEDIA_ERR_SRC_NOT_SUPPORTED');
    stop();
  });

  it('reports an error event fired after mount and clears on recovery', () => {
    vi.useFakeTimers();
    const video = fakeVideo({ src: 'https://example.test/bad.mkv' });
    const onError = vi.fn();

    const stop = observeWebVideoError({ getVideo: () => video, onError });
    expect(onError).not.toHaveBeenCalled();

    video.error = { code: 4, message: 'DEMUXER_ERROR_COULD_NOT_OPEN' };
    video.emit('error');
    expect(onError).toHaveBeenLastCalledWith('MEDIA_ERR_SRC_NOT_SUPPORTED: DEMUXER_ERROR_COULD_NOT_OPEN');

    video.error = null;
    video.readyState = 4;
    video.emit('canplay');
    expect(onError).toHaveBeenLastCalledWith(null);
    stop();
  });

  it('catches a video element that appears on a later tick', () => {
    vi.useFakeTimers();
    let current: WebVideoLike | null = null;
    const onError = vi.fn();

    const stop = observeWebVideoError({ getVideo: () => current, onError, pollMs: 200 });
    expect(onError).not.toHaveBeenCalled();

    current = fakeVideo({ error: { code: 4, message: '' }, src: 'https://example.test/bad.mkv' });
    vi.advanceTimersByTime(200);
    expect(onError).toHaveBeenCalledWith('MEDIA_ERR_SRC_NOT_SUPPORTED');
    stop();
  });

  it('falls back when NETWORK_NO_SOURCE persists without a MediaError object', () => {
    vi.useFakeTimers();
    const video = fakeVideo({ networkState: 3, readyState: 0, src: 'https://example.test/bad.mkv' });
    const onError = vi.fn();

    const stop = observeWebVideoError({ getVideo: () => video, onError, pollMs: 250, noSourceTicks: 3 });
    expect(onError).not.toHaveBeenCalled();
    vi.advanceTimersByTime(500);
    expect(onError).toHaveBeenCalledWith('MEDIA_ERR_SRC_NOT_SUPPORTED');
    stop();
  });

  it('wires VideoView ref and observeWebVideoError in player.tsx', () => {
    const player = readFileSync('src/app/player.tsx', 'utf8');
    expect(player).toContain('observeWebVideoError');
    expect(player).toContain('<VideoView ref={videoViewRef}');
    expect(player).toContain("effectiveStatus === 'error'");
  });
});
