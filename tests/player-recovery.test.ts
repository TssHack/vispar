import { describe, it, expect } from 'vitest';
import { alternatives, diagnostic, failureKind, recovery } from '../src/player/recovery';

const file = (url: string, quality = '720p') => ({ id: 1, url, type: 'mp4', quality });
const a = file('a');
const b = file('b');
const c = file('c', '480p');
const high = file('high', '1080p');
const trailer = file('trailer.mp4');
const unknown = file('unknown', '');

describe('playback recovery', () => {
  it('retries transient errors once and then changes URL, with a hard stop', () => {
    expect(recovery(a, [b], [], 'MEDIA_ERR_NETWORK')).toBe(a);
    expect(recovery(a, [b], ['a'], 'Network timeout')).toBe(b);
    expect(recovery(b, [c], ['a', 'a'], 'Network timeout')).toBeNull();
    expect(recovery(b, [a], ['a'], 'MEDIA_ERR_DECODE')).toBeNull();
  });

  it('prefers another copy at the same resolution before stepping down', () => {
    expect(recovery(a, [c, high, b], [], '403')).toBe(b);
    expect(recovery(a, [c, high], [], 'MEDIA_ERR_DECODE')).toBe(c);
    expect(recovery(a, [unknown, high], [], '404')).toBeNull();
    expect(recovery(unknown, [high], [], '404')).toBeNull();
  });

  it('does not retry a permanent HTTP error wrapped in a network error', () => {
    expect(failureKind('networkError manifestLoadError 404')).toBe('source');
    expect(failureKind('networkError manifestLoadError 503')).toBe('network');
  });

  it('does not substitute trailers, duplicate URLs, empty URLs or failed files', () => {
    expect(alternatives(a, [a, b, b, c, trailer, file(''), file('d', 'تیزر')], ['c'])).toEqual([b]);
    expect(alternatives(trailer, [a], [])).toEqual([]);
  });

  it('never copies raw source, quality or error text into diagnostics', () => {
    const report = diagnostic('web', file('https://secret/movie.mp4?token=secret', '720p secret'), 'network https://secret', 2, 45.9);
    expect(report).toBe('Vispar web\nerror=network\nformat=mp4\nresolution=720\nattempt=2\nposition=45');
  });
});
