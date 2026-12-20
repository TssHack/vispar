import { EventEmitter } from 'node:events';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';

import { describe, expect, it, vi } from 'vitest';

import { palettes } from '@/theme/tokens';

const { BACKGROUND, background, followTheme } = createRequire(import.meta.url)('../desktop/theme.js');

function shell(systemDark: boolean) {
  let source = 'system';
  const nativeTheme = new (class extends EventEmitter {
    get themeSource() {
      return source;
    }
    set themeSource(next: string) {
      source = next;
      this.emit('updated');
    }
    get shouldUseDarkColors() {
      return source === 'system' ? systemDark : source === 'dark';
    }
  })();
  const ipc = new EventEmitter();
  const win = Object.assign(new EventEmitter(), { webContents: { ipc }, setBackgroundColor: vi.fn() });
  followTheme(win, nativeTheme);
  return { nativeTheme, win, choose: (choice: unknown) => ipc.emit('theme', {}, choice), setSystem: (dark: boolean) => ((systemDark = dark), nativeTheme.emit('updated')) };
}

describe('desktop window theme', () => {
  it('does not force a theme, so the page sees the one of the system', () => {
    expect(readFileSync(join(__dirname, '..', 'desktop', 'main.js'), 'utf8')).not.toContain('themeSource');
  });

  it('uses the page colours of the app', () => {
    expect(BACKGROUND).toEqual({ dark: palettes.dark.bg, light: palettes.light.bg });
    expect(background({ shouldUseDarkColors: true })).toBe(palettes.dark.bg);
    expect(background({ shouldUseDarkColors: false })).toBe(palettes.light.bg);
  });

  it('keeps the theme chosen in the app on a system with the other one', () => {
    const { nativeTheme, win, choose } = shell(false);
    choose('dark');
    expect(nativeTheme.themeSource).toBe('dark');
    expect(win.setBackgroundColor).toHaveBeenLastCalledWith(BACKGROUND.dark);
    choose('system');
    expect(nativeTheme.themeSource).toBe('system');
    expect(win.setBackgroundColor).toHaveBeenLastCalledWith(BACKGROUND.light);
  });

  it('follows the system for no choice or an unknown one', () => {
    const { nativeTheme, win, choose, setSystem } = shell(true);
    for (const value of [null, undefined, 'blue', {}]) {
      choose(value);
      expect(nativeTheme.themeSource).toBe('system');
    }
    setSystem(false);
    expect(win.setBackgroundColor).toHaveBeenLastCalledWith(BACKGROUND.light);
  });

  it('lets go of a closed window', () => {
    const { nativeTheme, win } = shell(true);
    win.emit('closed');
    expect(nativeTheme.listenerCount('updated')).toBe(0);
  });
});
