import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { needsScreen, ScreenAwake } from '../src/player/awake';

describe('when the player needs the screen', () => {
  const watching = { playing: true, status: 'readyToPlay' as const, searching: false, paused: false, ended: false };

  it('is while it plays, loads or looks for the file', () => {
    expect(needsScreen(watching)).toBe(true);
    expect(needsScreen({ ...watching, playing: false, status: 'loading' })).toBe(true);
    expect(needsScreen({ ...watching, playing: false, status: 'idle', searching: true })).toBe(true);
  });

  it('is not while paused, at the end or on the error screen', () => {
    expect(needsScreen({ ...watching, playing: false, paused: true })).toBe(false);
    expect(needsScreen({ ...watching, playing: false, paused: true, status: 'loading' })).toBe(false);
    expect(needsScreen({ ...watching, ended: true })).toBe(false);
    expect(needsScreen({ ...watching, playing: false, status: 'error' })).toBe(false);
  });
});

describe('holding the screen', () => {
  const calls: string[] = [];
  const screen = { hold: async () => void calls.push('hold'), free: async () => void calls.push('free') };
  beforeEach(() => {
    calls.length = 0;
    vi.useFakeTimers();
  });
  afterEach(() => vi.useRealTimers());

  it('lets go after a pause, not at once', async () => {
    const awake = new ScreenAwake(screen);
    awake.set(true);
    awake.set(false);
    await vi.advanceTimersByTimeAsync(9_000);
    expect(calls).toEqual(['hold']);
    await vi.advanceTimersByTimeAsync(2_000);
    expect(calls).toEqual(['hold', 'free']);
    awake.set(true);
    await vi.advanceTimersByTimeAsync(0);
    expect(calls).toEqual(['hold', 'free', 'hold']);
  });

  it('does not flicker through short stalls', async () => {
    const awake = new ScreenAwake(screen);
    for (let i = 0; i < 5; i++) {
      awake.set(true);
      awake.set(false);
      await vi.advanceTimersByTimeAsync(6_000);
    }
    expect(calls).toEqual(['hold']);
  });

  it('lets go at once when the viewer leaves, and only once', async () => {
    const awake = new ScreenAwake(screen);
    awake.set(true);
    awake.set(false);
    awake.release();
    await vi.advanceTimersByTimeAsync(20_000);
    expect(calls).toEqual(['hold', 'free']);
  });

  it('waits for a slow lock before freeing it, and survives a refusal', async () => {
    let grant = () => {};
    const slow = new ScreenAwake({ ...screen, hold: () => new Promise<void>((done) => (grant = () => (calls.push('hold'), done()))) });
    slow.set(true);
    slow.release();
    await vi.advanceTimersByTimeAsync(0);
    expect(calls).toEqual([]);
    grant();
    await vi.advanceTimersByTimeAsync(0);
    expect(calls).toEqual(['hold', 'free']);

    const refused = new ScreenAwake({ ...screen, hold: () => Promise.reject(new Error('no')) });
    refused.set(true);
    refused.release();
    await vi.advanceTimersByTimeAsync(0);
    expect(calls).toEqual(['hold', 'free', 'free']);
  });
});
