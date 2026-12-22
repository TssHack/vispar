import { ActivityIndicator, FlatList, RefreshControl, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import type { Poster } from '@/api/types';
import { useLayout } from '@/hooks/useLayout';
import { useFocusClaim } from '@/lib/focusClaim';
import { gridMetrics } from '@/lib/gridLayout';
import { useTheme } from '@/theme/ThemeProvider';

import { PosterCard } from './PosterCard';
import { EmptyState, ErrorState, Skeleton } from './States';
import { Text } from './Text';

type Props = {
  title: string;
  items: Poster[];
  loading: boolean;
  error: unknown;
  refreshing?: boolean;
  onRefresh?: () => void;
  /** Used by the error state; a full refresh when not given. */
  onRetry?: () => void;
  onEndReached?: () => void;
  loadingMore?: boolean;
  /** The next page could not be fetched. Stays true while it is tried again. */
  moreFailed?: boolean;
  header?: React.ReactNode;
  showType?: boolean;
  emptyTitle?: string;
  /** Custom empty state (e.g. for active filters). */
  empty?: React.ReactElement;
};

/** Responsive poster grid with infinite scroll. */
export function CatalogGrid({
  title,
  items,
  loading,
  error,
  refreshing,
  onRefresh,
  onRetry = onRefresh,
  onEndReached,
  loadingMore,
  moreFailed,
  header,
  showType,
  emptyTitle = 'چیزی پیدا نشد',
  empty,
}: Props) {
  const { colors } = useTheme();
  const layout = useLayout();
  const { gutter, isTV, isWide, maxContent } = layout;
  const insets = useSafeAreaInsets();
  const { columns, cell, gap } = gridMetrics(layout);
  const phone = !isTV && !isWide;
  const focus = useFocusClaim(isTV);

  const Header = (
    <View style={{ gap: 14, paddingBottom: 16 }}>
      <Text size={isTV ? 30 : 26} weight={800} accessibilityRole="header">
        {title}
      </Text>
      {header}
    </View>
  );

  const skeleton = (
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap }}>
      {Array.from({ length: columns * 3 }).map((_, i) => (
        <Skeleton key={i} style={{ width: cell, height: cell * 1.5, borderRadius: 14 }} />
      ))}
    </View>
  );

  // While trying again the button stays in place, so a TV remote does not lose its focus; the first
  // title of the new page then takes it over.
  const footer =
    moreFailed && items.length ? (
      <ErrorState
        error={error}
        compact
        retrying={loadingMore}
        onRetry={() => {
          focus.handTo(items.length);
          onRetry?.();
        }}
      />
    ) : loadingMore ? (
      <ActivityIndicator color={colors.accent} style={{ marginVertical: 24 }} />
    ) : undefined;

  return (
    <FlatList
      key={columns}
      style={{ flex: 1, backgroundColor: colors.bg }}
      data={items}
      numColumns={columns}
      keyExtractor={(p) => `${p.type}-${p.id}`}
      columnWrapperStyle={{ gap }}
      contentContainerStyle={{
        paddingTop: phone ? insets.top + 14 : 14,
        paddingHorizontal: gutter,
        paddingBottom: 32,
        gap: gap + 8,
        width: '100%',
        maxWidth: isWide ? maxContent : undefined,
        alignSelf: 'center',
      }}
      ListHeaderComponent={Header}
      ListEmptyComponent={
        loading ? skeleton : error ? <ErrorState error={error} onRetry={onRetry} /> : empty ?? <EmptyState title={emptyTitle} />
      }
      ListFooterComponent={footer}
      renderItem={({ item, index }) => (
        <PosterCard poster={item} width={cell} showType={showType} hasTVPreferredFocus={focus.prefer(index)} onFocus={focus.claim} />
      )}
      onEndReached={onEndReached}
      onEndReachedThreshold={0.5}
      refreshControl={onRefresh && !isTV ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} tintColor={colors.accent} /> : undefined}
    />
  );
}
