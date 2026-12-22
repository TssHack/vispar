import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

import { describe, expect, it, vi } from 'vitest';

vi.mock('@react-native-async-storage/async-storage', () => ({ default: { getItem: async () => null, setItem: async () => {} } }));

import { createRotation, endpointsFor, type Endpoint } from '@/api/endpoints';
import { parsePosterList, parseReleases, parseSearch, parseSeasons } from '@/api/parse';
import { playablePosters, playableSeasons } from '@/api/playable';
import type { Poster, Season, Source } from '@/api/types';
import { activeCount, applyFilters, EMPTY_FILTERS, optionsFrom, type Filters } from '@/filters/filters';
import { containerOf, isTrailer } from '@/lib/containers';
import { faClock, faNum, faScore, faVersion, faYear, isStreamOnly, joinMeta, qualityLabel, qualityRank, setDigitStyle, shortQuality } from '@/lib/format';
import { clampSeason, locateEpisode, nextUp } from '@/lib/seasons';
import { pickSource, sortSources } from '@/lib/sources';
import { cleanQuery, compactText, fallbackPlans, matchCached, normalizeWords, rankResults, startsAtWordBoundary, titleMatches } from '@/search/query';
import { splitCompound } from '@/search/split';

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
    // Alphabetical order comes from the system's own collation, so it is compared on a device instead.
    const all = [f({}), f({ genres: ['درام'] }), f({ countries: ['ایران'] }), f({ decades: [2020, 1990] }), f({ minImdb: 8 }), f({ quality: '1080' }), f({ quality: '2160', genres: ['اکشن'] }), f({ sort: 'imdb' }), f({ sort: 'yearDesc' }), f({ sort: 'yearAsc' }), f({ genres: ['درام', 'کمدی'], minImdb: 6, sort: 'imdb' })];
    golden('filters', [
      ...cases('applyFilters', (l: Poster[], x: Filters) => applyFilters(l, x).map((p) => p.id), all.map((x): [Poster[], Filters] => [list, x])),
      ...cases('activeCount', activeCount, all.map((x): [Filters] => [x])),
      ...cases('optionsFrom', optionsFrom, [[list], [[]]]),
    ]);
  });
});
