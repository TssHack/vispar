import { readFileSync } from 'node:fs';

import { describe, expect, it } from 'vitest';

// The dark area behind a sheet closes it on a tap. As a focus stop it caught the remote, with
// nothing on screen to show for it.
describe('sheet backdrops', () => {
  it.each(['src/components/QualitySheet.tsx', 'src/external/ExternalSheet.tsx', 'src/filters/FilterSheet.tsx', 'src/update/UpdateSheet.tsx'])('%s keeps focus off the backdrop', (file) => {
    const backdrop = readFileSync(file, 'utf8').split('<Pressable').find((part) => part.includes('rgba(4,4,7'));
    expect(backdrop?.split('/>')[0]).toContain('tabIndex={-1}');
  });
});
