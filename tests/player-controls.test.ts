import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { backStep } from '../src/player/controls';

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
