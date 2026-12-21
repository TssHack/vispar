import { MIN_SEARCH } from '@/api/lookup';
import type { Poster } from '@/api/types';

import { splitCompound } from './split';

const FA_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
const AR_DIGITS = '٠١٢٣٤٥٦٧٨٩';

const toAsciiDigits = (s: string) =>
  s.replace(/[۰-۹٠-٩]/g, (ch) => {
    const fi = FA_DIGITS.indexOf(ch);
    return String(fi >= 0 ? fi : AR_DIGITS.indexOf(ch));
  });

const unifyLetters = (s: string) => s.replace(/ي/g, 'ی').replace(/ك/g, 'ک');

/**
 * Cleans a raw search box string before sending it to the upstream `/search/<q>/` route:
 * - Unifies Arabic `ي`/`ك` with Persian `ی`/`ک` (the server rejects Arabic forms).
 * - Strips apostrophes (`don't look up` triggers HTTP 500 upstream; titles are stored without them).
 * - Replaces slashes (`24/7` triggers HTTP 404 in the path router) and drops trailing `?`.
 * - Collapses extra whitespace while keeping ZWNJ so Persian phrases with half-spaces still match.
 */
export function cleanQuery(raw: string): string {
  return unifyLetters(raw)
    .replace(/[\u200e\u200f]/g, ' ')
    .replace(/['’‘]/g, '')
    .replace(/[/\\]+/g, ' ')
    .replace(/\?+$/g, '')
    .replace(/[ \t\r\n]+/g, ' ')
    .trim();
}

const stripDiacritics = (s: string) =>
  (typeof s.normalize === 'function' ? s.normalize('NFD') : s).replace(/[\u0300-\u036f\u064b-\u065f\u0670]/g, '');

/** Strips spacing, ZWNJ, punctuation and diacritics so `Hit Man`, `Hitman`, `Hit-Man` and `Fast & Furious` / `Fast and Furious` compare equal. */
export function compactText(s: string): string {
  return stripDiacritics(toAsciiDigits(unifyLetters(s)).replace(/&/g, ' and '))
    .toLowerCase()
    .replace(/[^a-z0-9\u0600-\u06ff]+/g, '');
}

/** Splits text into normalized word tokens for boundary-aware matching and scoring. */
export function normalizeWords(s: string): string[] {
  const norm = stripDiacritics(toAsciiDigits(unifyLetters(s)).replace(/&/g, ' and ')).toLowerCase();
  return norm.split(/[^a-z0-9\u0600-\u06ff]+/).filter(Boolean);
}

/**
 * True when `compactText(query)` appears in `title` starting at a word boundary — matches
 * `The Amazing Spider-Man 2` for `spiderman` and `I Play Rocky` for `iplay`, without matching
 * `The Elephant Man` for `antman`.
 */
export function startsAtWordBoundary(title: string, query: string): boolean {
  const q = compactText(query);
  if (!q) return false;
  const words = normalizeWords(title);
  for (let i = 0; i < words.length; i++) {
    let joined = '';
    for (let j = i; j < words.length && joined.length < q.length; j++) joined += words[j];
    if (joined.startsWith(q)) return true;
  }
  return false;
}

function allWordsMatch(titleWords: readonly string[], queryWords: readonly string[]): boolean {
  if (queryWords.length === 0 || titleWords.length === 0) return false;
  return queryWords.every((qw, idx) => {
    const isLast = idx === queryWords.length - 1;
    return titleWords.some((tw) => (isLast ? tw.startsWith(qw) : tw === qw));
  });
}

/** Whether a poster's title genuinely matches the query (used to decide if fallbacks are needed). */
export function titleMatches(title: string, query: string): boolean {
  const q = compactText(query);
  const t = compactText(title);
  if (!q || !t) return false;
  if (t === q || t.startsWith(q)) return true;
  const qWords = normalizeWords(query);
  const tWords = normalizeWords(title);
  if (qWords.length >= 2) return allWordsMatch(tWords, qWords) || startsAtWordBoundary(title, query);
  return startsAtWordBoundary(title, query);
}

export type FallbackPlan = {
  query: string;
  /** Keep only fallback items whose title matches the query at a word boundary (avoids description noise from alternate spellings). */
  filterTitle?: boolean;
};

const LEADING_ARTICLE = /^(the|a|an)$/i;
const MAX_FALLBACKS = 2;

/**
 * Decides up to two targeted follow-up queries when the primary server response came back thin or
 * missed the title. Single-word queries with a title match, multi-word queries with 3+ title
 * matches, and Persian queries with results return `[]` so they cost one request total.
 */
export function fallbackPlans(primary: string, primaryResults: readonly Poster[]): FallbackPlan[] {
  const hasLatin = /[a-z]/i.test(primary);
  const qCompact = compactText(primary);
  const titleHits = hasLatin ? primaryResults.filter((p) => titleMatches(p.title, primary)).length : primaryResults.length;
  const hasExact = hasLatin && primaryResults.some((p) => compactText(p.title) === qCompact);

  const out: FallbackPlan[] = [];
  const seen = new Set<string>([primary.toLowerCase()]);
  const add = (query: string, filterTitle = false) => {
    const q = query.replace(/[ \t\r\n]+/g, ' ').trim();
    const k = q.toLowerCase();
    if (q.length < MIN_SEARCH || seen.has(k) || out.length >= MAX_FALLBACKS) return;
    seen.add(k);
    out.push(filterTitle ? { query: q, filterTitle: true } : { query: q });
  };

  // 1. Persian half-space (`خانه‌کاغذی` → `خانه کاغذی`).
  if (primary.includes('\u200c') && primaryResults.length < 3) {
    add(primary.replace(/\u200c+/g, ' '));
  }

  // 2. Punctuation stored inconsistently (`avengers: endgame` → `avengers endgame`, `mr. robot` → `mr robot`).
  if (/[:.,!]+/.test(primary) && titleHits < 2) {
    add(primary.replace(/[:.,!]+/g, ' '));
  }

  // 3. `and` ↔ `&` (`fast and furious` ↔ `fast & furious`, `tom & jerry` ↔ `tom and jerry`).
  if (titleHits === 0) {
    if (/\band\b/i.test(primary)) add(primary.replace(/\band\b/gi, '&'));
    if (primary.includes('&')) add(primary.replace(/\s*&\s*/g, ' and '));
  }

  // 4. Hyphenated queries (`ant-man`, `spider-man`, `hit-man`, `x-men`).
  if (primary.includes('-') && titleHits < 3) {
    add(primary.replace(/-+/g, ' '), hasLatin);
    const parts = primary.split(/-+/).filter(Boolean);
    if (parts.length === 2) add(parts.join(''), hasLatin);
  }

  // 5. Two-word spaced queries (`hit man` → `hitman` / `hit-man`, `ant man` → `ant-man` / `antman`).
  const spaced = primary.split(' ').filter(Boolean);
  const WORD_ONLY = /^[a-z\u0600-\u06ff]+$/i;
  if (
    spaced.length === 2 &&
    WORD_ONLY.test(spaced[0]!) &&
    WORD_ONLY.test(spaced[1]!) &&
    !LEADING_ARTICLE.test(spaced[0]!) &&
    (hasLatin ? titleHits < 3 : primaryResults.length === 0)
  ) {
    const joined = spaced.join('');
    if (joined.length <= 24) add(joined, hasLatin);
    if (/^[a-z]+$/i.test(spaced[0]!) && /^[a-z]+$/i.test(spaced[1]!) && !/^[ia]$/i.test(spaced[0]!)) {
      add(`${spaced[0]}-${spaced[1]}`, true);
    }
  }

  // 6. Single glued Latin word (`iplay` → `i play`, `spiderman` → `spider man` / `spider-man`).
  if (/^[a-z0-9]+$/i.test(primary) && primary.length >= 4 && (titleHits === 0 || (titleHits < 2 && !hasExact))) {
    const split = splitCompound(primary);
    if (split) {
      add(split, true);
      const parts = split.split(' ');
      if (
        parts.length === 2 &&
        !/^[ia]$/i.test(parts[0]!) &&
        /^[a-z]+$/i.test(parts[0]!) &&
        /^[a-z]+$/i.test(parts[1]!)
      ) {
        add(`${parts[0]}-${parts[1]}`, true);
      }
    }
  }

  // 7. Trailing sequel number or release year (`john wick 4` → `john wick`, `batman 2022` → `batman`).
  if (titleHits === 0) {
    const m = /^(.+?)\s+(\d{1,4})$/.exec(primary);
    if (m && m[1]!.trim().length >= 3) add(m[1]!.trim());
  }

  return out;
}

/** Finds compact-matching posters already in memory (0 requests); helps short titles cut off by the 20-item server cap. */
export function matchCached(known: readonly Poster[], rawQuery: string): Poster[] {
  const cleaned = cleanQuery(rawQuery);
  const q = compactText(cleaned);
  if (q.length < MIN_SEARCH) return [];
  return known.filter((p) => {
    const t = compactText(p.title);
    if (!t) return false;
    if (q.length <= 2) return t === q;
    return startsAtWordBoundary(p.title, cleaned);
  });
}

function titleScore(title: string, query: string, qCompact: string, qWords: readonly string[]): number {
  const tCompact = compactText(title);
  if (!tCompact || !qCompact) return 0;
  if (tCompact === qCompact) return 60;
  if (tCompact === `the${qCompact}`) return 55;
  if (tCompact.startsWith(qCompact)) return 50;
  if (startsAtWordBoundary(title, query)) return 40;
  const tWords = normalizeWords(title);
  if (qWords.length >= 2 && allWordsMatch(tWords, qWords)) return 35;
  if (tCompact.includes(qCompact)) return 25;
  return 0;
}

/**
 * Deduplicates by `type:id` and stably ranks title matches ahead of description-only matches,
 * while honouring a trailing year (`batman 2022`) or sequel number (`john wick 4`).
 */
export function rankResults(items: readonly Poster[], rawQuery: string): Poster[] {
  const seen = new Set<string>();
  const unique: Poster[] = [];
  for (const p of items) {
    const k = `${p.type}:${p.id}`;
    if (!seen.has(k)) {
      seen.add(k);
      unique.push(p);
    }
  }

  const cleaned = cleanQuery(rawQuery);
  const qCompact = compactText(cleaned);
  if (!qCompact) return unique;
  const qWords = normalizeWords(cleaned);

  const trailingYear = /^(.+?)\s+((?:19|20)\d{2})$/.exec(cleaned);
  const trailingNum = !trailingYear ? /^(.+?)\s+(\d{1,2})$/.exec(cleaned) : null;
  const baseQuery = (trailingYear?.[1] ?? trailingNum?.[1] ?? '').trim();
  const baseCompact = baseQuery ? compactText(baseQuery) : '';
  const baseWords = baseQuery ? normalizeWords(baseQuery) : [];
  const wantedYear = trailingYear ? Number(trailingYear[2]) : 0;
  const wantedNum = trailingNum ? trailingNum[2]! : '';

  const scored = unique.map((p, index) => {
    let score = titleScore(p.title, cleaned, qCompact, qWords);
    if (baseCompact) {
      const baseScore = titleScore(p.title, baseQuery, baseCompact, baseWords);
      if (baseScore > 0) {
        let boosted = baseScore * 0.7;
        if (wantedYear && p.year === wantedYear) boosted += 30;
        if (wantedNum && normalizeWords(p.title).includes(wantedNum)) boosted += 30;
        score = Math.max(score, boosted);
      }
    }
    if (score === 0 && compactText(p.description).includes(qCompact)) score = 15;
    return { p, score, index };
  });

  scored.sort((a, b) => b.score - a.score || a.index - b.index);
  return scored.map((x) => x.p);
}

const abortError = () => Object.assign(new Error('aborted'), { name: 'AbortError' });

/** Maximum time (ms) optional fallback searches may hold back finished primary results. */
export const FALLBACK_TIMEOUT_MS = 3_000;

export type SearchFetchOpts = {
  signal?: AbortSignal;
  timeoutMs?: number;
  reportNetworkFailure?: boolean;
  affectRotation?: boolean;
};

export type SearchDeps = {
  fetch: (term: string, opts: SearchFetchOpts) => Promise<Poster[]>;
  cached?: () => readonly Poster[];
  signal?: AbortSignal;
  fallbackTimeoutMs?: number;
};

/**
 * Runs a cleaned primary search, conditionally fans out up to two time-bounded fallbacks when the
 * upstream substring search misses or returns thin title hits, supplements from local cache, and
 * ranks by title match.
 */
export async function searchCatalog(
  rawQuery: string,
  { fetch, cached, signal, fallbackTimeoutMs = FALLBACK_TIMEOUT_MS }: SearchDeps,
): Promise<Poster[]> {
  const primary = cleanQuery(rawQuery);
  if (primary.length < MIN_SEARCH) return [];

  // Primary errors propagate unchanged so offline/error UI and reconnect retries keep working.
  const primaryItems = await fetch(primary, { signal });
  if (signal?.aborted) throw abortError();

  const plans = fallbackPlans(primary, primaryItems);
  const fallbackItems: Poster[] = [];
  if (plans.length > 0) {
    const fallbackCtrl = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    let finish: (() => void) | undefined;
    const deadline = new Promise<null>((resolve) => {
      finish = () => {
        fallbackCtrl.abort();
        resolve(null);
      };
      timer = setTimeout(finish, fallbackTimeoutMs);
      signal?.addEventListener('abort', finish, { once: true });
    });

    try {
      const settled = await Promise.allSettled(
        plans.map((plan) =>
          Promise.race([
            fetch(plan.query, {
              signal: fallbackCtrl.signal,
              timeoutMs: fallbackTimeoutMs,
              reportNetworkFailure: false,
              affectRotation: false,
            }),
            deadline,
          ]),
        ),
      );
      if (signal?.aborted) throw abortError();
      for (let i = 0; i < settled.length; i++) {
        const res = settled[i]!;
        if (res.status !== 'fulfilled' || res.value === null) continue;
        const plan = plans[i]!;
        for (const p of res.value) {
          if (!plan.filterTitle || startsAtWordBoundary(p.title, primary)) {
            fallbackItems.push(p);
          }
        }
      }
    } finally {
      clearTimeout(timer);
      if (finish) signal?.removeEventListener('abort', finish);
    }
  }

  const cachedItems = cached ? matchCached(cached(), rawQuery) : [];
  return rankResults([...primaryItems, ...fallbackItems, ...cachedItems], rawQuery);
}
