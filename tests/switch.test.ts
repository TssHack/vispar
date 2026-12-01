import { execSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

// Every on/off switch goes through the shared component, which sets the web-only active thumb colour;
// a bare react-native Switch would show react-native-web's blue-green thumb while on.
describe('switches', () => {
  it('no screen imports Switch straight from react-native', () => {
    const files = execSync("grep -rlE \"import \\{[^}]*\\bSwitch\\b[^}]*\\} from 'react-native'\" src || true", { encoding: 'utf8' })
      .split('\n')
      .filter(Boolean);
    expect(files).toEqual(['src/components/Switch.tsx']);
  });
  it('the shared switch keeps the thumb white in both states', () => {
    const src = readFileSync('src/components/Switch.tsx', 'utf8');
    expect(src).toMatch(/activeThumbColor: THUMB/);
    expect(src).toMatch(/thumbColor=\{THUMB\}/);
    expect(src).toMatch(/const THUMB = '#FFFFFF'/);
  });
});
