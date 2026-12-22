import { SIDE_RAIL_WIDTH } from './tvLayout';

type Window = { width: number; contentWidth: number; gutter: number; posterWidth: number; cardWidth: number; maxContent: number; isTV: boolean; isWide: boolean };
type Cells = { columns: number; cell: number };

/** Columns and widths on the library page: posters, continue-watching cards and history rows. */
export function libraryMetrics({ width, contentWidth, gutter, posterWidth, cardWidth, maxContent, isTV, isWide }: Window): { gap: number; posters: Cells; cards: Cells; history: Cells } {
  const usable = Math.min(contentWidth - (isTV ? SIDE_RAIL_WIDTH : 0), isWide ? maxContent : width) - gutter * 2;
  const gap = isTV ? 22 : isWide ? 18 : 10;
  const fit = (min: number) => Math.floor((usable + gap) / (min + gap));
  const cells = (columns: number): Cells => ({ columns, cell: Math.floor((usable - gap * (columns - 1)) / columns) });
  return {
    gap,
    posters: cells(Math.max(3, fit(isWide || isTV ? posterWidth : posterWidth * 0.88))),
    cards: cells(Math.max(2, fit(cardWidth))),
    // Rows of about 400px on wide screens instead of one narrow centred list.
    history: cells(Math.max(1, fit(400))),
  };
}
