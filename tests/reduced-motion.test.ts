import { readdirSync, readFileSync } from 'node:fs';
import { describe, expect, it, vi } from 'vitest';

const device = vi.hoisted(() => ({ on: true, changed: (_on: boolean) => {} }));
vi.mock('react-native', () => ({
  Platform: { OS: 'android' },
  AccessibilityInfo: {
    isReduceMotionEnabled: async () => device.on,
    addEventListener: (event: string, handler: (on: boolean) => void) => {
      if (event === 'reduceMotionChanged') device.changed = handler;
      return { remove: () => {} };
    },
  },
}));
vi.mock('@/settings/store', () => ({ useSetting: () => false }));

describe('reduced motion', () => {
  it('follows the device, at launch and when it changes', async () => {
    const { subscribeReducedMotion, systemReducesMotion } = await import('@/hooks/useReducedMotion');
    await vi.waitFor(() => expect(systemReducesMotion()).toBe(true));
    const heard = vi.fn();
    const stop = subscribeReducedMotion(heard);
    device.changed(false);
    expect(systemReducesMotion()).toBe(false);
    device.changed(false);
    expect(heard).toHaveBeenCalledTimes(1);
    stop();
    device.changed(true);
    expect(heard).toHaveBeenCalledTimes(1);
  });

  // A component that reads the setting alone ignores the device.
  it('no component reads the setting by itself', () => {
    const files = (readdirSync('src', { recursive: true }) as string[]).map((f) => f.replace(/\\/g, '/')).filter((f) => /\.tsx?$/.test(f));
    expect(files.length).toBeGreaterThan(50);
    expect(files.filter((f) => /useSetting\('reduceMotion'\)/.test(readFileSync(`src/${f}`, 'utf8')))).toEqual(['hooks/useReducedMotion.ts']);
  });
});
