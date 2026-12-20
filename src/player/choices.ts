import type { Source } from '@/api/types';
import { isTrailer } from '@/lib/containers';
import { createPersistedStore } from '@/lib/persist';
import { appPlatform } from '@/lib/platform';
import { pickSource } from '@/lib/sources';
import { getSettings } from '@/settings/store';

/** Enough to find the same sound again in another file or in another engine's track list. */
export type AudioChoice = { language: string; label: string };
/** What the viewer chose for a title. A series has one entry for all of its episodes. */
export type PlaybackChoice = { audio?: AudioChoice; rate?: number; quality?: string };
export type PlaybackChoices = Record<string, PlaybackChoice>;

type Track = { language?: string; label?: string; name?: string };

const MAX_ENTRIES = 300;

/** Containers and engines name one language in different ways: two letters, three letters, or a word. */
const LANGUAGES: [string, RegExp][] = [
  ['fa', /^(fa|fas|per)\b|farsi|persian|فارسی|پارسی/i],
  ['en', /^(en|eng)\b|english|انگلیسی/i],
  ['ar', /^(ar|ara)\b|arabic|عربی/i],
  ['tr', /^(tr|tur)\b|turkish|ترکی/i],
  ['ko', /^(ko|kor)\b|korean|کره.?ای/i],
  ['ja', /^(ja|jpn)\b|japanese|ژاپنی/i],
  ['hi', /^(hi|hin)\b|hindi|هندی/i],
  ['zh', /^(zh|zho|chi)\b|chinese|چینی/i],
  ['fr', /^(fr|fra|fre)\b|french|فرانسوی/i],
  ['de', /^(de|deu|ger)\b|german|آلمانی/i],
  ['es', /^(es|spa)\b|spanish|اسپانیایی/i],
  ['it', /^(it|ita)\b|italian|ایتالیایی/i],
  ['ru', /^(ru|rus)\b|russian|روسی/i],
];

const textOf = (track: Track) => (track.name || track.label || '').trim();

function languageOf(track: Track): string {
  // The tag first: a name such as "English (Persian dub)" mentions two languages.
  const tag = (track.language ?? '').trim();
  for (const value of [tag, textOf(track)]) {
    const known = LANGUAGES.find(([, pattern]) => pattern.test(value));
    if (known) return known[0];
  }
  return /^(|und|unknown|null|none)$/i.test(tag) ? '' : tag.toLowerCase().split(/[-_]/)[0]!;
}

export const describeAudio = (track: Track): AudioChoice => ({ language: languageOf(track), label: textOf(track) });

/**
 * The track that matches an earlier choice, or null to leave the file's own default alone. Returns an
 * element of `tracks` itself: native players only accept their own objects.
 */
export function findAudio<T extends Track>(tracks: readonly T[], choice: AudioChoice): T | null {
  const same = tracks.filter((t) => !choice.language || languageOf(t) === choice.language);
  const named = choice.label ? same.find((t) => textOf(t) === choice.label) : undefined;
  return named ?? (choice.language ? (same[0] ?? null) : null);
}

const isRate = (v: unknown): v is number => typeof v === 'number' && v >= 0.25 && v <= 3;

export function migrateChoices(saved: unknown): PlaybackChoices {
  if (!saved || typeof saved !== 'object' || Array.isArray(saved)) return {};
  const out: PlaybackChoices = {};
  for (const [key, value] of Object.entries(saved as Record<string, PlaybackChoice | null>)) {
    const audio = value?.audio;
    const choice: PlaybackChoice = {};
    if (audio && typeof audio.language === 'string' && typeof audio.label === 'string') choice.audio = { language: audio.language, label: audio.label };
    if (isRate(value?.rate)) choice.rate = value.rate;
    if (value?.quality && typeof value.quality === 'string') choice.quality = value.quality;
    if (choice.audio || choice.rate || choice.quality) out[key] = choice;
  }
  return out;
}

export const playbackChoices = createPersistedStore<PlaybackChoices>('vispar.playback', {}, migrateChoices);

export const getPlaybackChoice = (key: string | null): PlaybackChoice => (key ? (playbackChoices.get()[key] ?? {}) : {});

export function rememberPlayback(key: string | null, patch: PlaybackChoice): void {
  if (!key) return;
  playbackChoices.set((all) => {
    // Inserted again at the end, so the oldest entries are the ones dropped.
    const { [key]: previous, ...rest } = all;
    const entries = Object.entries({ ...rest, [key]: { ...previous, ...patch } });
    return Object.fromEntries(entries.slice(-MAX_ENTRIES));
  });
}

/** Remembers the quality picked by hand. A trailer says nothing about the film. */
export function rememberQuality(key: string | null, source: Source): void {
  if (source.quality && !isTrailer(source)) rememberPlayback(key, { quality: source.quality });
}

/** The file to play when none was asked for: like the one picked by hand for this title, or else the default quality. */
export function sourceFor(key: string | null, sources: Source[]): Source | null {
  return pickSource(sources, getSettings().defaultQuality, { platform: appPlatform(), like: getPlaybackChoice(key).quality });
}
