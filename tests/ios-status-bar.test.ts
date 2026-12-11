import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

import { iosColorScheme } from '@/theme/tokens';

describe('iOS status bar & appearance override (#94)', () => {
  it('maps theme preferences to iOS Appearance.setColorScheme values', () => {
    expect(iosColorScheme('light')).toBe('light');
    expect(iosColorScheme('dark')).toBe('dark');
    expect(iosColorScheme('system')).toBe('unspecified');
  });

  it('applies Appearance.setColorScheme only on iOS after theme hydration', () => {
    const provider = readFileSync('src/theme/ThemeProvider.tsx', 'utf8');
    expect(provider).toMatch(/if \(Platform\.OS !== 'ios' \|\| !ready\) return;/);
    expect(provider).toContain('Appearance.setColorScheme(iosColorScheme(preference))');
  });
});
