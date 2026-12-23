import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

import { describe, expect, it, vi } from 'vitest';

const device = vi.hoisted(() => ({ width: 0, height: 0, density: 'normal', platform: { OS: 'android', isTV: false } }));
vi.mock('react-native', () => ({ Platform: device.platform, useWindowDimensions: () => device }));
// The hook that finds what is playing asks for a film and the seasons of a series.
const answers = vi.hoisted(() => ({ poster: undefined as unknown, seasons: undefined as unknown }));
vi.mock('@/api/hooks', () => ({ usePoster: () => ({ data: answers.poster }), useSeasons: () => ({ data: answers.seasons }) }));
vi.mock('react', async (original) => ({ ...(await original<object>()), useMemo: (make: () => unknown) => make() }));
vi.mock('@/settings/store', async (original) => ({ ...(await original<object>()), useSetting: () => device.density }));
vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));

import { createRotation, endpointsFor, type Endpoint } from '@/api/endpoints';
import { parsePosterList, parseReleases, parseSearch, parseSeasons } from '@/api/parse';
import { lookUp } from '@/api/lookup';
import { playablePosters, playableSeasons } from '@/api/playable';
import type { GithubRelease, Poster, ReleaseAsset, Season, Source } from '@/api/types';
import { activeCount, applyFilters, EMPTY_FILTERS, optionsFrom, type Filters } from '@/filters/filters';
import { loadsMore, pageFailed, searchesOn } from '@/filters/paging';
import { buildBackup, mergeLibrary, parseBackup } from '@/lib/backup';
import { useLayout } from '@/hooks/useLayout';
import { containerOf, isTrailer } from '@/lib/containers';
import { parseDescription } from '@/lib/description';
import { faClock, faNum, faScore, faVersion, faYear, isStreamOnly, joinMeta, qualityLabel, qualityRank, setDigitStyle, shortQuality } from '@/lib/format';
import { gridMetrics } from '@/lib/gridLayout';
import { libraryMetrics } from '@/lib/libraryLayout';
import { keepPlace, keepSlide, toSlide, type Slides } from '@/lib/keepPlace';
import { addRecent, migrateRecent, normalizeSearch, removeRecent } from '@/lib/recentSearches';
import { clampSeason, locateEpisode, nextUp } from '@/lib/seasons';
import { similarTo } from '@/lib/similar';
import { pickSource, sortSources } from '@/lib/sources';
import { setSubtitleChoice, subtitleKey, subtitleStore, type SubtitleChoice, type SubtitleLibrary } from '@/lib/subtitles/store';
import { canResume, continueWatching, findSaved, history, isFinished, lastEpisodeMark, libraryStore, progressKey, saveProgress, toggleFavorite, type EpisodeRef, type Library, type Progress } from '@/library/store';
import { describeAudio, findAudio, migrateChoices, playbackChoices, rememberPlayback, type PlaybackChoices } from '@/player/choices';
import { needsScreen } from '@/player/awake';
import { backStep, hideDelay } from '@/player/controls';
import { alternatives, diagnostic, failureKind, recovery } from '@/player/recovery';
import { usePlayContext } from '@/player/usePlayContext';
import { timeAgo } from '@/lib/timeAgo';
import { decodeSubtitleBytes } from '@/lib/subtitles/encoding';
import { sidecarCandidates } from '@/lib/subtitles/load';
import { readMkvIndex, readMkvTrack } from '@/lib/subtitles/mkv';
import { cuesAt, linesFromText, nextCueChange, parseSubtitles, subtitleHint } from '@/lib/subtitles/parse';
import { planSidecar, withoutDeadLink, type ProbeInput } from '@/lib/subtitles/plan';
import { isPersianTrack, pickTrack, subtitleLinkFrom, trackLabel, type TrackInfo } from '@/lib/subtitles/tracks';
import { explainPlaybackError } from '@/lib/playbackError';
import { liftLabel, liftPx, stepLift, SUBTITLE_LIFTS, type SubtitleLift } from '@/lib/subtitlePosition';
import { titleMetrics } from '@/lib/titleLayout';
import { railMetrics, tvHeroHeight, tvHeroTitleSize } from '@/lib/tvLayout';
import { cleanQuery, compactText, fallbackPlans, matchCached, normalizeWords, rankResults, startsAtWordBoundary, titleMatches } from '@/search/query';
import { splitCompound } from '@/search/split';
import { migrateSettings } from '@/settings/store';
import { isAppPage, noticesFor, offerUpdate, parseFeed, type Notice, type ServerRelease } from '@/notices/feed';
import { diffEpisodes, pickSeries } from '@/notifications/episodes';
import { cleanNotes } from '@/update/notes';
import { isCutOff, shouldProbe, statusFor } from '@/net/connectivity-rules';
import { autoOpenKeyForBootUpdate, getBootSteps, isBootWaitingForUpdate, shouldTriggerBootUpdateCheck } from '@/update/boot';
import { compareVersions, findUpdate, hasOwnFile, parseVersion, pickAsset } from '@/update/version';

import { buildMkv, el, s, u, type Line } from './helpers/mkv';

/**
 * The Android app in Kotlin (native-android) has its own copy of these rules. The answers of this copy
 * are kept in files, and the Kotlin tests must give the same ones. When a rule changes here, this test
 * fails until the files are written again (`UPDATE_GOLDEN=1 npx vitest run tests/native-golden.test.ts`),
 * and then the Kotlin tests fail until that copy follows.
 */
const ROOT = join(__dirname, '../native-android/core/src');
const GOLDEN = join(ROOT, 'test/resources/golden');
const WRITE = process.env.UPDATE_GOLDEN === '1';

type Case = { fn: string; args: unknown[]; out: unknown };
const cases = <A extends unknown[]>(fn: string, run: (...args: A) => unknown, inputs: A[]): Case[] => inputs.map((args) => ({ fn, args, out: run(...args) ?? null }));

function keep(path: string, text: string) {
  if (WRITE) {
    mkdirSync(join(path, '..'), { recursive: true });
    writeFileSync(path, text);
  }
  expect(readFileSync(path, 'utf8').replace(/\r\n/g, '\n')).toBe(text);
}
const golden = (name: string, list: Case[]) => {
  expect(list.length).toBeGreaterThan(5);
  keep(join(GOLDEN, `${name}.json`), `[\n${list.map((c) => JSON.stringify(c)).join(',\n')}\n]\n`);
};

const source = (quality: string, url = 'https://cdn.test/film.mkv', type = 'mkv', id = 1): Source => ({ id, quality, type, url });
let nextId = 1;
const poster = (title: string, o: Partial<Poster> = {}): Poster => ({
  id: nextId++, type: 'movie', title, description: '', year: 2020, imdb: 7.1, rating: 0, duration: null, image: '', cover: '', genres: [], country: [], sources: [source('1080p')], ...o,
});

const raw = [
  { id: 1, type: 'movie', title: 'Dune', description: 'نام اصلی: Dune', year: 2021, imdb: 8, rating: '4.5', duration: ' 2h ', image: 'i', cover: 'c', genres: [{ id: 3, title: 'درام' }, 'bad', { title: 7 }], country: [{ id: '2', title: 'آمریکا', image: 'f' }], sources: [{ id: 9, quality: '1080p', type: 'mkv', url: 'https://a.test/x.mkv' }, { quality: '720p' }] },
  { id: '12', title: 5, year: '1999', imdb: 'N/A', duration: 'null', sources: 'x' },
  { id: '0x10', title: null, imdb: ' 6.7 ', year: '', duration: 'n/a' },
  { id: 0, title: 'no id' }, { title: 'missing id' }, null, 'text', 4, [1],
  { id: 7, type: 'serie', title: 'S', duration: 90, imdb: '1e1', rating: '.5', year: '+2001' },
  { id: 8, type: 'other', title: true, imdb: 'Infinity', rating: '12abc' },
];

describe('answers the Kotlin app must give too', () => {
  it('reading the catalogue', () => {
    const seasons = [
      { id: 1, title: 'فصل ۱', episodes: [{ id: 5, title: 'ق ۱', description: 'd', duration: '45m', image: 'i', sources: [{ id: 1, url: 'https://a.test/1.mp4' }] }, { id: 6, title: 'خالی', sources: [] }, { id: 7, sources: [{ url: 'https://a.test/tizer/1.mp4' }] }] },
      { id: 2, title: 'فصل ۲', episodes: [{ id: 8, sources: [{ url: ' https://a.test/2.mkv' }] }] },
      { id: 3, title: 'خالی', episodes: [] }, { title: 'بی‌شناسه' }, 3,
    ];
    const releases = [
      { tag_name: 'v2.7.1', name: '', body: 'n', html_url: 'h', published_at: 'p', draft: false, prerelease: false, assets: [{ name: 'a.apk', browser_download_url: 'u', size: 5 }, { name: '', browser_download_url: 'u' }, 'x'] },
      { tag_name: '', name: 'x' }, { tag_name: 'v3', name: 'Three', draft: true, prerelease: true },
    ];
    // The old fields of the first .apk are not used by the Kotlin app.
    const plainReleases = (v: unknown) => parseReleases(v).map(({ apkUrl: _u, apkSize: _s, ...r }) => r);
    const notices = [
      poster('بروز رسانی برنامه'), poster('آپدیت جدید'), poster('نسخه‌ی جدید ویسپار'), poster('دانلود اپلیکیشن'), poster('Update آپدیت'), poster('فیلم', { description: '<b>سلام</b> کاربران عزیز' }),
      poster('فیلم', { description: 'سلام. نام اصلی: X' }), poster('فیلم', { description: 'قابل توجه همراهان' }), poster('فایل', { sources: [source('x', 'https://a.test/app.apk?x=1')] }), poster('فقط تیزر', { sources: [source('تیزر')] }),
      poster('بی‌فایل', { sources: [] }), poster('سریال', { type: 'serie', sources: [] }), poster('ftp', { sources: [source('1080', 'ftp://a')] }), poster('سالم', { sources: [source('720', ' HTTPS://a.test/v.mp4 ')] }),
    ];
    golden('catalogue', [
      ...cases('parsePosters', (v: unknown, t: 'movie' | 'serie') => parsePosterList(v, t), [[raw, 'movie'], [raw, 'serie'], [{}, 'movie'], [null, 'movie']]),
      ...cases('parseSearch', parseSearch, [[{ posters: raw }], [raw], [{ error: 1 }]]),
      ...cases('parseSeasons', parseSeasons, [[seasons], ['x']]),
      ...cases('parseReleases', plainReleases, [[releases], [{ message: 'rate limit' }]]),
      ...cases('playablePosters', playablePosters, [[notices]]),
      ...cases('playableSeasons', playableSeasons, [[parseSeasons(seasons)]]),
    ]);
  });

  it('servers', () => {
    const [own, shared]: Endpoint[] = [{ base: 'https://own.test/api', key: 'k' }, { base: 'https://public.test/api', key: '' }];
    /** Steps: a server that failed or worked, or the time to move to. The order after each step. */
    const rotation = (steps: (['failed' | 'worked', number] | ['at', number])[]) => {
      let clock = 1000;
      const r = createRotation([own!, shared!], () => clock);
      return steps.map(([what, n]) => {
        if (what === 'at') clock = n;
        else r[what]([own!, shared!][n]!);
        return r.order().map((e) => e.base);
      });
    };
    const min = 60_000;
    golden('servers', [
      ...cases('endpointsFor', (base: string | null, key: string | null) => endpointsFor({ base: base ?? undefined, key: key ?? undefined }, 'https://public.test/api/', false), [[null, null], ['https://own.test/api/', null], ['https://own.test/api//', ' key '], ['https://PUBLIC.test/other', 'key'], ['  ', 'key'], ['own.test', 'key']]),
      ...cases('rotation', rotation, [
        [[['failed', 0], ['at', 2 * min], ['at', 4 * min]]],
        [[['failed', 0], ['failed', 0], ['at', 4 * min], ['failed', 0], ['at', 8 * min], ['at', 11 * min], ['worked', 0]]],
        [[['worked', 1], ['at', 5000], ['worked', 0], ['failed', 0], ['failed', 1]]],
        [[['worked', 0], ['at', 5000], ['worked', 1], ['failed', 0], ['failed', 1], ['at', 200 * min]]],
        [Array.from({ length: 9 }, (_, i) => [['failed', 0], ['at', (i + 1) * 100 * min]] as [['failed', number], ['at', number]]).flat()],
      ]),
    ]);
  });

  it('numbers, qualities and files', () => {
    const qualities = ['1080p', '1080 زیرنویس', '720x265 زیرنویس', '4K', '4k HDR', '2160', '480', '360p', 'تیزر', '', '  ', 'BluRay', 'HD 720', '10800', '۱۰۸۰'];
    const urls: [string, string][] = [['https://a.test/x.mkv', 'mp4'], ['https://a.test/x.MP4?t=1.mkv', ''], ['https://a.test/download.php?file=a', 'mkv'], ['https://a.test/stream/123', ' M3U8 '], ['https://a.test/stream/123', 'application/x-m3u8'], ['https://a.test/x.ts', ''], ['https://a.test/x.verylongext', ''], ['https://a.test/x%2Emkv', ''], ['https://a.test/x%zz.mkv', ''], ['https://a.test/%D9%81%DB%8C%D9%84%D9%85.avi#t', ''], ['https://a.b/x', ''], ['https://a.test/teaser/x.mp4', ''], ['https://a.test/tizer/x.m3u8?x', '']];
    const film = [source('480', 'https://a.test/1.mkv', '', 1), source('1080 زیرنویس', 'https://a.test/2.mkv', '', 2), source('1080 دوبله', 'https://a.test/3.m3u8', '', 3), source('720p', 'https://a.test/4.mp4', '', 4), source('تیزر 2160', 'https://a.test/5.mp4', '', 5), source('نامشخص', 'https://a.test/6.mkv', '', 6)];
    const trailers = [source('تیزر', 'https://a.test/5.mp4'), source('trailer 720', 'https://a.test/6.mp4')];
    const latin = <A extends unknown[]>(run: (...a: A) => unknown) => (en: boolean, ...a: A) => {
      setDigitStyle(en ? 'en' : 'fa');
      const out = run(...a);
      setDigitStyle('fa');
      return out;
    };
    const both = <T,>(list: T[]) => [false, true].flatMap((en) => list.map((x): [boolean, T] => [en, x]));
    golden('format', [
      ...cases('num', latin((v: string) => faNum(v)), both(['12', '8.1', '1.2.3', '۱۲٫۵', 'فصل 2', '', '3.', '.5', '٣'])),
      ...cases('version', latin(faVersion), both(['2.0.0', 'v2.7.1', 'V3', 'beta'])),
      ...cases('clock', latin(faClock), both([0, 59, 60, 249.9, 3599.99, 3600, 3725, 36000, -5])),
      ...cases('score', latin(faScore), both([8.1, 7, 0, -1, 6.25, 6.35, 8.449, 10, 0.04, 1.005])),
      ...cases('timeAgo', latin(timeAgo), both([-5, 0, 29_999, 30_000, 89_999, 90_000, 59.4 * 60_000, 59.5 * 60_000, 89 * 60_000, 90 * 60_000, 23.4 * 3_600_000, 23.5 * 3_600_000, 36 * 3_600_000, 400 * 86_400_000])),
      ...cases('year', latin(faYear), both([2024, 0, -3])),
      ...cases('joinMeta', (parts: (string | null)[]) => joinMeta(...parts), [[['a', '', null, 'b']], [[]]]),
      ...cases('qualityRank', qualityRank, qualities.map((q): [string] => [q])),
      ...cases('qualityLabel', qualityLabel, qualities.map((q): [string] => [q])),
      ...cases('shortQuality', shortQuality, qualities.map((q): [string] => [q])),
      ...cases('containerOf', containerOf, urls.map(([url, type]): [Source] => [source('', url, type)])),
      ...cases('isStreamOnly', isStreamOnly, urls.map(([url, type]): [Source] => [source('', url, type)])),
      ...cases('isTrailer', isTrailer, [...urls.map(([url, type]): [Source] => [source('', url, type)]), ...film.map((s): [Source] => [s])]),
      ...cases('sortSources', sortSources, [[film], [trailers], [[]]]),
      ...cases('pickSource', (list: Source[], pref: 'best' | '2160' | '1080' | '720' | '480', like: string | null) => pickSource(list, pref, { platform: 'android', like: like ?? undefined }), [
        ...(['best', '2160', '1080', '720', '480'] as const).map((p): [Source[], typeof p, null] => [film, p, null]),
        [film, 'best', '1080 دوبله'], [film, 'best', '720 دوبله'], [film, '480', '1080'], [film, 'best', 'نامشخص'], [film, 'best', 'دوبله'], [trailers, 'best', null], [[], 'best', null], [[source('2160'), source('1440')], '720', null],
      ]),
    ]);
  });

  it('episodes', () => {
    const list: Season[] = [[11, 12, 13], [21], []].map((ids, i) => ({ id: i + 1, title: `s${i}`, episodes: ids.map((id) => ({ id, title: '', description: '', duration: null, image: '', sources: [] })) }));
    const at = (seasonIndex: number, episodeIndex: number, finished: boolean, episodeId?: number) => ({ seasonIndex, episodeIndex, finished, ...(episodeId === undefined ? {} : { episodeId }) });
    golden('seasons', [
      ...cases('clampSeason', clampSeason, [[0, 3], [5, 3], [-1, 3], [2, 0]]),
      ...cases('locateEpisode', (l: Season[], ref: ReturnType<typeof at>) => Object.values(locateEpisode(l, ref)), [[list, at(0, 0, false, 21)], [list, at(0, 1, false, 99)], [list, at(1, 0, false, 0)], [list, at(1, 0, false)]]),
      ...cases('nextUp', nextUp, [[list, null], [list, at(0, 1, false)], [list, at(0, 1, true)], [list, at(0, 2, true)], [list, at(1, 0, true)], [list, at(0, 0, true, 13)], [list, at(4, 4, false)], [[], null], [[list[2]!], at(0, 0, false)]]),
    ]);
  });

  it('search', () => {
    const titles = ['Hit Man', 'Hitman', 'Hit-Man: Agent 47', 'Spider-Man', 'The Amazing Spider-Man 2', 'The Elephant Man', 'I Play Rocky', 'Fast & Furious', 'Fast X', 'Avengers: Endgame', 'John Wick', 'John Wick: Chapter 4', 'The Batman', 'Batman', 'Amélie', 'خانه کاغذی', 'خانه‌ی کاغذی', 'علی', 'مُحَمَّد', 'Up', 'It', 'سال ۱۴۰۴', 'Brooklyn Nine-Nine', 'WALL·E', 'Mr. Robot', ''];
    const known = titles.map((t, i) => poster(t, { id: 100 + i, year: 2000 + i, description: i % 7 === 0 ? 'a story about dune and hitman' : '' }));
    const queries = ['hit man', 'hitman', 'hit-man', 'spiderman', 'spider man', 'iplay', 'antman', 'fast and furious', 'tom & jerry', 'avengers: endgame', 'avengers endgame', 'john wick 4', 'batman 2013', 'johnwick', 'amelie', 'خانه‌کاغذی', 'خانه كاغذي', 'علي', 'محمد', 'up', 'i', '', '  ', "don't look up", '24/7', 'who?', '1404', '۱۴۰۴', 'mr. robot', 'brooklyn99', 'the man', 'a man', 'gameofthrones', 'incepton', 'WallE', 'x-men', 'dune', 'and', 'sand land', 'I am', '\u200fdune\u200e', 'nine nine nine'];
    const tokens = ['iplay', 'spiderman', 'gameofthrones', 'johnwick', 'bettercallsaul', 'incepton', 'inception', 'iPlay', 'brooklyn99', '24hours', '1st', '3rdrock', 'XMen', 'HTTPServer', 'abc', 'a b', 'thequickbrownfox', 'zzzzzzzz', 'godfather', 'moneyheist', 'theboys', 'breakingbad', 'prisonbreak', 'squidgame', 'peakyblinders', ' iplay ', 'ab12cd'];
    golden('search', [
      // Written once: the cases below search in this list.
      { fn: 'known', args: [known.map((p) => [p.id, p.title, p.year, p.description])], out: known.length },
      ...cases('cleanQuery', cleanQuery, queries.map((q): [string] => [q])),
      ...cases('compactText', compactText, [...titles, ...queries].map((q): [string] => [q])),
      ...cases('normalizeWords', normalizeWords, [...titles, ...queries].map((q): [string] => [q])),
      ...cases('splitCompound', splitCompound, tokens.map((t): [string] => [t])),
      ...cases('startsAtWordBoundary', startsAtWordBoundary, titles.flatMap((t) => ['spiderman', 'antman', 'iplay', 'man'].map((q): [string, string] => [t, q]))),
      ...cases('titleMatches', titleMatches, titles.flatMap((t) => ['hit man', 'the man', 'john wick 4', 'خانه کاغذی'].map((q): [string, string] => [t, q]))),
      ...cases('fallbackPlans', (q: string, count: number) => fallbackPlans(q, known.slice(0, count)).map((p) => ({ query: p.query, filterTitle: !!p.filterTitle })), queries.flatMap((q) => [0, 1, 6].map((n): [string, number] => [q, n]))),
      ...cases('matchCached', (q: string) => matchCached(known, q).map((p) => p.id), queries.map((q): [string] => [q])),
      ...cases('rankResults', (q: string) => rankResults([...known, known[3]!], q).map((p) => p.id), queries.map((q): [string] => [q])),
    ]);
    const tiers = [...readFileSync(join(__dirname, '../src/search/split.ts'), 'utf8').matchAll(/cost: ([\d.]+),\s*words:\s*'([^']+)'/g)];
    expect(tiers).toHaveLength(4);
    keep(join(ROOT, 'main/resources/split-words.txt'), tiers.map((t) => `${t[1]}\t${t[2]!.split(' ').filter(Boolean).join(' ')}\n`).join(''));
  });

  it('filters', () => {
    const g = (...t: string[]) => t.map((title, id) => ({ id, title }));
    const c = (...t: string[]) => t.map((title, id) => ({ id, title, image: '' }));
    const list = [
      poster('a', { id: 1, year: 2024, imdb: 8.2, genres: g('درام', 'اکشن'), country: c('آمریکا') }), poster('b', { id: 2, year: 0, imdb: 0, genres: g('اکشن', ''), country: c('ایران') }),
      poster('c', { id: 3, year: 1999, imdb: 9, genres: g('کمدی'), sources: [source('720p')] }), poster('d', { id: 4, year: 2019, imdb: 6, type: 'serie', sources: [], genres: g('درام'), country: c('ایران', 'آمریکا') }), poster('e', { id: 5, year: 2024, imdb: 8.2, sources: [source('2160p')] }),
    ];
    const f = (o: Partial<Filters>): Filters => ({ ...EMPTY_FILTERS, ...o });
    const states = [0, 1, 2, 3, 4, 5, 6, 7].map((n): Parameters<typeof loadsMore> => [{ hasNextPage: !!(n & 1), isFetchingNextPage: !!(n & 2), isFetchNextPageError: !!(n & 4) }]);
    // Alphabetical order comes from the system's own collation, so it is compared on a device instead.
    const all = [f({}), f({ genres: ['درام'] }), f({ countries: ['ایران'] }), f({ decades: [2020, 1990] }), f({ minImdb: 8 }), f({ quality: '1080' }), f({ quality: '2160', genres: ['اکشن'] }), f({ sort: 'imdb' }), f({ sort: 'yearDesc' }), f({ sort: 'yearAsc' }), f({ genres: ['درام', 'کمدی'], minImdb: 6, sort: 'imdb' })];
    golden('filters', [
      ...cases('applyFilters', (l: Poster[], x: Filters) => applyFilters(l, x).map((p) => p.id), all.map((x): [Poster[], Filters] => [list, x])),
      ...cases('activeCount', activeCount, all.map((x): [Filters] => [x])),
      ...cases('optionsFrom', optionsFrom, [[list], [[]]]),
      ...cases('pageFailed', pageFailed, states),
      ...cases('loadsMore', loadsMore, states),
      ...cases('searchesOn', searchesOn, states.flatMap(([q]) => [[true, 3, 2], [true, 24, 2], [true, 23, 14], [true, 0, 15], [false, 0, 1]].map(([filtering, found, pages]) => [q, { filtering, found, pages }] as Parameters<typeof searchesOn>))),
    ]);
  });

  it('the library and its backup', () => {
    const at = <A extends unknown[]>(run: (...a: A) => unknown) => (now: number, ...a: A) => {
      vi.useFakeTimers();
      vi.setSystemTime(now);
      try {
        return run(...a);
      } finally {
        vi.useRealTimers();
      }
    };
    const on = <A extends unknown[]>(change: (...a: A) => unknown) => (library: Library, ...a: A) => {
      libraryStore.set(library);
      change(...a);
      return libraryStore.get();
    };
    const film = poster('فیلم', { id: 1, genres: [{ id: 2, title: 'درام' }], duration: '2h' });
    const serie = poster('سریال', { id: 1, type: 'serie', sources: [] });
    const saved = ({ rating: _r, ...p }: Poster) => p;
    const ep = (episodeId: number, episodeIndex = 0): EpisodeRef => ({ seasonIndex: 0, episodeIndex, episodeId, title: `ق ${episodeId}` });
    const entry = (p: Poster, position: number, updatedAt: number, episode?: EpisodeRef): Progress => ({ key: progressKey(p.type, p.id, episode?.episodeId), poster: saved(p), position, duration: 6000, updatedAt, ...(episode ? { episode } : {}) });
    const of = (...list: Progress[]): Library['progress'] => Object.fromEntries(list.map((p) => [p.key, p]));
    const empty: Library = { favorites: [], progress: {} };
    const some: Library = {
      favorites: [{ poster: saved(film), addedAt: 5 }, { poster: saved(serie), addedAt: 9 }],
      progress: of(entry(film, 900.5, 10), entry(serie, 5990, 20, ep(7)), entry(serie, 40, 30, ep(8, 1)), entry(poster('سه', { id: 3 }), 5, 40), entry(poster('چهار', { id: 4 }), 3000, 30)),
    };
    const small = (id: number) => poster('', { id, sources: [] });
    const full: Library = { favorites: [], progress: of(...Array.from({ length: 300 }, (_, i) => entry(small(1000 + i), 100, (i * 7) % 300))) };
    const text = (v: unknown) => JSON.stringify(v);
    const good = { app: 'vispar', kind: 'library', version: 1, favorites: [{ poster: { id: 1, type: 'movie', title: 'x', sources: [{ url: 'http://evil' }], genres: [{ id: 1, title: 'a' }, { id: 'x' }], junk: 1, rating: 3 }, addedAt: 4 }, { poster: { id: 2, type: 'film', title: 'y' } }, 'z', { poster: { id: 3, type: 'serie', title: '' } }], progress: { a: { poster: { id: 1, type: 'movie', title: 'x' }, position: 1, duration: 2, episode: { seasonIndex: 1, episodeIndex: 2, episodeId: 3 } }, b: { poster: { id: 1, type: 'movie', title: 'x' }, position: 1, duration: 0 }, c: 5, d: { poster: { id: 1, type: 'movie', title: 'x' }, position: 1, duration: 9, updatedAt: 'x', episode: { seasonIndex: 1 } } } };
    const newer: Library = { favorites: [{ poster: saved(poster('نو', { id: 50 })), addedAt: 7 }, some.favorites[0]!], progress: of(entry(film, 1200, 99), entry(serie, 100, 1, ep(8, 1)), entry(poster('نو', { id: 50 }), 77, 5)) };
    const shape = ({ library, ...counts }: ReturnType<typeof mergeLibrary>) => ({ ...counts, favorites: library.favorites, keys: Object.keys(library.progress).sort(), film: library.progress['movie:1'] ?? null });
    golden('library', [
      ...cases('progressKey', (t: 'movie' | 'serie', id: number, e: number | null) => progressKey(t, id, e ?? undefined), [['movie', 5, null], ['serie', 5, 7], ['serie', 5, 0]]),
      ...cases('isFinished', isFinished, [[{ position: 95, duration: 100 }], [{ position: 5000, duration: 6000 }], [{ position: 5881, duration: 6000 }], [{ position: 5, duration: 0 }], [{ position: 0, duration: 100 }]] as [Progress][]),
      ...cases('canResume', canResume, [[{ position: 30, duration: 6000 }], [{ position: 31, duration: 6000 }], [{ position: 5990, duration: 6000 }]] as [Progress][]),
      ...cases('toggleFavorite', at(on(toggleFavorite)), [[77, empty, film], [77, some, film], [77, some, poster('نو', { id: 9 })], [77, some, { ...serie, id: 2 }]]),
      ...cases('saveProgress', at(on((p: Poster, episode: EpisodeRef | null, position: number, duration: number) => saveProgress({ poster: p, position, duration, ...(episode ? { episode } : {}) }))), [[88, empty, film, null, 12.5, 6000], [88, some, film, null, 100, 6000], [88, some, serie, ep(8, 1), 100, 1500], [88, some, film, null, 5, 0]]),
      { fn: 'saveProgressFull', args: [300, 999], out: Object.keys((at(on(() => saveProgress({ poster: film, position: 9, duration: 6000 })))(999, full) as Library).progress).sort() },
      ...cases('continueWatching', (l: Library) => continueWatching(l.progress).map((p) => p.key), [[some], [empty], [newer]]),
      ...cases('history', (l: Library) => history(l.progress).map((p) => p.key), [[some], [empty]]),
      ...cases('lastEpisode', (l: Library, id: number) => { const m = lastEpisodeMark(l.progress, id); return m ? JSON.parse(m) : null; }, [[some, 1], [some, 2], [newer, 1]]),
      ...cases('findSaved', (l: Library, t: 'movie' | 'serie', id: number) => { libraryStore.set(l); return findSaved(t, id)?.title ?? null; }, [[some, 'movie', 1], [some, 'movie', 4], [some, 'serie', 4], [some, 'serie', 1]]),
      ...cases('buildBackup', (l: Library, now: number) => JSON.parse(buildBackup(l, now)), [[some, 5], [empty, 6]]),
      ...cases('parseBackup', parseBackup, [[''], ['  '], ['{'], ['[]'], ['5'], [text({ app: 'x' })], [text({ ...good, version: 2 })], [text(good)], [` ${text(good)}\n`], [text({ app: 'vispar', kind: 'library', version: 1 })]]),
      ...cases('mergeLibrary', (a: Library, b: Library) => shape(mergeLibrary(a, b)), [[some, newer], [newer, some], [empty, some], [some, empty], [some, some]]),
    ]);
  });

  it('settings and choices', () => {
    const plain = (v: unknown) => {
      const { externalPlayer: _e, junk: _j, ...s } = migrateSettings(v) as unknown as Record<string, unknown>;
      return s;
    };
    const tracks = [{ language: 'eng', label: 'English (Persian dub)' }, { language: 'per', label: 'Track 2' }, { language: 'und', label: 'دوبله فارسی' }, { language: 'pt-BR', label: 'Português' }, { language: '', label: '' }, { language: 'fa', label: ' دوبله ' }];
    const many = <V,>(n: number, value: V): Record<string, V> => Object.fromEntries(Array.from({ length: n }, (_, i) => [`k${i}`, value]));
    const remember = (all: PlaybackChoices, key: string, patch: object) => { playbackChoices.set(all); rememberPlayback(key, patch); return Object.entries(playbackChoices.get()); };
    const rememberSubtitle = (all: SubtitleLibrary, key: string, patch: SubtitleChoice) => { subtitleStore.set(all); setSubtitleChoice(key, patch); return Object.entries(subtitleStore.get()); };
    golden('settings', [
      ...cases('readSettings', plain, [[null], [{}], ['x'], [[]], [{ externalPlayer: true }], [{ externalPlayer: true, playerMode: 'vlc' }], [{ externalPlayer: false }], [{ accent: 'teal', density: 'large', digits: 'en', reduceMotion: true, home: { genres: false }, junk: 5 }],
        [{ skipSeconds: 20, playbackEngine: 'x', videoFit: 'zoom', subtitlesEnabled: 'yes', subtitleLanguage: 'de', subtitleSize: 5, subtitleBackground: null, subtitleLift: 15, subtitleAutoProbe: 1 }], [{ skipSeconds: 30, playbackEngine: 'vlc', videoFit: 'cover', subtitleLift: 40, subtitleSize: 'lg', subtitleBackground: 'none', subtitleLanguage: 'auto', downloaderMode: 'adm', defaultQuality: '720', notifyNotices: false }]]),
      ...cases('describeAudio', describeAudio, tracks.map((t): [typeof t] => [t])),
      ...cases('findAudio', (l: typeof tracks, c: { language: string; label: string }) => { const t = findAudio(l, c); return t ? l.indexOf(t) : -1; }, [[tracks, { language: 'fa', label: 'دوبله' }], [tracks, { language: 'fa', label: 'x' }], [tracks, { language: 'en', label: '' }], [tracks, { language: 'ja', label: 'Track 2' }], [tracks, { language: '', label: 'Track 2' }], [tracks, { language: '', label: '' }], [tracks, { language: 'pt', label: '' }]]),
      ...cases('readPlaybackChoices', migrateChoices, [[null], [[1]], [{ a: { rate: 1.5 }, b: { rate: 9 }, c: null, d: { audio: { language: 'fa', label: 'x' }, quality: '' }, e: { audio: { language: 'fa' } }, f: { quality: '720', rate: '1' } }]]),
      ...cases('rememberPlayback', remember, [[{ a: { rate: 2 }, b: { quality: '480' } }, 'a', { quality: '720' }], [{}, 'x', { rate: 1.25 }]]),
      { fn: 'rememberPlaybackFull', args: [300, 'new'], out: remember(many(300, { rate: 2 }), 'new', { rate: 1 }).map(([k]) => k).slice(0, 2) },
      ...cases('rememberSubtitle', rememberSubtitle, [[{ a: { language: 'fa' }, b: { off: true } }, 'a', { offsetMs: 500 }], [{}, 'x', { url: 'https://a.test/x.srt' }]]),
      ...cases('normalizeSearch', normalizeSearch, [['  علي   كبير '], ['خانه\u200cکاغذی'], ['a\u00a0b'], ['']]),
      ...cases('addRecent', addRecent, [[['dune', 'علی'], 'علي'], [['dune'], 'DUNE '], [['a1', 'a2', 'a3', 'a4', 'a5', 'a6', 'a7', 'a8'], 'new'], [['x1'], 'a'], [[], '  ']]),
      ...cases('removeRecent', removeRecent, [[['dune', 'علی'], 'علي'], [['dune'], 'x']]),
      ...cases('readRecent', migrateRecent, [[['b2', 'a1', 5, 'B2', '']], [{ list: ['x1'] }], [null], ['x']]),
    ]);
  });

  it('window sizes and what keeps its place', () => {
    const grid = (...a: Parameters<typeof layout>) => {
      layout(...a);
      return gridMetrics(useLayout());
    };
    const library = (...a: Parameters<typeof layout>) => {
      layout(...a);
      return libraryMetrics(useLayout());
    };
    const title = (...a: Parameters<typeof layout>) => {
      layout(...a);
      return titleMetrics(useLayout());
    };
    const layout = (width: number, height: number, tv: boolean, density: string) => {
      Object.assign(device, { width, height, density });
      device.platform.isTV = tv;
      const l = useLayout();
      return [l.bp, l.gutter, l.posterWidth, l.cardWidth];
    };
    const windows: [number, number][] = [[320, 568], [360, 800], [411, 914], [599, 960], [600, 960], [800, 1280], [899, 600], [900, 600], [1280, 800], [1366, 1024], [1920, 1080], [2560, 1440]];
    const heights = [360, 480, 540, 639, 640, 720, 1080].map((h): [number] => [h]);
    const [a, b, c, d, e] = ['a', 'b', 'c', 'd', 'e'].map((t) => poster(t)) as [Poster, Poster, Poster, Poster, Poster];
    const other = { ...a, type: 'serie' as const };
    const slides = (items: Poster[], index: number, latest = items): Slides<Poster> => ({ items, index, latest });
    const answer = (s: Slides<Poster>) => [s.items.map((p) => p.id), s.index, s.latest.map((p) => p.id)];
    const every = windows.flatMap(([w, h]) => ['compact', 'normal', 'large'].flatMap((x): [number, number, boolean, string][] => [[w, h, false, x], [w, h, true, x]]));
    golden('layout', [
      ...cases('layout', layout, every),
      ...cases('gridMetrics', grid, every),
      ...cases('libraryMetrics', library, every),
      ...cases('titleMetrics', title, [...windows, [699, 900], [700, 900], [960, 540], [1000, 700], [2700, 1500], [4000, 2000]].flatMap(([w, h]) => [[w!, h!, false, 'normal'], [w!, h!, true, 'normal']] as [number, number, boolean, string][])),
      ...cases('railMetrics', railMetrics, heights.flatMap(([h]) => [1, 5, 6, 9].map((n): [number, number] => [h, n]))),
      ...cases('tvHeroHeight', tvHeroHeight, heights),
      ...cases('tvHeroTitleSize', tvHeroTitleSize, heights),
      ...cases('keepPlace', (shown: Poster[], next: Poster[], inside: boolean) => keepPlace(shown, next, inside).map((p) => [p.type, p.id]), [
        [[a, b], [c, a, b], true], [[a, b], [c, a, b], false], [[], [a], true], [[a, b], [], true], [[a, b], [other, b], true], [[a, b, c], [d, c, e], true],
      ]),
      ...cases('keepSlide', (shown: Slides<Poster>, latest: Poster[]) => answer(keepSlide(shown, latest)), [
        [slides([a, b, c], 1), [d, a, b]], [slides([a, b, c], 1), [d, e]], [slides([], 0), [a]], [slides([a], 3), [b, a]], [slides([a, b], 0), [other, a]], [slides([a, b], 1, [c]), [b]],
      ]),
      ...cases('toSlide', (shown: Slides<Poster>, n: number) => answer(toSlide(shown, n)), [
        [slides([a, b, c], 0), 2], [slides([a, b, c], 0, [d, b, a]), 1], [slides([a, b], 0, [d, e]), 1], [slides([a, b], 0), 9],
      ]),
    ]);
  });

  it('title pages', async () => {
    const g = (...t: string[]) => t.map((title, id) => ({ id, title }));
    const p = (id: number, o: Partial<Poster> = {}) => poster(`t${id}`, { id, ...o });
    const known = [
      p(1, { genres: g('درام', 'اکشن'), imdb: 7 }), p(2, { genres: g('درام'), imdb: 9 }), p(3, { genres: g('اکشن', 'درام', 'کمدی'), imdb: 5 }), p(4, { genres: g('کمدی'), imdb: 9 }), p(5, { genres: g('درام'), imdb: 9 }),
      p(1, { type: 'serie', genres: g('درام', 'اکشن'), sources: [] }), p(6, { genres: [] }), p(7, { genres: g('اکشن', 'اکشن'), imdb: 1 }), ...Array.from({ length: 18 }, (_, i) => p(100 + i, { genres: g('ترسناک'), imdb: i % 5 })),
    ];
    type Find = [type: 'movie' | 'serie', id: number, title: string | null, found: Poster[] | null, pages: (Poster[] | null)[], maxPages: number];
    /** null stands for a request that fails. */
    const answer = (list: Poster[] | null | undefined) => {
      if (list === null) throw new Error('network');
      return list ?? [];
    };
    const find = (...[type, id, title, found, pages, maxPages]: Find) =>
      lookUp({ type, id, title: title ?? undefined, search: async () => answer(found), list: async (n) => answer(pages[n]), maxPages }).then((x) => x?.title ?? null, () => 'failed');
    const pages = [[p(1), p(2)], [p(3)], [], [p(4)]];
    const finds: Find[] = [
      ['movie', 9, 'x', [p(9)], pages, 10], ['movie', 9, 'x', [p(9, { type: 'serie' })], pages, 10], ['movie', 3, null, null, pages, 10], ['movie', 3, ' ', null, pages, 10], ['movie', 3, 'x', null, pages, 10], ['movie', 9, 'x', null, pages, 10],
      ['movie', 4, null, [], pages, 10], ['movie', 3, null, [], pages, 1], ['movie', 9, 'x', [], [null], 10], ['movie', 9, 'x', [p(9)], [null], 10], ['movie', 9, null, [], [], 10],
    ];
    golden('titles', [
      ...cases('similarTo', (poster: Poster, list: Poster[]) => similarTo(poster, list).map((x) => x.id), [known[0]!, known[3]!, known[5]!, known[6]!, known[8]!].map((x): [Poster, Poster[]] => [x, known])),
      ...(await Promise.all(finds.map(async (args) => ({ fn: 'lookUp', args, out: await find(...args) })))),
    ]);
  });

  it('updates and messages', () => {
    const asset = (name: string, size = 5) => ({ name, url: `https://dl.test/${name}`, size });
    const phone = asset('Vispar-2.8.0.apk');
    const tv = asset('Vispar-TV-2.8.0.apk');
    const release = (tagName: string, o: Partial<GithubRelease> = {}): GithubRelease => ({ tagName, name: tagName, body: '', htmlUrl: '', publishedAt: '', prerelease: false, draft: false, assets: [phone, tv], apkUrl: null, apkSize: null, ...o });
    // The Kotlin app has no fields for the one APK of old releases, and keeps `required` beside the release.
    const plain = (r: GithubRelease | null) => {
      if (!r) return null;
      const { tagName, name, body, htmlUrl, publishedAt, prerelease, draft, assets } = r;
      return { tagName, name, body, htmlUrl, publishedAt, prerelease, draft, assets };
    };
    const sent = (r: ServerRelease) => ({ release: plain(r), required: r.required });
    const versions = [null, '', 'v2.1.0', '2.1', 'release-2.10.0-beta', '3', 'x', '2.1.0.9', '02.01', '1.2.3-4'];
    const lists = [[phone, tv], [tv, phone], [phone], [tv], [], [asset('a-x86_64.apk'), asset('Setup.exe')], [asset('a.X86.apk'), asset('B.APK')], [asset('Vispar-Phone.apk')], [asset('x86-tv.apk'), asset('tv.zip')]];
    const start = '2026-12-01T10:00:00.000Z';
    const notice = (o: object) => ({ id: 'n', title: 't', body: 'b', startsAt: start, ...o });
    const feed = {
      notices: [
        notice({}), notice({ id: ' 1 ', title: ' a ', url: '/movie/12', button: ' ببین ', notify: true }), notice({ url: '//evil.test' }), notice({ url: '/\\evil.test' }), notice({ url: 'http://a.test', button: 'x' }), notice({ url: 'https://a.test?x=1' }), notice({ url: 'HTTPS://a.test#x', button: '' }), notice({ url: 'https://u@a.test/' }), notice({ url: 'https:///x' }), notice({ url: 'https://a b.test/' }), notice({ url: 'https://a.test\\b/' }), notice({ url: '/' }), notice({ url: 7 }),
        notice({ id: '' }), notice({ title: 5 }), notice({ body: null }), notice({ startsAt: 'soon' }), notice({ startsAt: '2026-13-01' }), notice({ startsAt: 12 }), notice({ startsAt: '2026-12-01' }), notice({ startsAt: '2024-02-29T23:59:59.5+03:30' }), notice({ startsAt: '2000-03-01T00:00-01:00' }), notice({ startsAt: '1969-12-31T23:59:59Z' }), notice({ startsAt: '2026-12-01T25:00:00Z' }),
        notice({ endsAt: '2026-12-31T00:00:00Z' }), notice({ endsAt: null }), notice({ endsAt: 'never' }), notice({ minVersion: '2.7' }), notice({ maxVersion: 'x' }), notice({ minVersion: null }), notice({ platforms: ['tv', 3] }), notice({ platforms: [] }), notice({ platforms: 'tv' }), notice({ notify: 'true' }), notice({ popup: true }), notice({ popup: 'true' }), 'x', null,
      ],
      releases: [
        { version: '2.8.0', files: [phone, tv], notes: ' n ', publishedAt: start, required: true }, { version: 'v2.9', files: [{ ...phone, size: '5' }, { name: 'a', url: 'http://a.test' }, { name: '', url: 'https://a.test' }, 3] },
        { version: 'x', files: [phone] }, { version: '3.0.0', files: [] }, { version: '3.0.0' }, { version: 3, files: [phone] }, { version: '3.0.0', files: [{ ...phone, size: 7.9 }], required: 'yes' }, [],
      ],
    };
    const at = Date.parse(start);
    const live = (o: Partial<Notice>): Notice => ({ id: 'n', title: 't', body: 'b', url: null, button: null, notify: false, popup: false, platforms: null, minVersion: null, maxVersion: null, startsAt: at, endsAt: null, ...o });
    const notices = [live({ id: 'all' }), live({ id: 'tv', platforms: ['tv'] }), live({ id: 'phone', platforms: ['android', 'ios'], startsAt: at + 5 }), live({ id: 'none', platforms: [] }), live({ id: 'old', endsAt: at + 100 }), live({ id: 'min', minVersion: '2.7.2' }), live({ id: 'max', maxVersion: '2.7.1' }), live({ id: 'later', startsAt: at + 200 })];
    const server = (version: string, required = false, assets = [phone, tv]): ServerRelease => ({ ...release(`v${version}`, { assets, body: 'server' }), required });
    const github = [release('v2.8.0'), release('v2.9.0', { prerelease: true }), release('v2.7.1'), release('v3.0.0', { draft: true }), release('nightly')];
    const servers: ServerRelease[][] = [[], [server('2.8.0')], [server('2.8')], [server('2.7.5', true)], [server('2.7.5', true), server('2.9.0')], [server('2.7.0', true)], [server('2.9.0', false, [phone])], [server('2.9.0', true, [tv])], [server('2.9.0', false, [])]];
    const offered = (gh: GithubRelease[], sv: ServerRelease[], version: string, isTv: boolean) => {
      const r = offerUpdate(gh, sv, { version, target: 'android', tv: isTv, linuxPackage: null });
      return r && { release: plain(r.release), required: r.required };
    };
    const offers = servers.flatMap((sv) => [github, []].flatMap((gh) => ['2.7.1', '2.8.0'].flatMap((v) => [false, true].map((isTv) => ({ fn: 'offerUpdate', args: [gh.map(plain), sv.map(sent), v, isTv], out: offered(gh, sv, v, isTv) })))));
    const parsed = parseFeed(feed);
    // The Kotlin app has the times and counts by number as lists of pairs here.
    const shown = (tag: string | null, required: boolean, skipped: string | null, dismissed: string | null, last: string | null, serverDown: boolean) =>
      autoOpenKeyForBootUpdate({ status: tag ? 'available' : 'upToDate', releaseTag: tag, skippedTag: skipped, minShown: true, serverDown, dismissedTag: dismissed, lastAutoOpenedKey: last, required });
    const on = [true, false];
    const [t, old] = ['v2.8.0', 'v2.7.0'];
    const counted = (before: Record<string, number>, now: [number, number][]) => diffEpisodes(before, Object.fromEntries(now));
    const picked = (activity: [number, number][], checked: Record<string, number>) => pickSeries(new Map(activity), checked);
    const many = Array.from({ length: 12 }, (_, i): [number, number] => [i + 1, (i * 7) % 12]);
    golden('updates', [
      ...cases('parseVersion', parseVersion, versions.map((v): [string | null] => [v])),
      ...cases('compareVersions', (a: string | null, b: string | null) => Math.sign(compareVersions(a, b)), versions.flatMap((a) => versions.map((b): [string | null, string | null] => [a, b]))),
      ...['2.7.1', '2.8.0', '2.8.1', ''].map((v) => ({ fn: 'findUpdate', args: [github.map(plain), v], out: plain(findUpdate(github, v)) })),
      ...cases('pickAsset', (assets: ReleaseAsset[], isTv: boolean) => pickAsset({ assets }, 'android', { tv: isTv }), lists.flatMap((l) => [false, true].map((t): [ReleaseAsset[], boolean] => [l, t]))),
      ...cases('hasOwnFile', (assets: ReleaseAsset[], isTv: boolean) => hasOwnFile({ assets }, 'android', { tv: isTv }), lists.flatMap((l) => [false, true].map((t): [ReleaseAsset[], boolean] => [l, t]))),
      { fn: 'parseFeed', args: [feed], out: { notices: parsed.notices, releases: parsed.releases.map((r) => ({ ...sent(r), release: { ...plain(r)!, assets: r.assets.map((a) => ({ ...a, size: Math.trunc(a.size) })) } })) } },
      ...[null, [], 'x', {}, { notices: 'x', releases: {} }].map((j) => ({ fn: 'parseFeed', args: [j], out: parseFeed(j) })),
      ...cases('noticesFor', (list: Notice[], isTv: boolean, version: string, now: number) => noticesFor(list, { platform: isTv ? 'tv' : 'android', version, now }).map((n) => n.id), [false, true].flatMap((t) => ['2.7.1', '2.8.0'].flatMap((v) => [at - 1, at, at + 50, at + 100, at + 300].map((now): [Notice[], boolean, string, number] => [notices, t, v, now])))),
      ...offers,
      ...cases('updateToShow', shown, [null, t].flatMap((tag) => on.flatMap((r) => [null, t, old].flatMap((s) => [null, t, old].flatMap((d) => [null, `${t}:online`, `${t}:server`, `${t}:required`, `${old}:online`].flatMap((l) => on.map((down): [string | null, boolean, string | null, string | null, string | null, boolean] => [tag, r, s, d, l, down]))))))),
      ...cases('diffEpisodes', counted, [[{}, [[5, 3]]], [{ 5: 3 }, [[5, 3]]], [{ 5: 3 }, [[5, 4], [2, 9]]], [{ 5: 3, 2: 1 }, [[5, 2], [2, 4], [11, 0]]], [{ 5: 3 }, []], [{ 5: 0, 10: 1 }, [[10, 2], [5, 1]]]]),
      ...cases('pickSeries', picked, [[[], {}], [many, {}], [many, { 1: 50, 8: 40, 3: 30, 6: 20, 11: 10 }], [many.slice(0, 5), { 5: 9 }], [[[1, 5], [2, 5], [3, 5], [4, 5], [5, 5], [6, 5]], { 5: 1 }]]),
      ...cases('isAppPage', isAppPage, ['', '/', '/movie/1', '//a', '/\\a', 'https://a', 'movie'].map((u): [string] => [u])),
      ...cases('cleanNotes', cleanNotes, ['', '# Title\r\n\r\n## Sub\n- one\n  * two\n**bold** and `code` [link](https://a.test/x) end\n', '##\n\nx', '- - a', '**a\nb** *c*', '\u00a0- x\u00a0', '####### seven', 'a # b\n-c', '[a](b) [c] (d)', '**x****y**'].map((n): [string] => [n])),
    ]);
  });

  it('the connection and the start', () => {
    const nets = ['checking', 'online', 'offline', 'server'] as const;
    const phases = ['internet', 'server', 'done'] as const;
    const checks = ['idle', 'checking', 'upToDate', 'available', 'error'] as const;
    const on = [true, false];
    // The names of Kotlin.
    const up = (s: string) => s.replace(/([A-Z])/g, '_$1').toUpperCase();
    const now = 1_000_000;
    const rule = (fn: string, args: unknown[], out: unknown) => ({ fn, args: args.map((a) => (typeof a === 'string' && a ? up(a) : a)), out });
    golden('start', [
      ...on.flatMap((i) => (['up', 'down', 'silent'] as const).map((s) => rule('statusFor', [i, s], up(statusFor(i, s))))),
      ...on.flatMap((b) => nets.map((n) => rule('isCutOff', [b, n], isCutOff(b, n)))),
      ...nets.flatMap((n) => [0, now - 10_000, now - 9_999].map((last) => rule('shouldProbe', [n, now, last], shouldProbe(n, now, last)))),
      ...nets.flatMap((net) => phases.flatMap((phase) => checks.flatMap((c) => on.flatMap((checked) => [now - 60_000, now - 59_999].map((last) =>
        rule('looksForUpdate', [net, phase, checked, c, last, now], shouldTriggerBootUpdateCheck({ net, phase, supported: true, otaSupported: false, checkedThisBoot: checked, updateStatus: c, lastAttemptAt: last, now })),
      ))))),
      ...nets.flatMap((net) => checks.flatMap((c) => on.map((w) => rule('waitsForUpdate', [net, c, w], isBootWaitingForUpdate({ net, showUpdateStep: true, updateStatus: c, waitTimedOut: w }))))),
      ...phases.flatMap((phase) => nets.flatMap((net) => checks.flatMap((c) => ['', '۲٫۸'].map((v) => rule('startSteps', [phase, net, c, v],
        getBootSteps({ phase, net, showUpdateStep: true, updateStatus: c, updateVersionLabel: v }).map((s) => ({ label: s.label, state: up(s.state), highlight: !!s.highlight })),
      ))))),
    ]);
  });

  it('description cards', () => {
    const card = 'نام اصلی: Dune\nژانر : درام ، علمی\nمحصول کشور：آمریکا\nرده سنی:\nکارگردان: Denis\n\nخلاصه داستان: پل آتریدیز...\n\n\n\nادامه: دارد\nزیرنویس چسبیده پارسی\n';
    golden('description', cases('parseDescription', parseDescription, [
      [''], ['  \n '], ['یک داستان ساده'], ['پاراگراف: با دونقطه'], ['ژانر: درام'], [card], [card.replace(/\n/g, '\r\n')], ['ژانر: درام\nکشور: ایران\nزبان: فارسی'], ['ژانر: درام\nکشور: ایران\nزبان: فارسی\nمتن آزاد'],
      ['نام اصلی سریال : Dark\nوضعیت\u200cسریال: x\nخلاصه\u200cی سریال داستان یک شهر\nوضعیت سریال: به پایان رسیده است\nتعداد قسمت\u200cها: ۱۰\nدوبله فارسی\nHardSub'], ['خلاصه داستان:'], ['خلاصه فیلم قصه‌ای کوتاه\n\nکیفیت: 1080'], ['ژانر: الف\nژانر: ب\nخلاصه داستان: م'], ['نام فیلم:   تلماسه  \nخلاصه داستان : متن با زیرنویس فارسی چسبیده در وسط\nآخر'],
    ].map((a) => a as [string])));
  });

  it('the player', () => {
    const on = [true, false];
    const file = (quality: string, url: string, type = 'mkv') => source(quality, `https://cdn.test/${url}`, type);
    const files = [file('1080p', 'a.mkv'), file('720p زیرنویس', 'b.mkv'), file('480p', 'c.mp4'), file('4K HDR', 'd.mkv'), file('تیزر', 'e.mp4'), file('720p', 'b.mkv'), file('', 'f.mkv'), file('1080p', 'g.m3u8', 'm3u8'), source('360p', '')];
    const messages = ['', 'Network timeout', 'networkError manifestLoadError 404', 'networkError manifestLoadError 503', 'Playback could not open the file', 'Playback stopped early', 'Cleartext HTTP traffic not permitted', 'Response code: 403', 'response code: 401', 'Response code: 410', 'MEDIA_ERR_DECODE', 'MEDIA_ERR_SRC_NOT_SUPPORTED', 'connection timed out', 'UnknownHostException', 'error 1500 x', 'http502', 'Playback request failed', 'exceeds capabilities'];
    const ep = (id: number, title: string) => ({ id, title, description: '', duration: null, image: '', sources: [source('720p', `https://cdn.test/${title}.mkv`)] });
    const seasons: Season[] = [{ id: 1, title: '', episodes: [ep(11, ''), ep(0, 'پایان 2')] }, { id: 2, title: 'فصل 2', episodes: [ep(21, 'x')] }, { id: 3, title: 'ویژه', episodes: [] }, { id: 4, title: 'y', episodes: [ep(41, '')] }];
    const episode = (list: Season[], ...[s, e, id]: [number, number, number | null]) => {
      Object.assign(answers, { poster: poster('سریال', { id: 9, type: 'serie', sources: [] }), seasons: list });
      const r = usePlayContext('serie', 9, s, e, id ?? undefined);
      const { data: _, ...ref } = r.episode ?? { data: null };
      return { sources: r.sources, episode: r.episode ? ref : null, next: r.next, subtitle: r.subtitle };
    };
    golden('player', [
      ...cases('failureKind', failureKind, messages.map((m): [string] => [m])),
      ...cases('explainPlaybackError', explainPlaybackError, [[null], ...messages.map((m): [string] => [m])] as [string | null][]),
      ...cases('alternatives', alternatives, files.map((f): [Source, Source[], string[]] => [f, files, ['https://cdn.test/c.mp4']])),
      ...cases('recovery', recovery, files.flatMap((f) => [[], ['https://cdn.test/b.mkv'], ['x', 'y']].flatMap((failed) => ['Network timeout', '404', 'Playback could not open the file'].map((m): [Source, Source[], string[], string] => [f, files, failed, m])))),
      ...cases('diagnostic', diagnostic, [['Android', files[0]!, '404 https://a.test/?token=1', 2, 61.9], ['Android', source('', '', ''), '', 1, 0]]),
      ...cases('backStep', (menu: boolean, controls: boolean, playing: boolean, ended: boolean, isTV: boolean) => backStep({ menu, controls, playing, ended, isTV })?.replace('-', '_').toUpperCase() ?? null, on.flatMap((a) => on.flatMap((b) => on.flatMap((c) => on.flatMap((d) => on.map((e): [boolean, boolean, boolean, boolean, boolean] => [a, b, c, d, e])))))),
      ...cases('hideDelay', (playing: boolean, busy: boolean, isTV: boolean, screenReader: boolean) => hideDelay({ playing, busy, isTV, screenReader }), on.flatMap((a) => on.flatMap((b) => on.flatMap((c) => on.map((d): [boolean, boolean, boolean, boolean] => [a, b, c, d]))))),
      ...cases('needsScreen', (playing: boolean, loading: boolean, searching: boolean, paused: boolean, ended: boolean) => needsScreen({ playing, status: loading ? 'loading' : 'readyToPlay', searching, paused, ended }), on.flatMap((a) => on.flatMap((b) => on.flatMap((c) => on.flatMap((d) => on.map((e): [boolean, boolean, boolean, boolean, boolean] => [a, b, c, d, e])))))),
      ...cases('resolveEpisode', episode, [[seasons, 0, 0, null], [seasons, 0, 1, null], [seasons, 1, 0, null], [seasons, 0, 0, 41], [seasons, 0, 5, 999], [seasons, 7, 0, null], [[], 0, 0, 11], [seasons, 3, 0, 0]]),
    ]);
  });

  it('subtitles', async () => {
    const bytes = (...parts: (string | number[])[]) => Buffer.concat(parts.map((p) => (typeof p === 'string' ? Buffer.from(p, 'utf8') : Buffer.from(p)))).toString('base64');
    const decode = (base64: string) => decodeSubtitleBytes(new Uint8Array(Buffer.from(base64, 'base64')));
    const srt = '\uFEFF1\r\n00:00:01,500 --> 00:00:04,000\r\n<i>سلام</i> {\\an8}دنیا\r\n\u202Bخط دو\u202C\r\n\r\n2\r\n00:00:03,5 --> 00:00:05,25\r\n-- <font color="#fff">هی</font>\r\n\r\n9\r\n0:00:00.1 --> 00:01.05\r\nزود\r\n\r\n3\r\n00:00:09,000 --> 00:00:08,000\r\nوارونه\r\n\r\n4\r\n00:00:10,000 --> 00:00:11,000\r\n<b></b>\r\n\r\n';
    const vtt = 'WEBVTT\n\nNOTE x\n\n01:02.500 --> 01:04.000 align:start\n5 < 6 و 7 > 3\n01:03.000 --> 100:00:00.000\nبلند\n01:03.000 --> 100:00:00.000\nبلند\n';
    const cues = [...parseSubtitles(srt), ...parseSubtitles(vtt)];
    const t = (id: string, language: string, label = '', o: Partial<TrackInfo> = {}): TrackInfo => ({ id, language, label, ...o });
    const tracks = [t('0', 'eng', 'English'), t('1', 'per', 'Track 2'), t('2', 'und', 'x', { name: 'Farsi SDH', isDefault: true }), t('3', 'fa', ''), t('4', 'enm', ' '), t('5', '', 'زیرنویس فارسی')];
    const film = { quality: '1080p', url: 'https://a.test/x.mkv' };
    const plan = (input: Partial<ProbeInput>) => {
      const i: ProbeInput = { source: film, enabled: true, autoProbe: true, hasEmbeddedTracks: false, tracksKnown: true, saved: {}, probedFor: null, ...input };
      const full = i.source && source(i.source.quality ?? '', i.source.url);
      return { fn: 'planSidecar', args: [full, i.enabled, i.autoProbe, i.hasEmbeddedTracks, i.tracksKnown, i.saved, i.probedFor], out: planSidecar(i).replace('-', '_').toUpperCase() };
    };
    const lines: Line[] = [
      { time: 57841, text: '\u202B« خوب زندگی کردن -\n\u202Bیه یارویی »', duration: 5738 }, { time: 63579, text: '« انتقام »', duration: 1324 }, { time: 64903, text: '<i>« آلمان »</i>', duration: 3153, group: true },
      { time: 66000, text: 'بی‌زمان' }, { time: 67000, text: new Uint8Array([0xd3, 0xe1, 0xc7, 0xe3]) }, { time: 90000, text: '  ' }, { time: 95000, text: 'آخر' },
    ];
    const many: Line[] = Array.from({ length: 45 }, (_, i) => ({ time: (i + 1) * 10_000, text: `خط ${i}`, duration: i % 3 ? 1000 : undefined }));
    const packed = el(0xae, u(0xd7, 4), u(0x83, 0x11), s(0x86, 'S_TEXT/UTF8'), el(0x6d80, [0]));
    const second = el(0xae, u(0xd7, 5), u(0x83, 0x11), s(0x86, 'S_TEXT/UTF8'), s(0x22b59d, 'fa-IR'), u(0x88, 0), u(0x55aa, 1));
    /** One request at a time, so that their order is a rule too. */
    const mkv = async (base64: string, from: number) => {
      const file = new Uint8Array(Buffer.from(base64, 'base64'));
      const asked: number[][] = [];
      const read = async (a: number, b: number) => {
        asked.push([a, b]);
        return file.slice(a, b + 1);
      };
      const index = await readMkvIndex(read);
      if (typeof index !== 'object') return { index, asked };
      const reports: number[] = [];
      const read1 = await readMkvTrack(read, index, index.tracks[0]!, { from, concurrency: 1, onProgress: (c) => reports.push(c.length) });
      return { index, asked, reports, cues: read1 };
    };
    const files: [string, number][] = [
      [{ lines, name: ' ValaMovie.Com ' }, 0], [{ lines, extraTrack: packed }, 64], [{ lines, extraTrack: second }, 1000], [{ lines: many }, 200], [{ lines, cueSubtitles: false }, 0], [{ lines, codec: 'S_HDMV/PGS' }, 0],
      [{ codec: 'S_TEXT/ASS', lines: [{ time: 2000, text: '0,0,Default,,0,0,0,,{\\an8}سطر اول\\Nسطر, دوم', duration: 900 }] }, 0],
    ].map(([o, from]) => [Buffer.from(buildMkv(o as Parameters<typeof buildMkv>[0])).toString('base64'), from as number]);
    files.push([bytes([0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70]), 0], [bytes([0x1a, 0x45, 0xdf, 0xa3]), 0], [bytes(), 0]);
    golden('subtitles', [
      ...cases('decodeSubtitle', decode, [bytes(''), bytes('سلام'), bytes([0xef, 0xbb, 0xbf], 'سلام'), bytes(Array.from({ length: 256 }, (_, i) => i)), bytes([0xff, 0xfe, 0x33, 0x06, 0x31]), bytes([0xfe, 0xff, 0x06, 0x33, 0x00, 0x0a]), bytes([0xd3, 0xe1, 0xc7, 0xe3, 0x20, 0xed, 0xdf]), bytes('x', [0xe2, 0x80])].map((b): [string] => [b])),
      ...cases('linesFromText', (text: string, ass: boolean) => linesFromText(text, ass ? 'ass' : 'srt'), [['Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,سلام\\Nدنیا', true], ['0,0,Default,,0,0,0,,a, b\\nc', true], ['کوتاه, متن', true], [' a \r\n\n<b>b</b>\\N', false]]),
      ...cases('parseSubtitles', parseSubtitles, [[srt], [vtt], [''], ['1\n2\n'], [srt.replaceAll('\r\n', '\r')], ['۰۰:۰۰:۰۱,۰۰۰ --> ۰۰:۰۰:۰۲,۰۰۰\nx']]),
      ...[-1, 0.1, 1, 1.05, 1.5, 3.5, 3.99, 4, 5, 5.25, 62.4, 62.5, 63, 64, 400000].flatMap((at) => [...cases('cuesAt', cuesAt, [[cues, at]]), ...cases('nextCueChange', nextCueChange, [[cues, at]])]),
      ...cases('hasBurntSubtitle', (x: Source) => subtitleHint(x) === 'hard', [[source('1080 HardSub')], [source('720', 'https://a.test/x.hardsub.mkv')], [source('720 SoftSub')]]),
      ...cases('isPersian', isPersianTrack, tracks.map((x): [TrackInfo] => [x])),
      ...cases('trackLabel', trackLabel, tracks.map((x): [TrackInfo] => [x])),
      ...cases('pickTrack', (...a: Parameters<typeof pickTrack>) => pickTrack(...a)?.id ?? null, [[tracks, 'fa', ''], [tracks, 'en', ''], [tracks, 'auto', ''], [tracks, 'fa', 'eng'], [tracks, 'fa', 'en'], [tracks, 'en', 'fas'], [tracks, 'fa', 'und'], [tracks, 'fa', 'ko'], [[tracks[0]!, tracks[4]!], 'fa', ''], [tracks.slice(3), 'en', ''], [tracks.slice(0, 2), 'fa', ''], [[], 'fa', '']]),
      ...cases('subtitleLink', subtitleLinkFrom, [['https://a.test/x.srt'], ['  http://a.test/s.php?id=1 سلام '], ['HTTPS://a.b'.toLowerCase() + '/'], ['ftp://a.test/x'], ['a.test/x.srt'], ['https://localhost/x'], ['']]),
      ...cases('withoutDeadLink', withoutDeadLink, [[{ url: 'https://a' }, 'https://a'], [{ url: 'https://a' }, 'https://b'], [{ url: 'https://a' }, null], [{}, 'https://a']]),
      plan({}), plan({ source: null }), plan({ source: { url: '' } }), plan({ enabled: false }), plan({ source: { ...film, quality: 'HardSub' }, saved: { url: 'https://a' } }), plan({ saved: { off: true, url: 'https://a' } }), plan({ saved: { url: 'https://a' }, autoProbe: false }), plan({ autoProbe: false }), plan({ probedFor: film.url }), plan({ tracksKnown: false }), plan({ hasEmbeddedTracks: true }),
      ...cases('sidecarNames', sidecarCandidates, [['https://a.test/Movie.2024.1080p.mkv?t=1#x'], ['https://a.test/get/file'], ['https://a.test/Movie.Name.2024 long'], ['x']]),
      ...cases('subtitleKey', (type: string | null, id: number, episode: number | null) => subtitleKey(type ?? undefined, id, episode ?? undefined), [['movie', 5, null], ['serie', 5, 7], ['serie', 5, 0], ['movie', 0, null], [null, 5, null]]),
      ...cases('stepLift', (v: number, by: number) => stepLift(v as SubtitleLift, by as 1 | -1), [...SUBTITLE_LIFTS, 15].flatMap((v) => [[v, 1], [v, -1]] as [number, number][])),
      ...cases('lift', (latin: boolean, v: number) => { setDigitStyle(latin ? 'en' : 'fa'); try { return liftLabel(v as SubtitleLift); } finally { setDigitStyle('fa'); } }, [[false, 0], [false, 20], [true, 40]]),
      ...cases('liftBy', (v: number, height: number) => liftPx(v as SubtitleLift, height), [[0, 360], [10, 361], [30, 545]]),
      ...(await Promise.all(files.map(async (args) => ({ fn: 'readMkv', args, out: await mkv(...args) })))),
    ]);
  });
});
