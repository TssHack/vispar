import { useLocalSearchParams } from 'expo-router';
import { useCallback, useEffect, useState } from 'react';
import { ScrollView, View } from 'react-native';

import { posterPageMeta, usePageMeta } from '@/lib/pageMeta';
import { usePoster, useSeasons } from '@/api/hooks';
import { detailState } from '@/api/lookup';
import type { Episode, Season } from '@/api/types';
import { Button } from '@/components/Button';
import { DetailError, DetailHeader, DetailLoading } from '@/components/DetailHeader';
import { EpisodeRow } from '@/components/EpisodeRow';
import { useStatusScrim } from '@/components/StatusScrim';
import { DetailTopNav } from '@/components/DetailHeader';
import { Focusable } from '@/components/Focusable';
import { NotFound } from '@/components/NotFound';
import { QualitySheet } from '@/components/QualitySheet';
import { ErrorState, Skeleton } from '@/components/States';
import { Text } from '@/components/Text';
import { toast } from '@/components/Toast';
import { play, type PlayContext } from '@/external/actions';
import { useDragScroll } from '@/hooks/useDragScroll';
import { useLayout } from '@/hooks/useLayout';
import { useLastEpisode } from '@/library/store';
import { faNum } from '@/lib/format';
import { appPlatform } from '@/lib/platform';
import { clampSeason, locateEpisode, nextUp } from '@/lib/seasons';
import { pickSource } from '@/lib/sources';
import { getSettings } from '@/settings/store';
import { useTheme } from '@/theme/ThemeProvider';
import { tapSlop } from '@/theme/tokens';

const NO_SEASONS: Season[] = [];

export default function SeriesScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { colors } = useTheme();
  // Text must not run under the status bar once the backdrop has scrolled away (#91).
  const scrim = useStatusScrim();
  // Room inside the page's scroll view (the window width minus its scrollbar), for the episode columns.
  const { contentWidth } = useLayout();
  const { isTV, isWide, width, gutter } = useLayout();
  const seasonDrag = useDragScroll();
  const seriesId = Number(id);
  const q = usePoster('serie', seriesId);
  // Before any early return: hooks must run in the same order on every render.
  usePageMeta(posterPageMeta(q.data, 'serie'));
  const seasons = useSeasons(q.data ? seriesId : null);
  /** The season the viewer picked; until then, the one they were watching. */
  const [seasonIdx, setSeasonIdx] = useState<number | null>(null);
  const [picked, setPicked] = useState<{ episode: Episode; s: number; e: number } | null>(null);
  const last = useLastEpisode(seriesId);

  useEffect(() => setSeasonIdx(null), [seriesId]);

  const show = q.data;
  const list = seasons.data ?? NO_SEASONS;
  // Stable, so an episode row only re-renders for its own changes.
  const playEpisode = useCallback(
    (s: number, e: number) => {
      const ep = list[s]?.episodes[e];
      if (!ep || !show) return;
      const src = pickSource(ep.sources, getSettings().defaultQuality, { platform: appPlatform() });
      if (!src) {
        toast('برای این قسمت لینکی ثبت نشده', 'alert');
        return;
      }
      play(src, { type: 'serie', id: show.id, title: show.title, seasonIndex: s, episodeIndex: e });
    },
    [list, show],
  );
  const showMore = useCallback((episode: Episode, s: number, e: number) => setPicked({ episode, s, e }), []);

  const state = detailState(q);
  if (state === 'loading') return <DetailLoading />;
  if (state === 'error') return <DetailError error={q.error} onRetry={() => void q.refetch()} />;
  if (!show) return <NotFound />;

  // The saved episode found again by id: its position moves when the catalogue adds earlier files.
  const at = last ? locateEpisode(list, last) : null;
  const shownIdx = clampSeason(seasonIdx ?? at?.s ?? 0, list.length);
  const season = list[shownIdx];
  const totalEpisodes = list.reduce((n, s) => n + s.episodes.length, 0);
  const extraMeta = list.length ? `${faNum(list.length)} فصل · ${faNum(totalEpisodes)} قسمت` : undefined;
  const seasonLabel = (i: number) => (list[i]?.title ? faNum(list[i].title) : `فصل ${faNum(i + 1)}`);
  const ctxFor = (s: number, e: number): PlayContext => ({ type: 'serie', id: show.id, title: show.title, seasonIndex: s, episodeIndex: e });

  // Primary action: continue the last episode (or the next one if it was finished), else S1E1.
  const next = nextUp(list, last);
  const nextLabel = next ? `${next.resume ? 'ادامه‌ی' : 'پخش'} ${seasonLabel(next.s)} · قسمت ${faNum(next.e + 1)}` : '';

  const twoCols = isWide || isTV || width >= 700;
  // Episodes fill the width: two columns on tablets and TV, more on wide desktop windows.
  const epAvail = contentWidth - gutter * 2;
  // Smaller thumbnails on narrow phones, so the title keeps room next to them.
  const epArtW = width < 400 ? 112 : 136;
  const epCols = !twoCols ? 1 : isTV ? 2 : Math.max(2, Math.floor((epAvail + 14) / (440 + 14)));
  const epWidth = twoCols ? (isTV ? Math.min(560, (epAvail - 16) / 2) : Math.floor((epAvail - 14 * (epCols - 1)) / epCols)) : undefined;

  return (
    <View style={{ flex: 1, backgroundColor: colors.bg }}>
    <DetailTopNav />
    <ScrollView style={{ flex: 1, backgroundColor: colors.bg }} contentContainerStyle={{ paddingBottom: 48 }} onScroll={scrim.onScroll} scrollEventThrottle={32}>
      <DetailHeader
        poster={show}
        extraMeta={extraMeta}
        actions={
          next ? (
            <Button
              label={nextLabel}
              icon="play"
              size="lg"
              hasTVPreferredFocus={isTV}
              style={{ flexGrow: 1 }}
              onPress={() => {
                setSeasonIdx(next.s);
                playEpisode(next.s, next.e);
              }}
            />
          ) : seasons.isLoading ? (
            <Button label="در حال بارگذاری قسمت‌ها" icon="play" size="lg" loading style={{ flexGrow: 1 }} />
          ) : null
        }
      >
        {seasons.isLoading ? (
          <View style={{ gap: 12 }}>
            <Skeleton style={{ height: 50, borderRadius: 16 }} />
            {[0, 1, 2].map((i) => (
              <Skeleton key={i} style={{ height: 78, borderRadius: 12 }} />
            ))}
          </View>
        ) : seasons.error ? (
          <ErrorState error={seasons.error} onRetry={() => seasons.refetch()} compact />
        ) : list.length === 0 ? (
          <Text size={13} color="muted">
            هنوز قسمتی برای این سریال ثبت نشده است.
          </Text>
        ) : (
          <View style={{ gap: 14 }}>
            <ScrollView ref={seasonDrag} horizontal showsHorizontalScrollIndicator={false}>
              <View accessibilityRole="tablist" style={{ flexDirection: 'row', gap: 6, padding: 5, borderRadius: 16, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.line }}>
                {list.map((s, i) => {
                  const active = i === shownIdx;
                  return (
                    <Focusable
                      key={s.id || i}
                      onPress={() => setSeasonIdx(i)}
                      accessibilityRole="tab"
                      aria-selected={active}
                      hitSlop={tapSlop(40)}
                      ringRadius={12}
                      style={{ minWidth: 84, height: 40, paddingHorizontal: 14, borderRadius: 12, alignItems: 'center', justifyContent: 'center', backgroundColor: active ? colors.chipActiveBg : 'transparent' }}
                    >
                      <Text size={14} weight={active ? 800 : 600} color={active ? colors.chipActiveText : 'text2'} line={1.4}>
                        {seasonLabel(i)}
                      </Text>
                    </Focusable>
                  );
                })}
              </View>
            </ScrollView>

            <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' }}>
              <Text size={16} weight={800} accessibilityRole="header">
                قسمت‌ها
              </Text>
              <Text size={12} color="muted">
                {faNum(season?.episodes.length ?? 0)} قسمت
              </Text>
            </View>

            <View style={{ gap: 14, flexDirection: twoCols ? 'row' : 'column', flexWrap: 'wrap' }}>
              {(season?.episodes ?? []).map((ep, i) => (
                <EpisodeRow
                  key={ep.id || i}
                  show={show}
                  episode={ep}
                  season={shownIdx}
                  index={i}
                  current={at?.s === shownIdx && at.e === i}
                  width={epWidth}
                  artWidth={epArtW}
                  onPlay={playEpisode}
                  onMore={showMore}
                />
              ))}
            </View>
          </View>
        )}
      </DetailHeader>

      <QualitySheet
        visible={!!picked}
        onClose={() => setPicked(null)}
        title={picked?.episode.title ? faNum(picked.episode.title) : picked ? `قسمت ${faNum(picked.e + 1)}` : ''}
        subtitle={picked ? `${show.title} · ${seasonLabel(picked.s)} · قسمت ${faNum(picked.e + 1)}` : undefined}
        sources={picked?.episode.sources ?? []}
        ctx={picked ? ctxFor(picked.s, picked.e) : ctxFor(0, 0)}
      />
    </ScrollView>
      {scrim.view}
    </View>
  );
}
