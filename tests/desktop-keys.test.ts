import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';

import { describe, expect, it, vi } from 'vitest';

const DESKTOP = join(__dirname, '..', 'desktop');
const { fullScreenKeys } = createRequire(import.meta.url)('../desktop/keys.js');

function shell(full: boolean) {
  const win = { isFullScreen: () => full, setFullScreen: vi.fn((v: boolean) => (full = v)) };
  const handle = fullScreenKeys(win);
  /** True when the page gets the key as well. */
  const reachesPage = (type: string, key: string, isAutoRepeat = false) => {
    const e = { preventDefault: vi.fn() };
    handle(e, { type, key, isAutoRepeat });
    return e.preventDefault.mock.calls.length === 0;
  };
  return { win, reachesPage };
}

describe('desktop full-screen keys', () => {
  it('keeps the whole Esc press that leaves full screen away from the page', () => {
    const { win, reachesPage } = shell(true);
    expect(reachesPage('keyDown', 'Escape')).toBe(false);
    expect(win.setFullScreen).toHaveBeenCalledWith(false);
    expect(reachesPage('keyDown', 'Escape', true)).toBe(false);
    expect(reachesPage('keyUp', 'Escape')).toBe(false);
  });

  it('gives the next Esc, and every Esc in a window, to the page', () => {
    const { win, reachesPage } = shell(true);
    reachesPage('keyDown', 'Escape');
    reachesPage('keyUp', 'Escape');
    win.setFullScreen.mockClear();
    expect(reachesPage('keyDown', 'Escape')).toBe(true);
    expect(reachesPage('keyUp', 'Escape')).toBe(true);
    expect(win.setFullScreen).not.toHaveBeenCalled();
  });

  it('does not lose a press when the key-up went to another window', () => {
    const { reachesPage } = shell(true);
    reachesPage('keyDown', 'Escape');
    expect(reachesPage('keyDown', 'Escape')).toBe(true);
    expect(reachesPage('keyUp', 'Escape')).toBe(true);
  });

  it('toggles full screen with F11', () => {
    const { win, reachesPage } = shell(false);
    expect(reachesPage('keyDown', 'F11')).toBe(false);
    expect(win.setFullScreen).toHaveBeenLastCalledWith(true);
    reachesPage('keyDown', 'F11');
    expect(win.setFullScreen).toHaveBeenLastCalledWith(false);
  });
});

describe('desktop package', () => {
  it('gives the window these keys', () => {
    const main = readFileSync(join(DESKTOP, 'main.js'), 'utf8');
    expect(main).toContain("const { fullScreenKeys } = require('./keys');");
    expect(main).toContain("on('before-input-event', fullScreenKeys(win))");
  });

  it('ships every file the shell loads', () => {
    const { files } = JSON.parse(readFileSync(join(DESKTOP, 'package.json'), 'utf8')).build;
    const main = readFileSync(join(DESKTOP, 'main.js'), 'utf8');
    for (const [, name] of main.matchAll(/require\('\.\/([\w-]+)'\)/g)) expect(files).toContain(`${name}.js`);
  });
});
