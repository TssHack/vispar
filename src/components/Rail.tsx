import { Link, type Href } from 'expo-router';
import { memo, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { FlatList, View } from 'react-native';

import type { Poster } from '@/api/types';
import { useDragScroll } from '@/hooks/useDragScroll';
import { useLayout } from '@/hooks/useLayout';
import { useFocusClaim } from '@/lib/focusClaim';
import { keepPlace } from '@/lib/keepPlace';
import type { Progress } from '@/library/store';

import { FadeIn } from './FadeIn';
import { Icon } from './Icon';
import { ContinueCard } from './LandscapeCard';
import { PosterCard } from './PosterCard';
import { ErrorState, Skeleton } from './States';
import { Text } from './Text';

export function SectionHeader({ title, seeAll, subtitle }: { title: string; seeAll?: Href; subtitle?: string }) {
  const { gutter, isTV } = useLayout();
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: gutter, marginBottom: 12, gap: 12 }}>
      <View style={{ flexShrink: 1 }}>
        <Text size={isTV ? 22 : 18} weight={800} accessibilityRole="header">
          {title}
        </Text>
        {subtitle ? (
          <Text size={12} color="muted">
            {subtitle}
          </Text>
        ) : null}
      </View>
      {seeAll && !isTV ? (
        <Link href={seeAll} accessibilityLabel={`همه‌ی ${title}`} style={{ padding: 6 }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 2 }}>
            <Text size={13} weight={600} color="text2">
              همه
            </Text>
            <Icon name="chevronLeft" size={16} color="text2" />
          </View>
        </Link>
      ) : null}
    </View>
  );
}

type RailProps = {
  title: string;
  subtitle?: string;
  items: Poster[];
  loading?: boolean;
  error?: unknown;
  onRetry?: () => void;
  seeAll?: Href;
  onEndReached?: () => void;
  firstFocused?: boolean;
  showType?: boolean;
  /** For rows the catalogue adds to by itself. Not for rows that must follow what the viewer just did. */
  steady?: boolean;
};

/** The row's items without moving what the viewer is looking at: scrolled into the row, or on one of its cards on TV. */
function usePlace(items: Poster[], steady: boolean, isTV: boolean) {
  const [scrolled, setScrolled] = useState(false);
  const [focused, setFocused] = useState(false);
  const inside = steady && (scrolled || (isTV && focused));
  const shown = useRef(items);
  shown.current = useMemo(() => keepPlace(shown.current, items, inside), [items, inside]);

  const leaving = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => () => clearTimeout(leaving.current), []);
  // FlatList wants the same functions for its whole life.
  const handlers = useRef({
    onViewableItemsChanged: ({ viewableItems }: { viewableItems: { index?: number | null }[] }) => {
      if (viewableItems.length) setScrolled(!viewableItems.some((v) => v.index === 0));
    },
    onFocus: () => {
      clearTimeout(leaving.current);
      setFocused(true);
    },
    // Moving to the next card blurs this one first; only leaving the row counts.
    onBlur: () => {
      clearTimeout(leaving.current);
      leaving.current = setTimeout(() => setFocused(false), 200);
    },
  }).current;
  return { shown: shown.current, ...handlers };
}

const VIEWABILITY = { itemVisiblePercentThreshold: 50 };

/**
 * Horizontal row of posters. Memoised: the home page re-renders whenever the library changes (a
 * progress save every few seconds during playback), and rails whose items didn't change skip it.
 */
export const Rail = memo(function Rail({ title, subtitle, items, loading, error, onRetry, seeAll, onEndReached, firstFocused, showType, steady = false }: RailProps) {
  const { gutter, posterWidth, isTV } = useLayout();
  const gap = isTV ? 22 : 12;
  const focus = useFocusClaim(!!firstFocused);
  const place = usePlace(items, steady, isTV);
  const onFocus = useCallback(() => {
    focus.claim();
    place.onFocus();
  }, [focus, place.onFocus]);
  const drag = useDragScroll();
  if (!loading && !error && items.length === 0) return null;
  return (
    <FadeIn style={{ marginTop: 24 }}>
      <SectionHeader title={title} subtitle={subtitle} seeAll={seeAll} />
      {error && items.length === 0 ? (
        <ErrorState error={error} onRetry={onRetry} compact />
      ) : loading && items.length === 0 ? (
        <View style={{ flexDirection: 'row', gap, paddingHorizontal: gutter, overflow: 'hidden' }}>
          {[0, 1, 2, 3, 4, 5].map((i) => (
            <Skeleton key={i} style={{ width: posterWidth, height: posterWidth * 1.5, borderRadius: 14 }} />
          ))}
        </View>
      ) : (
        <FlatList
          ref={drag}
          horizontal
          data={place.shown}
          keyExtractor={(p) => `${p.type}-${p.id}`}
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={{ paddingHorizontal: gutter, gap, paddingVertical: isTV ? 12 : 4 }}
          renderItem={({ item, index }) => <PosterCard poster={item} width={posterWidth} showType={showType} hasTVPreferredFocus={focus.prefer(index)} onFocus={onFocus} onBlur={place.onBlur} />}
          onViewableItemsChanged={place.onViewableItemsChanged}
          viewabilityConfig={VIEWABILITY}
          onEndReached={onEndReached}
          onEndReachedThreshold={0.6}
          initialNumToRender={7}
          windowSize={5}
        />
      )}
    </FadeIn>
  );
});

/** "Continue watching" row of landscape cards with progress. */
export function ContinueRail({ title, items, seeAll }: { title: string; items: Progress[]; seeAll?: Href }) {
  const { gutter, cardWidth, isTV } = useLayout();
  const drag = useDragScroll();
  if (!items.length) return null;
  return (
    <View style={{ marginTop: 24 }}>
      <SectionHeader title={title} seeAll={seeAll} />
      <FlatList
        ref={drag}
        horizontal
        data={items}
        keyExtractor={(p) => p.key}
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={{ paddingHorizontal: gutter, gap: isTV ? 22 : 12, paddingVertical: isTV ? 12 : 4 }}
        renderItem={({ item }) => <ContinueCard item={item} width={cardWidth} removable={!isTV} />}
      />
    </View>
  );
}
