import { LinearGradient } from 'expo-linear-gradient';
import { useIsFocused } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { Button } from '@/components/Button';
import { FadeIn } from '@/components/FadeIn';
import { Text } from '@/components/Text';
import { useLayout } from '@/hooks/useLayout';
import { faNum } from '@/lib/format';
import { useTheme } from '@/theme/ThemeProvider';
import { cinema, radius } from '@/theme/tokens';

import { YaldaArt } from './Art';
import { drawVerse, type Verse } from './hafez';
import { Swing } from './Swing';
import { GREETING } from './text';

/** Home banner: the greeting, and a couplet of Hafez on request. Always dark, like the slider above it. */
export function YaldaBanner() {
  const { yalda } = useTheme();
  const { gutter, isTV, isWide } = useLayout();
  const [verse, setVerse] = useState<Verse | null>(null);
  // The home page stays mounted behind the others and behind the player.
  const focused = useIsFocused();
  if (yalda === 'off') return null;
  const big = isTV || isWide;
  const { title, body } = GREETING[yalda];
  return (
    <View style={{ paddingHorizontal: gutter, marginTop: 22 }}>
      <View style={{ borderRadius: radius.hero, borderWidth: 1, borderColor: 'rgba(255,138,158,0.28)', backgroundColor: '#2A0714' }}>
        {/* Clipped on its own, so the focus ring of the buttons is not. */}
        <View pointerEvents="none" style={[StyleSheet.absoluteFill, { borderRadius: radius.hero, overflow: 'hidden' }]}>
          <LinearGradient colors={['#6B1230', '#3A0A1C', '#1B0610']} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={StyleSheet.absoluteFill} />
        </View>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: big ? 28 : 10, padding: big ? 28 : 18 }}>
          <View accessibilityLiveRegion="polite" style={{ flex: 1, minWidth: 0, gap: 8 }}>
            {verse ? (
              <FadeIn key={verse.ghazal} style={{ gap: 8 }}>
                <Text size={12} weight={700} color="#FFB9C4">
                  {`حافظ · غزل ${faNum(verse.ghazal)}`}
                </Text>
                <View>
                  {verse.lines.map((line) => (
                    <Text key={line} size={big ? 21 : 16} weight={700} line={1.9} color={cinema.onImage}>
                      {line}
                    </Text>
                  ))}
                </View>
                <Text size={big ? 15 : 13} color="#EBD3DA">
                  {verse.reading}
                </Text>
              </FadeIn>
            ) : (
              <>
                <Text size={big ? 28 : 21} weight={800} line={1.4} color={cinema.onImage} accessibilityRole="header">
                  {title}
                </Text>
                <Text size={big ? 15 : 13} line={1.8} color="#EBD3DA">
                  {body}
                </Text>
              </>
            )}
            <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginTop: 6 }}>
              <Button label={verse ? 'یک فال دیگر' : 'فال حافظ بگیرید'} onPress={() => setVerse(drawVerse)} />
              {verse ? <Button label="بازگشت به تبریک" variant="onImage" onPress={() => setVerse(null)} /> : null}
            </View>
          </View>
          {big || !verse ? (
            <Swing from="bottom" degrees={2.5} duration={2400} paused={!focused}>
              <YaldaArt width={big ? 210 : 112} />
            </Swing>
          ) : null}
        </View>
      </View>
    </View>
  );
}
