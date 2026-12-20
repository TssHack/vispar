import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { backStep, hideDelay, isRevealClick, MouseWake } from '../src/player/controls';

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

describe('moving the mouse over the film', () => {
  it('brings the controls back, at most four times a second', () => {
    const mouse = new MouseWake();
    expect(mouse.moved('mouse', 10, 10, 1000)).toBe(false);
    expect(mouse.moved('mouse', 20, 10, 1010)).toBe(true);
    expect(mouse.moved('mouse', 40, 10, 1100)).toBe(false);
    expect(mouse.moved('mouse', 60, 10, 1300)).toBe(true);
  });

  it('ignores a resting pointer and a trembling one', () => {
    const mouse = new MouseWake();
    mouse.moved('mouse', 10, 10, 1000);
    for (let i = 1; i < 20; i++) expect(mouse.moved('mouse', 10 + (i % 2), 10, 1000 + i * 300)).toBe(false);
  });

  it('sees a slow move', () => {
    const mouse = new MouseWake();
    const woke = Array.from({ length: 10 }, (_, i) => mouse.moved('mouse', 10 + i, 10, 1000 + i * 300));
    expect(woke).toContain(true);
  });

  it('leaves fingers and pens to the tap surface', () => {
    const mouse = new MouseWake();
    for (const pointer of ['touch', 'pen', '']) {
      mouse.moved(pointer, 10, 10, 1000);
      expect(mouse.moved(pointer, 200, 10, 2000)).toBe(false);
    }
  });
});

describe('clicking the film', () => {
  it('does not hide the controls that the same reach for the mouse has shown', () => {
    expect(isRevealClick(5000, 5300)).toBe(true);
    expect(isRevealClick(5000, 7000)).toBe(false);
    // Never shown by a mouse: touch screens.
    expect(isRevealClick(0, Date.now())).toBe(false);
  });
});
