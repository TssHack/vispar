import { describe, expect, it } from 'vitest';

import { blockText, httpRangeFetcher, readMkvIndex, readMkvTrack, readVint } from '@/lib/subtitles/mkv';
import { linesFromText } from '@/lib/subtitles/parse';

import { buildMkv, type Line } from './helpers/mkv';

const fetcherOf = (file: Uint8Array) => {
  const calls: [number, number][] = [];
  const f = async (a: number, b: number) => {
    calls.push([a, b]);
    return file.slice(a, Math.min(b + 1, file.length));
  };
  return Object.assign(f, { calls });
};

describe('readVint', () => {
  it('reads sizes above 2^31 (an 860 MB film) without overflowing', () => {
    const v = readVint(new Uint8Array([0x01, 0, 0, 0, 0x33, 0x45, 0x67, 0x89]), 0)!;
    expect(v.value).toBe(0x33456789);
    expect(readVint(new Uint8Array([0x09, 0, 0, 0, 0]), 0)!.value).toBe(2 ** 32);
  });
  it('treats an all-ones size as unknown', () => {
    expect(readVint(new Uint8Array([0x01, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff]), 0)!.value).toBe(Infinity);
  });
});

describe('reading an embedded subtitle over range requests', () => {
  const lines: Line[] = [
    { time: 57841, text: '‫« خوب زندگی کردن بهترین انتقامه -\n‫یه یارویی »', duration: 5738 },
    { time: 63579, text: '« انتقام بهترین انتقامه »', duration: 1324 },
    { time: 64903, text: '<i>« آلمان - یک سال قبل »</i>', duration: 3153, group: true },
  ];

  it('finds the text track, its language and the index', async () => {
    const file = buildMkv({ lines, name: 'ValaMovie.Com' });
    const index = await readMkvIndex(fetcherOf(file));
    expect(typeof index).toBe('object');
    if (typeof index !== 'object') return;
    expect(index.tracks).toEqual([{ number: 3, format: 'srt', language: 'per', name: 'ValaMovie.Com', isDefault: true, isForced: false }]);
    expect(index.cues[3]).toHaveLength(3);
  });

  it('reads every line with its time, from SimpleBlock and BlockGroup, without the markup and bidi marks', async () => {
    const file = buildMkv({ lines });
    const fetchRange = fetcherOf(file);
    const index = await readMkvIndex(fetchRange);
    if (typeof index !== 'object') throw new Error(index);
    const cues = await readMkvTrack(fetchRange, index, index.tracks[0]!);
    expect(cues.map((c) => [c.start, Math.round(c.end * 1000) / 1000, c.lines])).toEqual([
      [57.841, 63.579, ['« خوب زندگی کردن بهترین انتقامه -', 'یه یارویی »']],
      [63.579, 64.903, ['« انتقام بهترین انتقامه »']],
      [64.903, 68.056, ['« آلمان - یک سال قبل »']],
    ]);
  });

  it('downloads only small ranges, never the whole file', async () => {
    const file = buildMkv({ lines });
    const fetchRange = fetcherOf(file);
    const index = await readMkvIndex(fetchRange);
    if (typeof index !== 'object') throw new Error(index);
    await readMkvTrack(fetchRange, index, index.tracks[0]!);
    for (const [a, b] of fetchRange.calls) expect(b - a).toBeLessThanOrEqual(128 * 1024);
  });

  it('decodes a Windows-1256 track and ASS dialogue', async () => {
    const cp1256 = new Uint8Array([0xd3, 0xe1, 0xc7, 0xe3]); // "سلام"
    const file = buildMkv({ lines: [{ time: 1000, text: cp1256, duration: 900 }] });
    const fr = fetcherOf(file);
    const index = await readMkvIndex(fr);
    if (typeof index !== 'object') throw new Error(index);
    expect((await readMkvTrack(fr, index, index.tracks[0]!))[0]!.lines).toEqual(['سلام']);

    const ass = buildMkv({ codec: 'S_TEXT/ASS', lines: [{ time: 2000, text: '0,0,Default,,0,0,0,,{\\an8}سطر اول\\Nسطر, دوم', duration: 900 }] });
    const fa = fetcherOf(ass);
    const ai = await readMkvIndex(fa);
    if (typeof ai !== 'object') throw new Error(ai);
    expect(ai.tracks[0]!.format).toBe('ass');
    expect((await readMkvTrack(fa, ai, ai.tracks[0]!))[0]!.lines).toEqual(['سطر اول', 'سطر, دوم']);
  });

  it('reports a file whose index has no subtitle entries (ffmpeg-style cues)', async () => {
    expect(await readMkvIndex(fetcherOf(buildMkv({ lines, cueSubtitles: false })))).toBe('no-index');
  });

  it('reports a file without a text track, and a file that is not Matroska', async () => {
    expect(await readMkvIndex(fetcherOf(buildMkv({ lines, codec: 'S_HDMV/PGS' })))).toBe('no-text-track');
    expect(await readMkvIndex(fetcherOf(new Uint8Array([0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70])))).toBe('not-mkv');
  });

  it('reads the lines around the playback position first', async () => {
    const many: Line[] = Array.from({ length: 30 }, (_, i) => ({ time: (i + 1) * 10_000, text: `خط ${i}`, duration: 1000 }));
    const file = buildMkv({ lines: many });
    const fr = fetcherOf(file);
    const index = await readMkvIndex(fr);
    if (typeof index !== 'object') throw new Error(index);
    const seen: number[] = [];
    await readMkvTrack(fr, index, index.tracks[0]!, { from: 200, concurrency: 1, onProgress: (c) => seen.push(c.length) });
    const firstBlock = fr.calls.findIndex(([a]) => a > 0 && a < file.length - 2000 && a > 200);
    const firstAt = fr.calls[firstBlock + 2]?.[0] ?? 0;
    // The first block fetched after the index belongs to the line at 200 s, not the one at 10 s.
    expect(firstAt).toBeGreaterThan(index.segmentStart + index.cues[3]![15]!.cluster);
    expect(seen.at(-1)).toBe(30);
  });
});

describe('a line lost to a failed request (#86)', () => {
  it('is read again once the others are in, instead of missing for the whole film', async () => {
    const lines: Line[] = [
      { time: 1000, text: 'first', duration: 900 },
      { time: 1800, text: 'quick reply', duration: 500 },
      { time: 2200, text: 'third', duration: 900 },
    ];
    const file = buildMkv({ lines });
    const ok = fetcherOf(file);
    const index = await readMkvIndex(ok);
    if (typeof index !== 'object') throw new Error(index);
    const target = index.cues[3]![1]!;
    const at = index.segmentStart + target.cluster + 5 + target.relative;
    let failures = 0;
    // The second line's first request fails (a stall while the video buffers), the next one works.
    const flaky = async (a: number, b: number) => {
      if (a === at && failures++ === 0) throw new Error('timeout');
      return ok(a, b);
    };
    const cues = await readMkvTrack(flaky, index, index.tracks[0]!);
    expect(cues.map((c) => c.lines[0])).toEqual(['first', 'quick reply', 'third']);
  });
});

describe('blockText', () => {
  it('ignores a block of another track at the same position', () => {
    const block = new Uint8Array([0xa3, 0x88, 0x81, 0, 0, 0x80, 1, 2, 3, 4]);
    expect(blockText(block, 3)).toBeNull();
  });
});

describe('linesFromText', () => {
  it('keeps only the text of an ASS Dialogue line', () => {
    expect(linesFromText('Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,سلام\\Nدنیا', 'ass')).toEqual(['سلام', 'دنیا']);
  });
});

describe('httpRangeFetcher', () => {
  it('refuses a server that ignores Range instead of downloading the whole film', async () => {
    const realFetch = globalThis.fetch;
    let cancelled = false;
    globalThis.fetch = (async () => ({ status: 200, body: { cancel: async () => void (cancelled = true) } })) as unknown as typeof fetch;
    try {
      await expect(httpRangeFetcher('http://x.test/a.mkv')(0, 10)).rejects.toThrow(/range/);
      expect(cancelled).toBe(true);
    } finally {
      globalThis.fetch = realFetch;
    }
  });
});

describe('retrying', () => {
  it('survives a stalled or dropped request', async () => {
    const { retrying } = await import('@/lib/subtitles/mkv');
    let calls = 0;
    const flaky = async () => {
      calls++;
      if (calls < 3) throw new Error('timeout');
      return new Uint8Array([1]);
    };
    expect(await retrying(flaky, 3, 1)(0, 1)).toEqual(new Uint8Array([1]));
    expect(calls).toBe(3);
  });
  it('does not retry a server that refuses Range', async () => {
    const { retrying, RangeRefused } = await import('@/lib/subtitles/mkv');
    let calls = 0;
    const refuse = async (): Promise<Uint8Array> => {
      calls++;
      throw new RangeRefused(200);
    };
    await expect(retrying(refuse, 3, 1)(0, 1)).rejects.toThrow(/range/);
    expect(calls).toBe(1);
  });
});
