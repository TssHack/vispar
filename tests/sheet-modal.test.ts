import { readdirSync, readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

const files = (readdirSync('src', { recursive: true }) as string[]).map((f) => f.replace(/\\/g, '/')).filter((f) => /\.tsx?$/.test(f));
const read = (f: string) => readFileSync(`src/${f}`, 'utf8');

describe('windows over the player on an iPhone', () => {
  // The player locks the phone to landscape, and iOS closes an app that then presents a portrait-only window.
  it('allow the orientation the player uses', () => {
    expect(read('app/player.tsx')).toContain('OrientationLock.LANDSCAPE');
    const shared = read('components/SheetModal.tsx');
    for (const way of ['portrait', 'landscape', 'landscape-left', 'landscape-right']) expect(shared).toContain(`'${way}'`);
    expect(shared).toContain('supportedOrientations={ORIENTATIONS}');
  });

  it('are all built on the shared one', () => {
    expect(files.length).toBeGreaterThan(50);
    const own = files.filter((f) => /import \{[^}]*\bModal\b[^}]*\} from 'react-native'/.test(read(f)));
    expect(own).toEqual(['components/SheetModal.tsx']);
  });
});
