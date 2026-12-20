import { describe, expect, it, vi } from 'vitest';
import { enterFullscreen } from '../src/player/fullscreen';

describe('fullscreen in a browser', () => {
  it('prefers the page, which keeps the shared controls', () => {
    const page = { requestFullscreen: vi.fn(() => Promise.reject(new Error('denied'))) };
    const video = { webkitEnterFullscreen: vi.fn() };
    expect(enterFullscreen(page, video)).toBe(true);
    expect(page.requestFullscreen).toHaveBeenCalledOnce();
    expect(video.webkitEnterFullscreen).not.toHaveBeenCalled();
  });

  it('uses the video where elements cannot go fullscreen, even when it is not ready', () => {
    const video = { webkitEnterFullscreen: vi.fn(() => { throw new Error('InvalidStateError'); }) };
    expect(enterFullscreen({}, video)).toBe(true);
    expect(video.webkitEnterFullscreen).toHaveBeenCalledOnce();
  });

  it('reports a browser that offers neither', () => {
    expect(enterFullscreen({}, {})).toBe(false);
    expect(enterFullscreen({}, null)).toBe(false);
  });
});
