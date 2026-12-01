// Unicode "first strong character" rule (what HTML's dir="auto" does), kept tiny on purpose:
// Latin/Cyrillic/Greek letters count as left-to-right, Hebrew/Arabic-script letters as right-to-left,
// digits, spaces and punctuation are neutral and skipped.
const RTL = /[֐-ࣿיִ-﷿ﹰ-﻿]/;
const LTR = /[A-Za-zÀ-ʯͰ-ϿЀ-ӿ]/;

/** The base direction a plain string should be laid out in, or null when it has no strong character. */
export function textDirection(text: string): 'ltr' | 'rtl' | null {
  for (const ch of text) {
    if (RTL.test(ch)) return 'rtl';
    if (LTR.test(ch)) return 'ltr';
  }
  return null;
}

/** Plain text of children made only of strings and numbers, else null (nested elements keep the default). */
export function plainText(children: unknown): string | null {
  if (typeof children === 'string') return children;
  if (typeof children === 'number') return String(children);
  if (Array.isArray(children)) {
    let out = '';
    for (const c of children) {
      if (typeof c === 'string' || typeof c === 'number') out += c;
      else if (c === null || c === undefined || c === false) continue;
      else return null;
    }
    return out;
  }
  return null;
}
