import { afterEach, describe, expect, it, vi } from 'vitest';
import { attachHls, needsHls } from '../src/player/hls.web';

const engine = vi.hoisted(() => ({
  attachMedia: vi.fn(),
  loadSource: vi.fn(),
  destroy: vi.fn(),
  on: vi.fn(),
  supported: true,
}));

vi.mock('hls.js', () => ({
  default: class {
    static isSupported = () => engine.supported;
    static Events = { ERROR: 'error' };
    constructor() { return engine; }
  },
}));

afterEach(() => {
  vi.clearAllMocks();
  vi.unstubAllGlobals();
  engine.supported = true;
});

describe('HLS web adapter', () => {
  const video = {} as HTMLVideoElement;

  it('keeps native playback when available', () => {
    const canPlayType = vi.fn().mockReturnValue('maybe');
    vi.stubGlobal('document', { createElement: () => ({ canPlayType }) });
    expect(needsHls()).toBe(false);
    canPlayType.mockReturnValue('');
    expect(needsHls()).toBe(true);
  });

  it('ignores a late import after navigation', async () => {
    const stop = attachHls(video, 'test.m3u8', vi.fn());
    stop();
    await vi.dynamicImportSettled();
    expect(engine.attachMedia).not.toHaveBeenCalled();
  });

  it('surfaces fatal errors only and releases the engine on replacement', async () => {
    const fail = vi.fn();
    const stop = attachHls(video, 'test.m3u8', fail);
    await vi.dynamicImportSettled();
    expect(engine.loadSource).toHaveBeenCalledWith('test.m3u8');
    expect(engine.attachMedia).toHaveBeenCalledWith(video);
    const emit = engine.on.mock.calls[0][1];
    emit('error', { fatal: false });
    expect(fail).not.toHaveBeenCalled();
    const fatal = { fatal: true, type: 'networkError', details: 'manifestLoadError', response: { code: 404 } };
    emit('error', fatal);
    expect(fail).toHaveBeenCalledWith('networkError manifestLoadError 404');
    stop();
    emit('error', fatal);
    expect(fail).toHaveBeenCalledTimes(1);
    expect(engine.destroy).toHaveBeenCalledOnce();
  });

  it('fails explicitly without MediaSource support', async () => {
    engine.supported = false;
    const fail = vi.fn();
    const stop = attachHls(video, 'test.m3u8', fail);
    await vi.dynamicImportSettled();
    expect(fail).toHaveBeenCalledWith('HLS unsupported');
    expect(engine.attachMedia).not.toHaveBeenCalled();
    stop();
  });
});
