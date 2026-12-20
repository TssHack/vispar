import { readFileSync } from 'node:fs';

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sheetExit } from '@/external/sheetExit';

describe('an action picked in a sheet', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('waits until the sheet is gone, then runs once', () => {
    const leaving = vi.fn();
    const action = vi.fn();
    const exit = sheetExit(leaving);
    exit.leave(action);
    expect(leaving).toHaveBeenLastCalledWith(true);
    expect(action).not.toHaveBeenCalled();
    exit.dismissed();
    expect(leaving).toHaveBeenLastCalledWith(false);
    expect(action).toHaveBeenCalledTimes(1);
    vi.advanceTimersByTime(5000);
    exit.dismissed();
    expect(action).toHaveBeenCalledTimes(1);
  });

  it('still runs when the dismissal is never reported', () => {
    const action = vi.fn();
    const exit = sheetExit(() => {}, 1500);
    exit.leave(action);
    vi.advanceTimersByTime(1499);
    expect(action).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(action).toHaveBeenCalledTimes(1);
  });

  it('runs the earlier pick when a new one arrives first', () => {
    const first = vi.fn();
    const second = vi.fn();
    const exit = sheetExit(() => {});
    exit.leave(first);
    exit.leave(second);
    expect(first).toHaveBeenCalledTimes(1);
    exit.dismissed();
    expect(second).toHaveBeenCalledTimes(1);
  });

  it('does nothing for a dismissal with nothing picked', () => {
    const leaving = vi.fn();
    sheetExit(leaving).dismissed();
    expect(leaving).not.toHaveBeenCalled();
  });

  it('is wired to the sheet: hidden while leaving, action on dismissal', () => {
    const source = readFileSync('src/external/ExternalSheet.tsx', 'utf8');
    expect(source).toContain('visible={!leaving}');
    expect(source).toContain('onDismiss={exit.dismissed}');
    expect(source).toContain('exit.leave(fn)');
  });
});
