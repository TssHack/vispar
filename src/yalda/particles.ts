/** One thing that falls. Distances are fractions of the area it falls in, so one set fits every screen. */
export type Particle = {
  kind: 'snow' | 'seed' | 'pomegranate';
  left: number;
  size: number;
  duration: number;
  /** How far into its fall it is when the screen appears, so the sky is full from the first frame. */
  start: number;
  /** Sideways drift in pixels. */
  sway: number;
  opacity: number;
};

const RANGES = {
  snow: { size: [3, 8], seconds: [9, 17], sway: [8, 26], opacity: [0.45, 0.95] },
  seed: { size: [7, 12], seconds: [6, 10], sway: [4, 14], opacity: [0.4, 0.65] },
  pomegranate: { size: [20, 30], seconds: [11, 15], sway: [10, 20], opacity: [0.75, 0.9] },
} as const;

/**
 * Spread evenly by the golden ratio: it looks random, never clumps, and is the same on every render.
 * Bigger flakes fall faster and are clearer, which reads as being closer.
 */
export function particles(kind: Particle['kind'], count: number): Particle[] {
  const range = RANGES[kind];
  const spread = (i: number, salt: number) => (((i + 1) * 0.618034 + salt) % 1 + 1) % 1;
  const between = ([low, high]: readonly [number, number], t: number) => low + (high - low) * t;
  return Array.from({ length: count }, (_, i) => {
    const near = spread(i * 3, 0.17);
    return {
      kind,
      left: spread(i, 0.05),
      size: Math.round(between(range.size, near) * 10) / 10,
      duration: Math.round(between(range.seconds, 1 - near) * 1000),
      start: spread(i * 7, 0.43),
      sway: Math.round(between(range.sway, spread(i * 5, 0.71))) * (i % 2 ? 1 : -1),
      opacity: Math.round(between(range.opacity, near) * 100) / 100,
    };
  });
}

/** How many of each: fewer on a TV box, more on a large desktop window. */
export function snowCount(width: number, tv: boolean): number {
  if (tv) return 12;
  return Math.round(Math.min(44, Math.max(16, width / 24)));
}
