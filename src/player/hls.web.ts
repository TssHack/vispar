export function needsHls() {
  return typeof document !== 'undefined' && !document.createElement('video').canPlayType('application/vnd.apple.mpegurl');
}

export function attachHls(video: HTMLVideoElement, url: string, fail: (message: string) => void) {
  let stopped = false;
  let instance: import('hls.js').default | undefined;
  void import('hls.js').then(({ default: Hls }) => {
    if (stopped) return;
    if (!Hls.isSupported()) {
      fail('HLS unsupported');
      return;
    }
    const hls = new Hls({ capLevelToPlayerSize: true });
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
