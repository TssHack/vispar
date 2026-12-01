import type { ThemeName } from './tokens';

/**
 * Web only (website, PWA, desktop app): page scrollbars in the theme's colours instead of the
 * browser's grey ones — dark in the dark theme, light in the light theme. Lists whose scrollbar is
 * hidden (horizontal rails) stay hidden; this only colours the ones that show.
 */
const SCROLLBAR: Record<ThemeName, { track: string; thumb: string; hover: string }> = {
  dark: { track: '#08080C', thumb: '#2C2B36', hover: '#3D3B4A' },
  light: { track: '#FFFFFF', thumb: '#D3CFC6', hover: '#BDB8AD' },
};

export function scrollbarCss(name: ThemeName): string {
  const c = SCROLLBAR[name];
  return [
    // Standard property (Chromium 121+, Firefox). Where it applies, the ::-webkit rules below are ignored.
    `*{scrollbar-color:${c.thumb} ${c.track};}`,
    // Older Chromium/WebKit (Safari, older Electron).
    `::-webkit-scrollbar{width:12px;height:12px;background:${c.track};}`,
    `::-webkit-scrollbar-track{background:${c.track};}`,
    `::-webkit-scrollbar-thumb{background:${c.thumb};border-radius:8px;border:3px solid ${c.track};}`,
    `::-webkit-scrollbar-thumb:hover{background:${c.hover};}`,
    `::-webkit-scrollbar-corner{background:${c.track};}`,
  ].join('\n');
}

/** Applies the theme to the page's scrollbars and native form controls. No-op outside a browser. */
export function applyWebScrollbars(name: ThemeName) {
  if (typeof document === 'undefined') return;
  document.documentElement.style.colorScheme = name;
  let style = document.getElementById('vispar-scrollbars') as HTMLStyleElement | null;
  if (!style) {
    style = document.createElement('style');
    style.id = 'vispar-scrollbars';
    document.head.appendChild(style);
  }
  style.textContent = scrollbarCss(name);
}
