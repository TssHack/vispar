/** Containers and engines name one language in different ways: two letters, three letters, or a word. */
const LANGUAGES: [string, RegExp][] = [
  ['fa', /^(fa|fas|per)\b|farsi|persian|فارسی|پارسی/i],
  ['en', /^(en|eng)\b|english|انگلیسی/i],
  ['ar', /^(ar|ara)\b|arabic|عربی/i],
  ['tr', /^(tr|tur)\b|turkish|ترکی/i],
  ['ko', /^(ko|kor)\b|korean|کره.?ای/i],
  ['ja', /^(ja|jpn)\b|japanese|ژاپنی/i],
  ['hi', /^(hi|hin)\b|hindi|هندی/i],
  ['zh', /^(zh|zho|chi)\b|chinese|چینی/i],
  ['fr', /^(fr|fra|fre)\b|french|فرانسوی/i],
  ['de', /^(de|deu|ger)\b|german|آلمانی/i],
  ['es', /^(es|spa)\b|spanish|اسپانیایی/i],
  ['it', /^(it|ita)\b|italian|ایتالیایی/i],
  ['ru', /^(ru|rus)\b|russian|روسی/i],
];

/** The two letters of a language, from the tag of a track or else from its name. Empty when neither says one. */
export function languageCode(language: string | undefined, name = ''): string {
  // The tag first: a name such as "English (Persian dub)" mentions two languages.
  const tag = (language ?? '').trim();
  for (const value of [tag, name]) {
    const known = LANGUAGES.find(([, pattern]) => pattern.test(value));
    if (known) return known[0];
  }
  return /^(|und|unknown|null|none)$/i.test(tag) ? '' : tag.toLowerCase().split(/[-_]/)[0]!;
}
