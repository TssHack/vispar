'use strict';

/** The app's own page colours (src/theme/tokens.ts), shown until the page has painted. */
const BACKGROUND = { dark: '#08080C', light: '#F7F5F0' };

const background = (nativeTheme) => (nativeTheme.shouldUseDarkColors ? BACKGROUND.dark : BACKGROUND.light);

/**
 * Title bar and window background follow the theme chosen in the app, or the system when that is the
 * choice. The preload script reports a saved choice before the first paint, the page any change.
 */
function followTheme(win, nativeTheme) {
  const paint = () => win.setBackgroundColor(background(nativeTheme));
  nativeTheme.on('updated', paint);
  win.once('closed', () => nativeTheme.off('updated', paint));
  win.webContents.ipc.on('theme', (_, choice) => {
    nativeTheme.themeSource = choice === 'dark' || choice === 'light' ? choice : 'system';
    paint();
  });
}

module.exports = { BACKGROUND, background, followTheme };
