import { readFileSync } from 'node:fs';

import { describe, expect, it } from 'vitest';

const read = (file: string) => readFileSync(file, 'utf8');

// The installed apps play every file with the same engine; the web and the desktop keep theirs.
describe('one engine in the installed apps', () => {
  it('is chosen whenever the native module exists', () => {
    expect(read('src/player/EngineSurface.tsx')).toMatch(/export const only: Engine \| null = alternative === 'vlc' \? alternative : null;/);
    expect(read('src/player/EngineSurface.web.tsx')).toContain('export const only = null;');
  });

  it('is used for every file and offers no switch', () => {
    const player = read('src/app/player.tsx');
    expect(player).toContain("attempt?.engine ?? (only && supported ? only :");
    expect(player).toContain('const otherEngine: Engine | null = only ? null :');
    // Without the other engine to fall back to, a failed file still gets another try or quality.
    expect(player).toContain('const nextTry = (!decoder || only) &&');
    expect(player).toContain("(only ? '' : ' engine=' + engine)");
  });

  it('has no engine setting', () => {
    expect(read('src/app/(tabs)/settings.tsx')).toContain("{alternative && !only && s.playerMode === 'internal' ? (");
  });
});

describe('what the engine reports', () => {
  it('names no cause it cannot know, so a failure is not called a codec problem', async () => {
    const { failureKind } = await import('@/player/recovery');
    const { explainPlaybackError } = await import('@/lib/playbackError');
    for (const message of ['Playback could not open the file', 'Playback stopped early', 'Playback request failed']) {
      expect(failureKind(message)).toBe('unknown');
      expect(explainPlaybackError(message).title).toBe('پخش این فایل ممکن نشد');
    }
    expect(read('src/player/vlc.ts')).toContain("setStatus('error', 'Playback could not open the file')");
  });
});
