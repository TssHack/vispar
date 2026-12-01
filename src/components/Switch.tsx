import { Platform, Switch as RNSwitch, type SwitchProps } from 'react-native';

import { useTheme } from '@/theme/ThemeProvider';

const THUMB = '#FFFFFF';

/**
 * The app's on/off switch: accent track when on, white thumb in both states, on every platform.
 *
 * react-native-web ignores `thumbColor` while the switch is on and paints its own default
 * (#009688, a blue-green) unless `activeThumbColor` is set, which React Native's types don't declare.
 */
export function Switch({ value, onValueChange, accessibilityLabel, disabled }: Pick<SwitchProps, 'value' | 'onValueChange' | 'accessibilityLabel' | 'disabled'>) {
  const { colors } = useTheme();
  const webOnly = Platform.OS === 'web' ? ({ activeThumbColor: THUMB } as object) : null;
  return (
    <RNSwitch
      value={value}
      onValueChange={onValueChange}
      accessibilityLabel={accessibilityLabel}
      disabled={disabled}
      trackColor={{ true: colors.accent, false: colors.surface2 }}
      thumbColor={THUMB}
      ios_backgroundColor={colors.surface2}
      {...webOnly}
    />
  );
}
