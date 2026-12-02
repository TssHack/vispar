import { describe, expect, it } from 'vitest';

import { scrollbarCss } from '@/theme/scrollbar';

describe('scrollbarCss', () => {
  it('dark theme: dark track and thumb', () => {
    const css = scrollbarCss('dark');
    expect(css).toContain('scrollbar-color:#2C2B36 #08080C');
    expect(css).toContain('::-webkit-scrollbar-thumb{background:#2C2B36');
  });
  it('light theme: white track, light thumb', () => {
    const css = scrollbarCss('light');
    expect(css).toContain('scrollbar-color:#D3CFC6 #FFFFFF');
    expect(css).not.toContain('#08080C');
  });
});
