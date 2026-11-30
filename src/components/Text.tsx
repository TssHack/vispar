import { Platform, Text as RNText, type TextProps, type TextStyle } from 'react-native';

import { plainText, textDirection } from '@/lib/bidi';
import { fontFor, type Weight } from '@/theme/fonts';
import { useTheme } from '@/theme/ThemeProvider';
import type { Palette } from '@/theme/tokens';

type Props = TextProps & {
  size?: number;
  weight?: Weight;
  color?: keyof Palette | (string & {});
  /** Line height as a multiple of size. */
  line?: number;
  align?: TextStyle['textAlign'];
};

export function Text({ size = 14, weight = 400, color = 'text', line = 1.6, align, style, ...rest }: Props) {
  const { colors } = useTheme();
  const resolved = (colors as Record<string, string>)[color] ?? color;
  // The app is right-to-left, but a Latin title laid out RTL gets its ellipsis (and trailing punctuation)
  // on the wrong end: "…ight Mansion". Text that starts with a Latin letter is laid out LTR and still
  // right-aligned, so it lines up with the Persian around it. Web only: native text already picks its
  // base direction from the content.
  const text = Platform.OS === 'web' ? plainText(rest.children) : null;
  const ltr = text !== null && textDirection(text) === 'ltr';
  return (
    <RNText
      {...rest}
      style={[
        {
          fontFamily: fontFor(weight),
          fontSize: size,
          lineHeight: Math.round(size * line),
          color: resolved,
          textAlign: align ?? (ltr ? 'right' : undefined),
          writingDirection: ltr ? 'ltr' : 'rtl',
        },
        style,
      ]}
    />
  );
}
