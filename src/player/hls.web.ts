import type { LoaderCallbacks, LoaderConfiguration, LoaderContext } from 'hls.js';

export function needsHls() {
  // Electron advertises native HLS even when playback stalls at the first frame.
  return typeof document !== 'undefined' && (document.location?.protocol === 'app:' ||
    !document.createElement('video').canPlayType('application/vnd.apple.mpegurl'));
}

export function attachHls(video: HTMLVideoElement, url: string, fail: (message: string) => void, route = (url: string) => url) {
  let stopped = false;
  let instance: import('hls.js').default | undefined;
  void import('hls.js').then(({ default: Hls }) => {
    if (stopped) return;
    if (!Hls.isSupported()) {
      fail('HLS unsupported');
      return;
    }
    // Resolve child playlists, segments and keys relative to the upstream manifest.
    // Only the transport should see the relay URL.
    class MediaLoader extends Hls.DefaultConfig.loader {
      load(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>) {
        const target = route(context.url);
        if (target === context.url) return super.load(context, config, callbacks);
        super.load({ ...context, url: target }, config, {
          ...callbacks,
          onSuccess: (response, stats, _, details) =>
            callbacks.onSuccess({ ...response, url: context.url }, stats, context, details),
        });
      }
    }
    const hls = new Hls({ capLevelToPlayerSize: true, loader: MediaLoader });
    instance = hls;
    hls.on(Hls.Events.ERROR, (_, data) => {
      if (!stopped && data.fatal) fail([data.type, data.details, data.response?.code].join(' '));
    });
    hls.loadSource(url);
    hls.attachMedia(video);
  }).catch(() => {
    if (!stopped) fail('HLS module load failed');
  });
  return () => {
    stopped = true;
    instance?.destroy();
  };
}
