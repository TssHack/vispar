import { describe, expect, it } from 'vitest';

import { isSubtitleLift, liftLabel, liftPx, stepLift, SUBTITLE_LIFTS } from '@/lib/subtitlePosition';
import { DEFAULT_SETTINGS, migrateSettings } from '@/settings/store';

describe('subtitle lift', () => {
  it('defaults to the usual place', () => {
    expect(DEFAULT_SETTINGS.subtitleLift).toBe(0);
    expect(liftPx(0, 1080)).toBe(0);
  });
  it('steps within the range and stops at both ends', () => {
    expect(stepLift(0, 1)).toBe(10);
    expect(stepLift(10, -1)).toBe(0);
    expect(stepLift(0, -1)).toBe(0);
    expect(stepLift(40, 1)).toBe(40);
    let v = SUBTITLE_LIFTS[0] as (typeof SUBTITLE_LIFTS)[number];
    for (let i = 0; i < 10; i++) v = stepLift(v, 1);
    expect(v).toBe(SUBTITLE_LIFTS[SUBTITLE_LIFTS.length - 1]);
  });
  it('turns the percentage into pixels of the player height', () => {
    expect(liftPx(10, 1080)).toBe(108);
    expect(liftPx(40, 540)).toBe(216);
  });
  it('labels', () => {
    expect(liftLabel(0)).toBe('پیش‌فرض');
    expect(liftLabel(20)).toContain('بالاتر');
  });
  it('saved settings without the field, or with a bad value, fall back to 0', () => {
    expect(migrateSettings({}).subtitleLift).toBe(0);
    expect(migrateSettings({ subtitleLift: 25 }).subtitleLift).toBe(0);
    expect(migrateSettings({ subtitleLift: '10' }).subtitleLift).toBe(0);
    expect(migrateSettings({ subtitleLift: 30 }).subtitleLift).toBe(30);
    expect(isSubtitleLift(40)).toBe(true);
    expect(isSubtitleLift(-10)).toBe(false);
  });
});
