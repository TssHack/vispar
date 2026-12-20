import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { backStep, hideDelay } from '../src/player/controls';

const player = readFileSync('src/app/player.tsx', 'utf8');

describe('the Back key in the player', () => {
  const watching = { menu: false, controls: true, playing: true, ended: false, isTV: false };

  it('closes an open menu first, on a phone as on a TV', () => {
    expect(backStep({ ...watching, menu: true })).toBe('close-menu');
    expect(backStep({ ...watching, menu: true, isTV: true })).toBe('close-menu');
    expect(backStep({ ...watching, menu: true, playing: false })).toBe('close-menu');
  });

  it('hides the controls first on a TV only', () => {
    expect(backStep({ ...watching, isTV: true })).toBe('hide-controls');
    expect(backStep(watching)).toBeNull();
  });

  it('leaves at once when nothing is in the way', () => {
    for (const state of [{ controls: false }, { playing: false }, { ended: true }]) expect(backStep({ ...watching, isTV: true, ...state })).toBeNull();
  });

  it('listens on every Android device, but not behind another screen', () => {
    const effect = player.slice(player.lastIndexOf('useEffect', player.indexOf("'hardwareBackPress'")), player.indexOf("'hardwareBackPress'"));
    expect(effect).not.toContain('isTV');
    expect(effect).toContain("if (Platform.OS !== 'android' || !focused) return;");
  });
});

describe('controls with a screen reader', () => {
  const watching = { playing: true, busy: false, isTV: false, screenReader: false };

  it('hides them only while the film plays and nothing is open', () => {
    expect(hideDelay(watching)).toBe(3500);
    expect(hideDelay({ ...watching, isTV: true })).toBe(5500);
    expect(hideDelay({ ...watching, playing: false })).toBeNull();
    expect(hideDelay({ ...watching, busy: true })).toBeNull();
  });

  it('never hides them from a screen reader', () => {
    expect(hideDelay({ ...watching, screenReader: true })).toBeNull();
    expect(hideDelay({ ...watching, screenReader: true, isTV: true })).toBeNull();
  });

  it('exposes the phone seek bar as one element', () => {
    const seekBar = readFileSync('src/player/SeekBar.tsx', 'utf8');
    const phone = seekBar.slice(seekBar.indexOf(') : ('));
    expect(phone.slice(0, phone.indexOf('accessibilityRole="adjustable"'))).toMatch(/^\s+accessible$/m);
  });
});
