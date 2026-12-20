// Native video players handle HLS directly.
export const needsHls = () => false;
export function attachHls(_video: HTMLVideoElement, _url: string, _fail: (message: string) => void, _route?: (url: string) => string) {
  return () => {};
}
