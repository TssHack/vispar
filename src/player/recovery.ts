import type { Source } from '@/api/types';
import { containerOf, isTrailer } from '@/lib/containers';
import { qualityRank } from '@/lib/format';

export function failureKind(message = '') {
  if (/401|403|404|cleartext|not_supported|unsupported|decode|codec|format|demux/i.test(message)) return 'source';
  if (/network|timed? ?out|connect|unknownhost|unresolved|\b50[0234]\b/i.test(message)) return 'network';
  return 'unknown';
}

export function shouldTryDecoder(message: string, failures: number) {
  if (failures >= 2 || /\b40[134]\b|cleartext|network|timeout/i.test(message)) return false;
  return /decoder|decode|codec|format|unsupported|not_supported|not supported|demuxer|exceeds/i.test(message);
}

// Do not spend the viewer's data on a higher resolution or replace a trailer with a movie.
export function alternatives(current: Source, sources: Source[], failed: string[]) {
  const seen = new Set([...failed, current.url]);
  const rank = qualityRank(current.quality);
  if (isTrailer(current)) return [];
  return sources.filter(s => {
    if (!s.url || seen.has(s.url) || isTrailer(s)) return false;
    seen.add(s.url);
    return true;
  }).sort((a, b) => {
    const score = (s: Source) => {
      const q = qualityRank(s.quality);
      return q > rank ? -q : q;
    };
    return score(b) - score(a);
  });
}

export function recovery(current: Source, sources: Source[], failed: string[], message: string) {
  if (failed.length >= 2) return null;
  if (!failed.length && failureKind(message) === 'network') return current;
  const rank = qualityRank(current.quality);
  return alternatives(current, sources, failed).find(s => {
    const quality = qualityRank(s.quality);
    return quality > 0 && quality <= rank;
  }) ?? null;
}

// Only allow fixed vocabulary and numeric fields. Error strings can contain signed URLs.
export function diagnostic(platform: string, source: Source, message: string, attempt: number, position: number) {
  return [
    'Vispar ' + platform,
    'error=' + failureKind(message),
    'format=' + (containerOf(source) ?? 'unknown'),
    'resolution=' + (qualityRank(source.quality) || 'unknown'),
    'attempt=' + attempt,
    'position=' + Math.floor(position),
  ].join('\n');
}
