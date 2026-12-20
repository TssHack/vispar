import { describe, expect, it } from 'vitest';
import { describeAudio, findAudio, getPlaybackChoice, migrateChoices, playbackChoices, rememberPlayback } from '../src/player/choices';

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
    expect(migrateChoices({ a: null, b: { rate: 90 }, c: { rate: 1.5, audio: { language: 4 } }, d: { audio: { language: 'fa', label: '' } } })).toEqual({
      c: { rate: 1.5 },
      d: { audio: { language: 'fa', label: '' } },
    });
  });
});
