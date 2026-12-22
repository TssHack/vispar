import { SIDE_RAIL_WIDTH } from './tvLayout';

type Window = { contentWidth: number; gutter: number; posterWidth: number; isTV: boolean; isWide: boolean };

/** Columns, card width and gap of the poster grid. Cards grow to fill the row, and there are never fewer than three. */
export function gridMetrics({ contentWidth, gutter, posterWidth, isTV, isWide }: Window) {
  const usable = contentWidth - (isTV ? SIDE_RAIL_WIDTH : 0) - gutter * 2;
  const gap = isTV ? 22 : isWide ? 18 : 10;
  const minCell = isWide || isTV ? posterWidth : Math.round(posterWidth * 0.88);
  const columns = Math.max(3, Math.floor((usable + gap) / (minCell + gap)));
  return { columns, cell: Math.floor((usable - gap * (columns - 1)) / columns), gap };
}
