import { readFileSync } from 'node:fs';
import { describe, it, expect } from 'vitest';
import { alternatives, carryOver, diagnostic, failureKind, recovery } from '../src/player/recovery';

const file = (url: string, quality = '720p') => ({ id: 1, url, type: 'mp4', quality });
const a = file('a');
const b = file('b');
const c = file('c', '480p');
const high = file('high', '1080p');
const trailer = file('trailer.mp4');
const unknown = file('unknown', '');

describe('moving between a trailer and its film', () => {
  const state = { position: 2700, resumed: true, audio: { language: 'fa', label: 'Persian' } };
  const fresh = { position: 0, resumed: false, audio: undefined };

  it('keeps the place and the sound between two files of the film', () => {
    expect(carryOver(a, c, state)).toBe(state);
    expect(carryOver(a, a, state)).toBe(state);
  });

  it('starts the trailer at its beginning, and lets the film find its own position again', () => {
    expect(carryOver(a, trailer, state)).toEqual(fresh);
    expect(carryOver(file('d', 'تیزر'), a, { position: 40, resumed: true })).toEqual(fresh);
  });

  it('gives a trailer no place to save to or resume from', () => {
    const player = readFileSync('src/app/player.tsx', 'utf8');
    expect(player).toMatch(/const key = type && !\(current && isTrailer\(current\)\) \? progressKey/);
    expect(player).toMatch(/const save = useCallback\(\(\) => \{\s+if \(!key \|\|/);
    expect(player).toContain('...carryOver(current, source, {');
  });
});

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
