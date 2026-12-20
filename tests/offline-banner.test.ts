import { describe, expect, it } from 'vitest';

import { isCutOff, type NetStatus } from '@/net/connectivity-rules';
import { alertBar } from '@/theme/tokens';

const luminance = (hex: string) =>
  [1, 3, 5]
    .map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
    .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4))
    .reduce((sum, c, i) => sum + c * [0.2126, 0.7152, 0.0722][i]!, 0);

describe('connection banner', () => {
  it('can be read', () => {
    const [a, b] = [luminance(alertBar.fg), luminance(alertBar.bg)].sort((x, y) => y - x);
    expect((a! + 0.05) / (b! + 0.05)).toBeGreaterThan(4.5);
  });

  it('stays up, with its focused button, while a retry is running', () => {
    const steps: NetStatus[] = ['checking', 'online', 'offline', 'checking', 'server', 'checking', 'online', 'checking'];
    let shown = false;
    expect(steps.map((s) => (shown = isCutOff(shown, s)))).toEqual([false, false, true, true, true, true, false, false]);
  });
});
