type Window = { width: number; contentWidth: number; gutter: number; isWide: boolean; isTV: boolean };

export type TitleMetrics = {
  /** Height of the picture behind the top of the page. */
  backdrop: number;
  /** Width of the poster. */
  poster: number;
  /** Episodes beside each other. */
  columns: number;
  /** Width of an episode, or null when it fills the line. */
  episode: number | null;
  /** Width of an episode's picture. */
  art: number;
};

/** The sizes of a film or series page. */
export function titleMetrics({ width, contentWidth, gutter, isWide, isTV }: Window): TitleMetrics {
  const big = isWide || isTV;
  const room = contentWidth - gutter * 2;
  // Episodes fill the width: two columns on tablets and TV, more on wide desktop windows.
  const several = big || width >= 700;
  const columns = !several ? 1 : isTV ? 2 : Math.max(2, Math.floor((room + 14) / (440 + 14)));
  return {
    backdrop: isTV ? 460 : isWide ? Math.round(Math.min(640, Math.max(460, width * 0.24))) : 340,
    poster: big ? 220 : 108,
    columns,
    episode: !several ? null : isTV ? Math.min(560, (room - 16) / 2) : Math.floor((room - 14 * (columns - 1)) / columns),
    // Smaller pictures on narrow phones, so the title keeps room next to them.
    art: width < 400 ? 112 : 136,
  };
}
