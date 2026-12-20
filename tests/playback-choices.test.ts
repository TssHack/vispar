import { readFileSync } from 'node:fs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { describeAudio, findAudio, getPlaybackChoice, migrateChoices, playbackChoices, rememberPlayback, rememberQuality, sourceFor } from '../src/player/choices';

const settings = vi.hoisted(() => ({ defaultQuality: 'best' }));
vi.mock('@/settings/store', () => ({ getSettings: () => settings }));
vi.mock('@/lib/platform', () => ({ appPlatform: () => 'android' }));

const fa = { id: '1', language: 'fa', label: 'Persian' };
const en = { id: '2', language: 'en', label: 'English' };

describe('finding the same sound again', () => {
  it.each([
    { language: 'per', label: 'Track 1' },
    { language: 'fas', label: '' },
    { language: 'fa-IR', label: 'x' },
    { language: 'und', label: 'دوبله فارسی' },
    { language: '', label: 'Farsi 5.1' },
  ])('recognises Persian as $language / $label', (track) => {
    expect(findAudio([en, track], describeAudio(fa))).toBe(track);
    expect(findAudio([en, fa], describeAudio(track))).toBe(fa);
  });

  it('prefers the same name within a language', () => {
    const main = { language: 'en', label: 'Main' };
    const commentary = { language: 'eng', label: 'Commentary' };
    expect(findAudio([main, commentary], describeAudio(commentary))).toBe(commentary);
    expect(findAudio([main, commentary], { language: 'en', label: 'Other' })).toBe(main);
  });

  it('trusts the tag over a name that mentions another language', () => {
    expect(describeAudio({ language: 'eng', label: 'English (Persian subtitles)' }).language).toBe('en');
  });

  it('leaves the default alone when nothing matches', () => {
    expect(findAudio([en], describeAudio(fa))).toBeNull();
    expect(findAudio([], describeAudio(fa))).toBeNull();
    // Two unnamed tracks without a language cannot be told apart.
    expect(findAudio([{ language: 'und', label: '1' }, { language: 'und', label: '2' }], { language: '', label: '3' })).toBeNull();
    expect(findAudio([{ language: 'und', label: '1' }, { language: 'und', label: '2' }], { language: '', label: '2' })?.label).toBe('2');
  });

  it('keeps languages outside the table', () => {
    expect(findAudio([en, { language: 'swe', label: 'a' }], describeAudio({ language: 'swe', label: 'b' }))?.language).toBe('swe');
  });
});

describe('remembering a title', () => {
  it('keeps sound and speed apart and ignores playback without a title', () => {
    rememberPlayback('serie:1', { rate: 1.25 });
    rememberPlayback('serie:1', { audio: describeAudio(fa) });
    rememberPlayback(null, { rate: 2 });
    expect(getPlaybackChoice('serie:1')).toEqual({ rate: 1.25, audio: { language: 'fa', label: 'Persian' } });
    expect(getPlaybackChoice('serie:2')).toEqual({});
    expect(getPlaybackChoice(null)).toEqual({});
  });

  it('stays bounded and drops the oldest titles first', () => {
    for (let i = 0; i < 305; i++) rememberPlayback(`movie:${i}`, { rate: 1 });
    rememberPlayback('movie:10', { rate: 2 });
    rememberPlayback('movie:999', { rate: 1 });
    expect(Object.keys(playbackChoices.get())).toHaveLength(300);
    expect(getPlaybackChoice('movie:10').rate).toBe(2);
    expect(getPlaybackChoice('movie:5').rate).toBeUndefined();
  });

  it('drops damaged values', () => {
    expect(migrateChoices(null)).toEqual({});
    expect(migrateChoices([1])).toEqual({});
    expect(migrateChoices({ a: null, b: { rate: 90 }, c: { rate: 1.5, audio: { language: 4 }, quality: 720 }, e: { quality: '720p' }, d: { audio: { language: 'fa', label: '' } } })).toEqual({
      c: { rate: 1.5 },
      e: { quality: '720p' },
      d: { audio: { language: 'fa', label: '' } },
    });
  });
});

describe('the quality of the next episode', () => {
  const file = (quality: string, url = quality) => ({ id: 1, type: 'mkv', quality, url: `https://example.org/${encodeURIComponent(url)}.mkv` });
  const episode = [file('1080p'), file('720p'), file('480p')];
  const KEY = 'serie:700';
  beforeEach(() => {
    settings.defaultQuality = 'best';
    playbackChoices.set({});
  });

  it('is the default until the viewer picks another one', () => {
    expect(sourceFor(KEY, episode)?.quality).toBe('1080p');
    rememberQuality(KEY, episode[1]!);
    expect(sourceFor(KEY, episode)?.quality).toBe('720p');
    expect(sourceFor('serie:701', episode)?.quality).toBe('1080p');
    expect(sourceFor(null, episode)?.quality).toBe('1080p');
  });

  it('follows the choice upwards too', () => {
    settings.defaultQuality = '480';
    rememberQuality(KEY, episode[0]!);
    expect(sourceFor(KEY, episode)?.quality).toBe('1080p');
  });

  it('steps down to the nearest one when the next episode lacks it', () => {
    rememberQuality(KEY, episode[1]!);
    expect(sourceFor(KEY, [file('1080p'), file('480p')])?.quality).toBe('480p');
    expect(sourceFor(KEY, [file('1080p')])?.quality).toBe('1080p');
  });

  it('tells two files of one resolution apart by their label', () => {
    const both = [file('1080 دوبله'), file('720 دوبله'), file('720 زیرنویس')];
    rememberQuality(KEY, both[2]!);
    expect(sourceFor(KEY, both)).toBe(both[2]);
    expect(sourceFor(KEY, [file('1080p'), file('720 x265')])?.quality).toBe('720 x265');
  });

  it('keeps the default for a label without a resolution that is gone', () => {
    settings.defaultQuality = '720';
    rememberQuality(KEY, file('خودکار'));
    expect(sourceFor(KEY, episode)?.quality).toBe('720p');
  });

  it('is not changed by a trailer', () => {
    rememberQuality(KEY, episode[1]!);
    rememberQuality(KEY, file('تیزر'));
    expect(sourceFor(KEY, episode)?.quality).toBe('720p');
  });

  it('is remembered from the quality menu alone, never after an automatic change', () => {
    const player = readFileSync('src/app/player.tsx', 'utf8');
    expect(player.split('rememberQuality(titleKey')).toHaveLength(2);
    expect(player.slice(player.indexOf("menu === 'quality'"))).toContain('rememberQuality(titleKey, s)');
    expect(player).toContain('const src = sourceFor(titleKey, ctx.next.sources)');
  });
});
