import { memo } from 'react';
import { View } from 'react-native';

import type { Episode, Poster } from '@/api/types';
import { isFinished, progressKey, useProgressOf } from '@/library/store';
import { faNum } from '@/lib/format';
import { useTheme } from '@/theme/ThemeProvider';
import { tapSlop } from '@/theme/tokens';

import { Art } from './Art';
import { Focusable } from './Focusable';
import { Icon } from './Icon';
import { Text } from './Text';

type Props = {
  show: Pick<Poster, 'id' | 'cover'>;
  episode: Episode;
  season: number;
  index: number;
  /** The episode the series was left at. */
  current: boolean;
  /** Undefined fills the line. */
  width?: number;
  artWidth: number;
  onPlay: (season: number, index: number) => void;
  onMore: (episode: Episode, season: number, index: number) => void;
};

/**
 * A card per episode, so in several columns each row's play area and its qualities/download button
 * read as one item. It reads its own progress: the series page stays mounted under the player, and
 * every row was drawn again on every save.
 */
export const EpisodeRow = memo(function EpisodeRow({ show, episode: ep, season, index: i, current, width, artWidth, onPlay, onMore }: Props) {
  const { colors } = useTheme();
  const p = useProgressOf(progressKey('serie', show.id, ep.id || season * 1000 + i));
  const pct = p && p.duration ? Math.min(1, p.position / p.duration) : 0;
  const done = p ? isFinished(p) : false;
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6, width: width ?? '100%', padding: 8, borderRadius: 16, backgroundColor: colors.surface }}>
      <Focusable
        onPress={() => onPlay(season, i)}
        accessibilityRole="button"
        accessibilityLabel={`پخش قسمت ${faNum(i + 1)}، ${ep.title}${done ? '، دیده شده' : ''}`}
        ringRadius={12}
        style={{ flex: 1, flexDirection: 'row', gap: 12 }}
      >
        <Art uri={ep.image || show.cover} seed={show.id + i} radius={12} style={{ width: artWidth, height: Math.round(artWidth * 0.5735), alignItems: 'center', justifyContent: 'center' }}>
          <View style={{ width: 34, height: 34, borderRadius: 17, backgroundColor: 'rgba(8,8,12,0.65)', alignItems: 'center', justifyContent: 'center' }}>
            <Icon name={done ? 'check' : 'play'} size={done ? 16 : 13} color="#F4F1EA" />
          </View>
          {pct > 0.02 ? (
            <View style={{ position: 'absolute', left: 0, right: 0, bottom: 0, height: 3, backgroundColor: 'rgba(255,255,255,0.25)', direction: 'ltr' }}>
              <View style={{ width: `${pct * 100}%`, height: '100%', backgroundColor: colors.accent }} />
            </View>
          ) : null}
        </Art>
        <View style={{ flex: 1, gap: 2 }}>
          <Text size={12} weight={700} color={current ? 'accentText' : 'text2'}>
            قسمت {faNum(i + 1)}
            {done ? ' · دیده شده' : current ? ' · در حال تماشا' : ''}
          </Text>
          <Text size={14} weight={700} numberOfLines={1}>
            {ep.title ? faNum(ep.title) : `قسمت ${faNum(i + 1)}`}
          </Text>
          <Text size={12} color="muted" numberOfLines={2}>
            {[ep.duration ? faNum(ep.duration) : null, ep.description].filter(Boolean).join(' · ')}
          </Text>
        </View>
      </Focusable>
      <Focusable
        onPress={() => onMore(ep, season, i)}
        accessibilityRole="button"
        accessibilityLabel={`کیفیت‌ها و دانلود قسمت ${faNum(i + 1)}`}
        hitSlop={tapSlop(40, 40)}
        ringRadius={12}
        style={{ width: 40, height: 40, borderRadius: 12, alignItems: 'center', justifyContent: 'center' }}
      >
        <Icon name="more" size={20} color="muted" />
      </Focusable>
    </View>
  );
});
