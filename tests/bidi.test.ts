import { describe, expect, it } from 'vitest';

import { plainText, textDirection } from '@/lib/bidi';

describe('textDirection', () => {
  it('uses the first strong character', () => {
    expect(textDirection('The Haunting of Hill House')).toBe('ltr');
    expect(textDirection('سریال جدید')).toBe('rtl');
    expect(textDirection('2024 · Dune')).toBe('ltr');
    expect(textDirection('۱۴۰۳ · تلقین')).toBe('rtl');
    expect(textDirection('Dune · تلماسه')).toBe('ltr');
    expect(textDirection('«Dune»')).toBe('ltr');
  });
  it('returns null without strong characters', () => {
    expect(textDirection('')).toBeNull();
    expect(textDirection('1080 · 720')).toBeNull();
  });
});

describe('plainText', () => {
  it('joins strings and numbers, skips empty children', () => {
    expect(plainText('a')).toBe('a');
    expect(plainText(3)).toBe('3');
    expect(plainText(['a', 1, null, false, 'b'])).toBe('a1b');
  });
  it('gives up on nested elements', () => {
    expect(plainText(['a', { type: 'span' }])).toBeNull();
    expect(plainText(undefined)).toBeNull();
  });
});
