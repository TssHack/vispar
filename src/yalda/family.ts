import type { Poster } from '@/api/types';

const FAMILY = /انیمیشن|انیمه|کارتون|خانوادگی|کودک/;
const NOT_FAMILY = /ترسناک|وحشت|جنایی|جنگی|بزرگسال/;

/** Titles to watch together, judged only by their genres. */
export function familyPicks(items: Poster[], limit = 20): Poster[] {
  return items
    .filter((p) => p.genres.some((g) => FAMILY.test(g.title)) && !p.genres.some((g) => NOT_FAMILY.test(g.title)))
    .slice(0, limit);
}
