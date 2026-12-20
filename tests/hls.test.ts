import { afterEach, describe, expect, it, vi } from 'vitest';
import { attachHls, needsHls } from '../src/player/hls.web';

const engine = vi.hoisted(() => ({
  attachMedia: vi.fn(),
  loadSource: vi.fn(),
  destroy: vi.fn(),
  on: vi.fn(),
  supported: true,
  load: vi.fn(),
  loader: vi.fn(),
}));

vi.mock('hls.js', () => ({
  default: class {
    static isSupported = () => engine.supported;
    static Events = { ERROR: 'error' };
    static DefaultConfig = { loader: class { load(...args: unknown[]) { engine.load(...args); } } };
    constructor(config: { loader: unknown }) { engine.loader(config.loader); return engine; }
  },
}));

afterEach(() => {
  vi.clearAllMocks();
  vi.unstubAllGlobals();
  engine.supported = true;
});

describe('HLS web adapter', () => {
  const video = {} as HTMLVideoElement;

  it('uses MSE on Electron and resolves relative segments against the original playlist', async () => {
    vi.stubGlobal('document', { location: { protocol: 'app:' }, createElement: () => ({ canPlayType: () => 'maybe' }) });
    expect(needsHls()).toBe(true);
    const url = 'http://movies.example/show/main.m3u8';
    const route = (input: string) => 'app://vispar/_media?u=' + encodeURIComponent(input);
    const stop = attachHls(video, url, vi.fn(), route);
    await vi.dynamicImportSettled();
    const Loader = engine.loader.mock.calls[0][0];
    const loader = new Loader();
    const onSuccess = vi.fn();
    loader.load({ url }, {}, { onSuccess });
    const [request, , callbacks] = engine.load.mock.calls[0];
    expect(request.url).toBe(route(url));
    callbacks.onSuccess({ url: request.url }, {}, request, {});
    expect(new URL('001.ts', onSuccess.mock.calls[0][0].url).href).toBe('http://movies.example/show/001.ts');
    stop();
  });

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
