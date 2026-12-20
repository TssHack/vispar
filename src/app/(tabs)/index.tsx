import { router } from 'expo-router';
import { useMemo } from 'react';
import { ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { fromSaved, useLiveList } from '@/api/hooks';
import { usePageMeta } from '@/lib/pageMeta';
import type { Poster } from '@/api/types';
import { Chip } from '@/components/Chip';
import { Focusable } from '@/components/Focusable';
import { Footer } from '@/components/Footer';
import { HeroCarousel } from '@/components/Hero';
import { Icon } from '@/components/Icon';
import { Logo } from '@/components/Logo';
import { ContinueRail, Rail } from '@/components/Rail';
import { optionsFrom } from '@/filters/filters';
import { genreRoute } from '@/lib/catalogRoutes';
import { useLayout } from '@/hooks/useLayout';
import { useDragScroll } from '@/hooks/useDragScroll';
import { continueWatching, useFavorites, useProgressMap } from '@/library/store';
import { settingsStore } from '@/settings/store';
import { useTheme } from '@/theme/ThemeProvider';
import { isDesktopApp } from '@/update/target';
import { YaldaBanner } from '@/yalda/Banner';
import { familyPicks } from '@/yalda/family';
import { YaldaSnow } from '@/yalda/Snow';

function HeaderButton({ icon, label, onPress }: { icon: 'search' | 'settings'; label: string; onPress: () => void }) {
  const { colors } = useTheme();
  return (
    <Focusable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={label}
      ringRadius={14}
      style={{ width: 44, height: 44, borderRadius: 14, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.line, alignItems: 'center', justifyContent: 'center' }}
    >
      <Icon name={icon} size={20} />
    </Focusable>
  );
}

export default function Home() {
  const { colors, yalda } = useTheme();
  usePageMeta({ title: 'تماشای فیلم و سریال با زیرنویس فارسی', description: 'ویسپار؛ تماشای فیلم و سریال با زیرنویس فارسی و دوبله روی موبایل، تلویزیون و کامپیوتر.', path: '/' });
  const { isTV, isWide, isWeb, gutter, bp, maxContent } = useLayout();
  const genreDrag = useDragScroll();
  const insets = useSafeAreaInsets();
  const sections = settingsStore.use((s) => s.home);
  const movies = useLiveList('movie');
  const series = useLiveList('serie');
  const favorites = useFavorites();
  const progress = useProgressMap();

  const movieList = movies.items;
  const seriesList = series.items;
  const both = useMemo(() => [...movieList, ...seriesList], [movieList, seriesList]);
  const genres = useMemo(() => optionsFrom(both).genres, [both]);
  const featured = useMemo(() => {
    const withCover = (l: Poster[]) => l.filter((p) => p.cover);
    return [...withCover(movieList).slice(0, 4), ...withCover(seriesList).slice(0, 2)].slice(0, 6);
  }, [movieList, seriesList]);
  const topRated = useMemo(() => [...both].filter((p) => p.imdb > 0).sort((a, b) => b.imdb - a.imdb).slice(0, 20), [both]);
  const cont = useMemo(() => continueWatching(progress).slice(0, 15), [progress]);
  const myList = useMemo(() => favorites.map((f) => fromSaved(f.poster)), [favorites]);
  const genreRails = useMemo(
    () => genres.slice(0, 3).map((g) => ({ g, items: both.filter((p) => p.genres.some((x) => x.title === g)).slice(0, 20) })).filter((r) => r.items.length >= 4),
    [genres, both],
  );
  const family = useMemo(() => (yalda === 'off' ? [] : familyPicks(both)), [both, yalda]);
  const phone = bp === 'phone' || bp === 'tablet';

  return (
    <View style={{ flex: 1 }}>
      <ScrollView style={{ flex: 1, backgroundColor: colors.bg }} contentContainerStyle={{ paddingTop: phone ? insets.top : 0, paddingBottom: 40 }}>
        {phone ? (
          <View style={{ height: 60, paddingHorizontal: gutter, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
            <Logo size={30} />
            <View style={{ flexDirection: 'row', gap: 8 }}>
              <HeaderButton icon="settings" label="تنظیمات" onPress={() => router.navigate('/settings')} />
              <HeaderButton icon="search" label="جستجو" onPress={() => router.navigate('/search')} />
            </View>
          </View>
        ) : null}

        <View style={{ width: '100%', maxWidth: isWide ? maxContent : undefined, alignSelf: 'center' }}>
          <HeroCarousel items={featured} loading={movies.isLoading} preferredFocus={isTV} />

          {genres.length > 0 && !isTV ? (
            <ScrollView ref={genreDrag} horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 8, paddingHorizontal: gutter, paddingTop: 18 }} accessibilityLabel="ژانرها">
              {genres.slice(0, 12).map((g) => (
                <Chip key={g} label={g} onPress={() => router.navigate(genreRoute('movie', g))} />
              ))}
            </ScrollView>
          ) : null}

          <YaldaBanner />
          {family.length >= 4 ? <Rail title="شب یلدا، دور هم" subtitle="انیمیشن و خانوادگی، از میان تازه‌ها" items={family} showType steady /> : null}

          {sections.continueWatching ? <ContinueRail title="ادامه‌ی تماشا" items={cont} seeAll="/library" /> : null}
          {sections.myList && myList.length ? <Rail title="لیست من" items={myList} seeAll="/library" showType /> : null}

          {sections.movies ? (
            <Rail
              title="تازه‌ترین فیلم‌ها"
              items={movieList}
              steady
              loading={movies.isLoading}
              error={movies.error}
              onRetry={() => movies.refetch()}
              seeAll="/movies"
              firstFocused={false}
              onEndReached={() => movies.hasNextPage && !movies.isFetchingNextPage && movies.fetchNextPage()}
            />
          ) : null}
          {sections.series ? (
            <Rail
              title="سریال‌های جدید"
              items={seriesList}
              steady
              loading={series.isLoading}
              error={series.error}
              onRetry={() => series.refetch()}
              seeAll="/series"
              onEndReached={() => series.hasNextPage && !series.isFetchingNextPage && series.fetchNextPage()}
            />
          ) : null}
          {sections.topRated && topRated.length >= 4 ? <Rail title="برترین‌ها از نظر IMDb" subtitle="از میان فیلم‌ها و سریال‌های تازه" items={topRated} showType steady /> : null}
          {sections.genres ? genreRails.map((r) => <Rail key={r.g} title={r.g} items={r.items} showType steady />) : null}
        </View>

        {/* The footer is the website's: download links and install prompts mean nothing inside the installed desktop app. */}
        {isWeb && isWide && !isDesktopApp ? <Footer /> : null}
      </ScrollView>
      <YaldaSnow />
    </View>
  );
}
