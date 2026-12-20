import { isTrailer } from '@/lib/containers';

import type { Poster, Season, Source } from './types';

/**
 * Leaves out entries with nothing to play. The same rules as `shared/catalog.ts` in the backend: the
 * episode numbers saved in the library count only playable episodes, so both must agree.
 */
const ZW = '[\\s\\u200c]*';
const PROMO_TITLE = new RegExp(
  `(به${ZW}روز${ZW}رسانی|بروز${ZW}رسانی|آپدیت|اپدیت|نسخه${ZW}(ی${ZW})?جدید|اطلاعیه|اطلاع${ZW}رسانی|اپلیکیشن|اپلیکیشین|(نصب|دانلود)${ZW}(برنامه|اپ|اپلیکیشن))`,
);
const GREETING = new RegExp(`^(سلام|با${ZW}(عرض${ZW})?سلام|ضمن${ZW}عرض|کاربر(ان)?${ZW}(عزیز|گرامی|محترم)|همراهان${ZW}(عزیز|گرامی)|قابل${ZW}توجه)`);
const FILM_CARD = /نام\s*(اصلی|پارسی|فارسی|فیلم|سریال|انیمیشن)|امتیاز|ژانر|کارگردان/;
const APP_FILE = /\.(apk|xapk|apks|ipa|exe|zip|rar)$/i;

const playable = (s: Source): boolean => /^https?:\/\/\S+/i.test(s.url.trim()) && !isTrailer(s);

/** App-update notices and announcements that the catalogue lists as films. */
function isNotice(p: Poster): boolean {
  const title = p.title.trim();
  if (title && !/[A-Za-z]/.test(title) && PROMO_TITLE.test(title)) return true;
  const text = p.description.replace(/<[^>]+>/g, ' ').trim();
  if (GREETING.test(text) && !FILM_CARD.test(text.slice(0, 300))) return true;
  return p.sources.some((s) => APP_FILE.test(s.url.trim().split(/[?#]/)[0]!));
}

/** A series list never carries files (they are on its episodes), so a series is kept. */
export const playablePosters = (items: Poster[]): Poster[] => items.filter((p) => !isNotice(p) && (p.type === 'serie' || p.sources.some(playable)));

export const playableSeasons = (seasons: Season[]): Season[] =>
  seasons.map((s) => ({ ...s, episodes: s.episodes.filter((e) => e.sources.some(playable)) })).filter((s) => s.episodes.length > 0);
