import { useLocalSearchParams } from 'expo-router';
import { useEffect, useMemo, useState } from 'react';
import { TextInput, View } from 'react-native';

import { useSearch } from '@/api/hooks';
import { usePageMeta } from '@/lib/pageMeta';
import { CatalogGrid } from '@/components/CatalogGrid';
import { Chip } from '@/components/Chip';
import { Focusable } from '@/components/Focusable';
import { Icon } from '@/components/Icon';
import { useLayout } from '@/hooks/useLayout';
import { faNum } from '@/lib/format';
import { clearSearches, forgetSearch, recentStore, rememberSearch } from '@/search/store';
import { Text } from '@/components/Text';
import { useTheme } from '@/theme/ThemeProvider';
import { MIN_TAP, tapSlop } from '@/theme/tokens';

type Filter = 'all' | 'movie' | 'serie';

export default function Search() {
  const { colors } = useTheme();
  const { isTV } = useLayout();
  const params = useLocalSearchParams<{ q?: string; at?: string }>();
  // Result pages are not canonical content.
  usePageMeta({ title: 'جستجو', path: null });
  const [query, setQuery] = useState(params.q ?? '');
  const [filter, setFilter] = useState<Filter>('all');
  const { search, waiting } = useSearch(query);
  const recent = recentStore.use((l) => l);

  useEffect(() => {
    if (params.q !== undefined) setQuery(params.q);
  }, [params.q, params.at]);

  // Remember a search once it has sat still and found something, so half-typed words never land in the list.
  useEffect(() => {
    if (!(query.trim().length >= 2) || !search.data?.length) return;
    const t = setTimeout(() => rememberSearch(query), 1500);
    return () => clearTimeout(t);
  }, [query, search.data]);

  const all = search.data ?? [];
  const items = useMemo(() => (filter === 'all' ? all : all.filter((p) => p.type === filter)), [all, filter]);
  const counts = { all: all.length, movie: all.filter((p) => p.type === 'movie').length, serie: all.filter((p) => p.type === 'serie').length };
  const ready = query.trim().length >= 2;
  // The field draws no outline of its own, so focus (remote, keyboard) shows on its border.
  const [focused, setFocused] = useState(false);

  const header = (
    <View style={{ gap: 14 }}>
      <View
        style={{
          height: 52,
          borderRadius: 16,
          backgroundColor: colors.surface,
          borderWidth: 1.5,
          borderColor: focused || query ? colors.accent : colors.line,
          flexDirection: 'row',
          alignItems: 'center',
          paddingHorizontal: 14,
          gap: 10,
        }}
      >
        <Icon name="search" size={20} color="muted" />
        <TextInput
          value={query}
          onChangeText={setQuery}
          placeholder="نام فیلم یا سریال…"
          placeholderTextColor={colors.muted}
          accessibilityLabel="عبارت جستجو"
          // On TV a focused text field opens the keyboard and keeps left/right for the cursor, trapping the remote.
          autoFocus={!isTV && !params.q}
          returnKeyType="search"
          onSubmitEditing={() => rememberSearch(query)}
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          style={{ flex: 1, color: colors.text, fontFamily: 'Arad-Regular', fontSize: 15, textAlign: 'right', outlineStyle: 'none' } as object}
        />
        {query ? (
          <Focusable
            onPress={() => setQuery('')}
            accessibilityRole="button"
            accessibilityLabel="پاک کردن"
            hitSlop={tapSlop(32, 32)}
            ringRadius={14}
            style={{ width: 32, height: 32, borderRadius: 16, backgroundColor: colors.surface2, alignItems: 'center', justifyContent: 'center' }}
          >
            <Icon name="close" size={14} />
          </Focusable>
        ) : null}
      </View>
      {!ready && recent.length > 0 ? (
        <View style={{ gap: 10 }}>
          <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
            <Text size={13} weight={700} color="text2">جستجوهای اخیر</Text>
            <Focusable onPress={clearSearches} accessibilityRole="button" accessibilityLabel="پاک کردن همه جستجوهای اخیر" hitSlop={tapSlop(28)} ringRadius={8} style={{ paddingHorizontal: 8, paddingVertical: 4 }}>
              <Text size={12} weight={600} color="muted">پاک کردن همه</Text>
            </Focusable>
          </View>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
            {recent.map((q) => (
              <View key={q} style={{ flexDirection: 'row', alignItems: 'center' }}>
                <Chip label={q} onPress={() => setQuery(q)} />
                <Focusable
                  onPress={() => forgetSearch(q)}
                  accessibilityRole="button"
                  accessibilityLabel={`حذف «${q}» از جستجوهای اخیر`}
                  ringRadius={14}
                  style={{ width: 36, height: MIN_TAP, borderRadius: 14, alignItems: 'center', justifyContent: 'center' }}
                >
                  <Icon name="close" size={12} color="muted" />
                </Focusable>
              </View>
            ))}
          </View>
        </View>
      ) : null}
      {ready && all.length > 0 ? (
        <View style={{ flexDirection: 'row', gap: 8 }} accessibilityRole="tablist">
          <Chip label={`همه · ${faNum(counts.all)}`} role="tab" selected={filter === 'all'} onPress={() => setFilter('all')} />
          <Chip label={`فیلم · ${faNum(counts.movie)}`} role="tab" selected={filter === 'movie'} onPress={() => setFilter('movie')} />
          <Chip label={`سریال · ${faNum(counts.serie)}`} role="tab" selected={filter === 'serie'} onPress={() => setFilter('serie')} />
        </View>
      ) : null}
    </View>
  );

  return (
    <CatalogGrid
      title="جستجو"
      header={header}
      items={ready ? items : []}
      loading={waiting}
      error={search.error}
      onRefresh={() => search.refetch()}
      showType
      emptyTitle={ready ? `نتیجه‌ای برای «${query.trim()}» پیدا نشد` : 'دست‌کم دو حرف بنویسید'}
    />
  );
}
