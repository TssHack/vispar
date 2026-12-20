import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';

import { describe, expect, it, vi } from 'vitest';

const { relayMedia } = createRequire(import.meta.url)('../desktop/relay.js');

const request = (range?: string) => new Request('https://app.example/_media', { headers: range ? { range } : {} });

describe('desktop media relay', () => {
  it('is the only one the shell has', () => {
    const main = readFileSync('desktop/main.js', 'utf8');
    expect(main).toContain("const { relayMedia } = require('./relay');");
    expect(main).not.toContain('function relayMedia');
  });

  it.each([
    'http://0.0.0.0/a.mp4',
    'http://0/a.mp4',
    'http://127.0.0.1/a.mp4',
    'http://192.168.1.1/a.mp4',
    'http://[::]/a.mp4',
    'http://[::1]/a.mp4',
    'http://[::ffff:127.0.0.1]/a.mp4',
    'http://[fd00::1]/a.mp4',
    'http://[fe80::1]/a.mp4',
    'http://localhost./a.mp4',
    'http://router/a.mp4',
    'file:///etc/passwd',
    '',
    null,
  ])('never asks for %s', async (target) => {
    const fetch = vi.fn();
    expect((await relayMedia(fetch, request(), target)).status).toBe(403);
    expect(fetch).not.toHaveBeenCalled();
  });

  it('passes a public file on with its range and labels Matroska as WebM', async () => {
    const fetch = vi.fn(async () => new Response('film', { status: 206, headers: { 'content-range': 'bytes 0-3/9', 'content-type': 'video/x-matroska' } }));
    const answer = await relayMedia(fetch, request('bytes=0-3'), 'http://files.example/a.mkv?key=1');
    expect(fetch).toHaveBeenCalledWith('http://files.example/a.mkv?key=1', expect.objectContaining({ headers: { Range: 'bytes=0-3' } }));
    expect([answer.status, answer.headers.get('content-range'), answer.headers.get('content-type')]).toEqual([206, 'bytes 0-3/9', 'video/webm']);
    expect(await answer.text()).toBe('film');
  });

  it('answers 502 when the server cannot be reached', async () => {
    const fetch = vi.fn(async () => Promise.reject(new Error('refused')));
    expect((await relayMedia(fetch, request(), 'http://files.example/a.mp4')).status).toBe(502);
  });
});
