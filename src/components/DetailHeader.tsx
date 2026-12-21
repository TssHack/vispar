import { parseDescription } from '@/lib/description';
import { router } from 'expo-router';
import { LinearGradient } from 'expo-linear-gradient';
import { useMemo, useState } from 'react';
import { ActivityIndicator, Platform, Share, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { knownPosters } from '@/api/hooks';
import type { ContentType, Poster } from '@/api/types';
import { useLayout } from '@/hooks/useLayout';
import { toggleFavorite, useIsFavorite } from '@/library/store';
import { genreRoute } from '@/lib/catalogRoutes';
import { faNum, faScore, faYear, joinMeta } from '@/lib/format';
import { useTheme } from '@/theme/ThemeProvider';
import { radius, tapSlop } from '@/theme/tokens';

import { TopNav } from './AppNav';
import { Art } from './Art';
import { ImdbBadge } from './Badges';
import { Button } from './Button';
import { Focusable } from './Focusable';
import { Icon } from './Icon';
import { Rail } from './Rail';
import { ErrorState } from './States';
import { Text } from './Text';
import { toast } from './Toast';

export function goBack() {
  if (router.canGoBack()) router.back();
  else router.replace('/');
}

/**
 * Back to the previous screen, over the top of a movie or series page (and its loading state).
 * Phones and tablets get a round icon button under the status bar; on a desktop-width web page,
 * below the top bar, it also says «بازگشت». Not on TV, where the remote's Back key does this.
 */
export function BackButton() {
  const { isTV, isWeb, isWide, gutter } = useLayout();
  const insets = useSafeAreaInsets();
  if (isTV) return null;
  const labelled = isWeb && isWide;
  return (
    <View pointerEvents="box-none" style={{ position: 'absolute', top: labelled ? 16 : insets.top + 12, right: gutter, left: gutter, flexDirection: 'row' }}>
      <Focusable
        onPress={goBack}
        accessibilityRole="button"
        accessibilityLabel="بازگشت"
        ringRadius={14}
        style={{
          height: 44,
          minWidth: 44,
          paddingHorizontal: labelled ? 14 : 0,
          gap: 6,
          flexDirection: 'row',
          borderRadius: 14,
          backgroundColor: 'rgba(8,8,12,0.55)',
          borderWidth: 1,
          borderColor: 'rgba(255,255,255,0.12)',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <Icon name="back" size={20} color="#F4F1EA" />
        {labelled ? (
          <Text size={14} weight={700} color="#F4F1EA">
            بازگشت
          </Text>
        ) : null}
      </Focusable>
    </View>
  );
}

/** A movie or series page without its title yet: the top bar and back button are already in place. */
function DetailPlaceholder({ children }: { children: React.ReactNode }) {
  const { colors } = useTheme();
  const { isWeb, isWide } = useLayout();
  return (
    <View style={{ flex: 1, backgroundColor: colors.bg }}>
      {isWeb && isWide ? <TopNav /> : null}
      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
        {children}
        <BackButton />
      </View>
    </View>
  );
}

/** Loading state of a movie or series page. */
export function DetailLoading() {
  const { colors } = useTheme();
  return (
    <DetailPlaceholder>
      <ActivityIndicator color={colors.accent} />
    </DetailPlaceholder>
  );
}

/** The title could not be fetched, which is not the same as a title that does not exist. */
export function DetailError({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <DetailPlaceholder>
      <ErrorState error={error} onRetry={onRetry} />
    </DetailPlaceholder>
  );
}

/**
 * The desktop top bar for movie and series pages. Rendered by the page above its ScrollView, as the
 * tab pages do, so the bar stays put and the page's scrollbar starts below it.
 */
export function DetailTopNav() {
  const { isWeb, isWide } = useLayout();
  return isWeb && isWide ? <TopNav /> : null;
}

export function sharePoster(p: Pick<Poster, 'type' | 'id' | 'title'>) {
  const path = p.type === 'serie' ? `/series/${p.id}` : `/movie/${p.id}`;
  if (Platform.OS === 'web' && typeof window !== 'undefined') {
    const url = `${window.location.origin}${path}`;
    if (navigator.share) navigator.share({ title: p.title, url }).catch(() => {});
    else navigator.clipboard?.writeText(url).then(() => toast('لینک صفحه کپی شد', 'check'));
    return;
  }
  Share.share({ message: `${p.title} — ویسپار\nvispar:/${path}` }).catch(() => {});
}

/** Bookmark + share, shown next to each page's primary action. */
export function SecondaryActions({ poster }: { poster: Poster }) {
  const fav = useIsFavorite(poster.type, poster.id);
  return (
    <>
      <Button
        icon={fav ? 'bookmarkFilled' : 'bookmark'}
        variant="surface"
        size="lg"
        accessibilityLabel={fav ? 'حذف از لیست من' : 'افزودن به لیست من'}
        onPress={() => {
          const on = toggleFavorite(poster);
          toast(on ? 'به لیست من اضافه شد' : 'از لیست من حذف شد', on ? 'bookmarkFilled' : 'bookmark');
        }}
      />
      <Button icon="share" variant="surface" size="lg" accessibilityLabel="اشتراک‌گذاری" onPress={() => sharePoster(poster)} />
    </>
  );
}

/** Same type, sharing a genre, best-rated first. Built from what the app already loaded. */
function useSimilar(poster: Poster) {
  return useMemo(() => {
    const titles = new Set(poster.genres.map((g) => g.title));
    if (!titles.size) return [];
    return knownPosters()
      .filter((p) => p.type === poster.type && p.id !== poster.id)
      .map((p) => ({ p, score: p.genres.filter((g) => titles.has(g.title)).length }))
      .filter((x) => x.score > 0)
      .sort((a, b) => b.score - a.score || b.p.imdb - a.p.imdb)
      .slice(0, 16)
      .map((x) => x.p);
  }, [poster]);
}

type Props = {
  poster: Poster;
  extraMeta?: string;
  /** Primary action row (play button etc.); SecondaryActions are appended. */
  actions?: React.ReactNode;
  children?: React.ReactNode;
};

/** Shared layout for movie and series pages: backdrop, poster, info, actions, sections, similar. */
export function DetailHeader({ poster, extraMeta, actions, children }: Props) {
  const { colors } = useTheme();
  const { isWide, isTV, isWeb, gutter, maxContent, width } = useLayout();
  const [expanded, setExpanded] = useState(false);
  const similar = useSimilar(poster);
  const big = isWide || isTV;
  const backdropH = big && !isTV ? Math.round(Math.min(640, Math.max(460, width * 0.24))) : big ? 460 : 340;
  const posterW = big ? 220 : 108;

  const meta = joinMeta(
    faYear(poster.year),
    poster.duration ? faNum(poster.duration) : null,
    extraMeta,
    poster.country.map((c) => c.title).filter(Boolean).slice(0, 2).join('، '),
  );
  const genres = poster.genres.filter((g, i, all) => all.findIndex((x) => x.title === g.title) === i);

  const info = (
    <View style={{ flex: 1, gap: 10, paddingBottom: big ? 0 : 4 }}>
      {poster.type === 'serie' ? (
        <View style={{ alignSelf: 'flex-start', backgroundColor: colors.surface2, borderRadius: 999, paddingHorizontal: 10 }}>
          <Text size={12} weight={700} line={1.8}>
            سریال
          </Text>
        </View>
      ) : null}
      <Text size={big ? 44 : 26} weight={800} line={1.2} accessibilityRole="header">
        {poster.title}
      </Text>
      {meta ? (
        <Text size={big ? 15 : 13} color="text2">
          {meta}
        </Text>
      ) : null}
      <View style={{ flexDirection: 'row', gap: 8, flexWrap: 'wrap' }}>
        <ImdbBadge score={poster.imdb} size="md" />
        {faScore(poster.rating) ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 4, backgroundColor: colors.surface2, borderRadius: 7, paddingHorizontal: 8 }}>
            <Icon name="star" size={12} color={colors.accent} />
            <Text size={12} weight={700} line={1.8}>
              ویسپار {faScore(poster.rating)}
            </Text>
          </View>
        ) : null}
      </View>
      {big && genres.length ? <GenreChips type={poster.type} genres={genres.map((g) => g.title)} /> : null}
    </View>
  );

  const parsed = useMemo(() => parseDescription(poster.description), [poster.description]);
  const people = ([['director', 'کارگردان'], ['cast', 'ستارگان'], ['language', 'زبان'], ['ageRating', 'رده‌ی سنی'], ['network', 'شبکه']] as const)
    .map(([key, label]) => ({ label, value: parsed.fields[key] }))
    .filter((f) => f.value);

  const description = parsed.synopsis || people.length ? (
    // Phones keep a readable 820px cap; on wide screens it runs the full width of the page, under the poster.
    <View style={{ gap: 6, maxWidth: big ? undefined : 820 }}>
      {parsed.synopsis ? (
        <>
          <Text size={16} weight={800} accessibilityRole="header">
            داستان
          </Text>
          <Text size={big ? 15 : 14} color="text2" line={1.9} numberOfLines={expanded ? undefined : 4}>
            {parsed.synopsis}
          </Text>
        </>
      ) : null}
      {people.length ? (
        <View style={{ gap: 4, marginTop: parsed.synopsis ? 6 : 0 }}>
          {people.map((f) => (
            <Text key={f.label} size={13} color="text2" line={1.7}>
              <Text size={13} weight={700}>{f.label}: </Text>
              {f.value}
            </Text>
          ))}
        </View>
      ) : null}
      {parsed.synopsis.length > 180 ? (
        <Focusable onPress={() => setExpanded((e) => !e)} accessibilityRole="button" hitSlop={tapSlop(29)} ringRadius={8} style={{ alignSelf: 'flex-start', paddingVertical: 4 }}>
          <Text size={13} weight={700} color="accentText">
            {expanded ? 'بستن' : 'بیشتر بخوانید'}
          </Text>
        </Focusable>
      ) : null}
    </View>
  ) : null;

  // Wraps instead of squeezing: a long play label moves to its own row on narrow phones rather than being cut to a few letters.
  const actionRow = (
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10, maxWidth: big ? 640 : undefined }}>
      {actions}
      <SecondaryActions poster={poster} />
    </View>
  );

  return (
    <View>
      <Art uri={poster.cover || poster.image} seed={poster.id} radius={0} style={{ height: backdropH }}>
        <LinearGradient colors={['rgba(8,8,12,0.45)', 'rgba(8,8,12,0)', 'rgba(8,8,12,0.6)', colors.bg]} locations={[0, 0.3, 0.7, 1]} style={StyleSheet.absoluteFill} />
        <BackButton />
      </Art>

      <View style={{ marginTop: -(big ? backdropH - 200 : 110), paddingHorizontal: gutter, gap: big ? 28 : 18, width: '100%', maxWidth: big ? maxContent : undefined, alignSelf: 'center' }}>
        <View style={{ flexDirection: 'row', alignItems: big ? 'flex-start' : 'flex-end', gap: big ? 32 : 16 }}>
          <Art
            uri={poster.image}
            seed={poster.id}
            radius={radius.poster}
            style={{ width: posterW, height: posterW * 1.5, borderWidth: 1, borderColor: 'rgba(255,255,255,0.08)' }}
          />
          {big ? (
            <View style={{ flex: 1, gap: 20, paddingTop: 80 }}>
              {info}
              {actionRow}
            </View>
          ) : (
            info
          )}
        </View>

        {!big && genres.length ? <GenreChips type={poster.type} genres={genres.map((g) => g.title)} /> : null}
        {!big ? actionRow : null}
        {/* On wide screens too the story starts under the poster and uses the page's full width,
            instead of being squeezed into the column beside the poster. */}
        {description}
        {children}
      </View>

      {similar.length ? (
        <View style={{ width: '100%', maxWidth: big ? maxContent : undefined, alignSelf: 'center', marginTop: 12 }}>
          <Rail title={poster.type === 'serie' ? 'سریال‌های مشابه' : 'فیلم‌های مشابه'} items={similar} />
        </View>
      ) : null}
    </View>
  );
}

function GenreChips({ type, genres }: { type: ContentType; genres: string[] }) {
  const { colors } = useTheme();
  return (
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
      {genres.map((g) => (
        <Focusable
          key={g}
          onPress={() => router.navigate(genreRoute(type, g))}
          accessibilityRole="link"
          accessibilityLabel={`ژانر ${g}`}
          // Half of the gap between wrapped rows: more would take touches from the row next to it.
          hitSlop={4}
          ringRadius={999}
          style={{ paddingHorizontal: 12, paddingVertical: 4, borderRadius: 999, borderWidth: 1, borderColor: colors.line }}
        >
          <Text size={12} color="text2">
            {g}
          </Text>
        </Focusable>
      ))}
    </View>
  );
}
