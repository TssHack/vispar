import { describe, expect, it, vi } from 'vitest';

vi.mock('@/config', () => ({
  config: { endpoints: [{ base: 'https://cdnd.ehsanjs.ir/api', key: '' }], timeoutMs: 1000, githubRepo: 'tsshack/vispar' },
}));

import { api, setNetworkFailureHandler } from '@/api/client';
import {
  autoOpenKeyForBootUpdate,
  BOOT_UPDATE_WAIT_MS,
  getBootSteps,
  isBootWaitingForUpdate,
  SERVER_UPDATE_RECHECK_MS,
  shouldTriggerBootUpdateCheck,
} from '@/update/boot';

describe('boot update trigger rules', () => {
  const base = {
    net: 'checking' as const,
    phase: 'server' as const,
    supported: true,
    otaSupported: false,
    checkedThisBoot: false,
    updateStatus: 'idle' as const,
    lastAttemptAt: 0,
    now: 100_000,
  };

  it('waits until internet is confirmed and never runs while offline', () => {
    expect(shouldTriggerBootUpdateCheck({ ...base, net: 'offline', phase: 'done' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck({ ...base, net: 'checking', phase: 'internet' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck(base)).toBe(true);
  });

  it('runs once per launch on native/desktop and ignores 8s server polling loops', () => {
    expect(shouldTriggerBootUpdateCheck({ ...base, net: 'server', phase: 'done', checkedThisBoot: true, updateStatus: 'upToDate' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck({ ...base, net: 'server', phase: 'done', checkedThisBoot: true, updateStatus: 'available' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck({ ...base, net: 'server', phase: 'done', checkedThisBoot: true, updateStatus: 'checking' })).toBe(false);
  });

  it('allows a throttled retry when the content server is down and the previous update check failed', () => {
    expect(
      shouldTriggerBootUpdateCheck({
        ...base,
        net: 'server',
        phase: 'done',
        checkedThisBoot: true,
        updateStatus: 'error',
        lastAttemptAt: 100_000,
        now: 100_000 + SERVER_UPDATE_RECHECK_MS - 1,
      }),
    ).toBe(false);
    expect(
      shouldTriggerBootUpdateCheck({
        ...base,
        net: 'server',
        phase: 'done',
        checkedThisBoot: true,
        updateStatus: 'error',
        lastAttemptAt: 100_000,
        now: 100_000 + SERVER_UPDATE_RECHECK_MS,
      }),
    ).toBe(true);
  });

  it('stays quiet on plain web during normal loads, and falls back to GitHub when the content server is unreachable', () => {
    const web = { ...base, supported: false, otaSupported: false };
    expect(shouldTriggerBootUpdateCheck({ ...web, net: 'checking', phase: 'server' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck({ ...web, net: 'online', phase: 'done' })).toBe(false);
    expect(shouldTriggerBootUpdateCheck({ ...web, net: 'server', phase: 'done' })).toBe(true);
  });
});

describe('boot wait cap', () => {
  it('waits for an in-flight update only while online, supported, and before the cap', () => {
    expect(BOOT_UPDATE_WAIT_MS).toBeGreaterThanOrEqual(2000);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'checking', waitTimedOut: false })).toBe(true);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'idle', waitTimedOut: false })).toBe(true);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'upToDate', waitTimedOut: false })).toBe(false);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'available', waitTimedOut: false })).toBe(false);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'error', waitTimedOut: false })).toBe(false);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: true, updateStatus: 'checking', waitTimedOut: true })).toBe(false);
    expect(isBootWaitingForUpdate({ net: 'online', showUpdateStep: false, updateStatus: 'checking', waitTimedOut: false })).toBe(false);
    expect(isBootWaitingForUpdate({ net: 'server', showUpdateStep: true, updateStatus: 'checking', waitTimedOut: false })).toBe(false);
  });
});

describe('UpdateSheet auto-open rules on splash', () => {
  const base = {
    status: 'available' as const,
    releaseTag: 'v2.5.7',
    skippedTag: null as string | null,
    minShown: true,
    serverDown: false,
    dismissedTag: null as string | null,
    lastAutoOpenedKey: null as string | null,
  };

  it('waits until the splash intro finishes before opening', () => {
    expect(autoOpenKeyForBootUpdate({ ...base, minShown: false })).toBeNull();
    expect(autoOpenKeyForBootUpdate(base)).toBe('v2.5.7:online');
  });

  it('respects a skipped version while online, but surfaces it when the content server is unreachable', () => {
    expect(autoOpenKeyForBootUpdate({ ...base, skippedTag: 'v2.5.7', serverDown: false })).toBeNull();
    expect(autoOpenKeyForBootUpdate({ ...base, skippedTag: 'v2.5.7', serverDown: true })).toBe('v2.5.7:server');
  });

  it('never re-opens a dismissed version in the same session, but opens a newer release', () => {
    expect(autoOpenKeyForBootUpdate({ ...base, serverDown: true, dismissedTag: 'v2.5.7' })).toBeNull();
    expect(autoOpenKeyForBootUpdate({ ...base, serverDown: true, releaseTag: 'v2.5.8', dismissedTag: 'v2.5.7' })).toBe('v2.5.8:server');
  });

  it('deduplicates repeated evaluations and does not re-open when recovering from server outage', () => {
    expect(autoOpenKeyForBootUpdate({ ...base, serverDown: true, lastAutoOpenedKey: 'v2.5.7:server' })).toBeNull();
    expect(autoOpenKeyForBootUpdate({ ...base, serverDown: false, lastAutoOpenedKey: 'v2.5.7:server' })).toBeNull();
  });
});

describe('splash step rows', () => {
  it('shows three steps on supported builds and runs update + server in parallel after internet', () => {
    const duringInternet = getBootSteps({ phase: 'internet', net: 'checking', showUpdateStep: true, updateStatus: 'idle' });
    expect(duringInternet.map((s) => [s.id, s.state])).toEqual([
      ['internet', 'run'],
      ['update', 'wait'],
      ['server', 'wait'],
    ]);

    const duringServer = getBootSteps({ phase: 'server', net: 'checking', showUpdateStep: true, updateStatus: 'checking' });
    expect(duringServer.map((s) => [s.id, s.state])).toEqual([
      ['internet', 'done'],
      ['update', 'run'],
      ['server', 'run'],
    ]);

    const withUpdate = getBootSteps({
      phase: 'server',
      net: 'checking',
      showUpdateStep: true,
      updateStatus: 'available',
      updateVersionLabel: '۲٫۵٫۷',
    });
    expect(withUpdate[1]).toMatchObject({ id: 'update', state: 'done', highlight: true, label: 'نسخه‌ی جدید ۲٫۵٫۷ آماده است' });

    const withError = getBootSteps({ phase: 'done', net: 'online', showUpdateStep: true, updateStatus: 'error' });
    expect(withError.map((s) => [s.id, s.state])).toEqual([
      ['internet', 'done'],
      ['update', 'warn'],
      ['server', 'done'],
    ]);
  });

  it('keeps two steps on plain web when no update check is active', () => {
    const webSteps = getBootSteps({ phase: 'server', net: 'checking', showUpdateStep: false, updateStatus: 'idle' });
    expect(webSteps.map((s) => s.id)).toEqual(['internet', 'server']);
  });
});

describe('GitHub releases check isolation', () => {
  it('a failing GitHub release check does not trigger the content-server failure handler', async () => {
    let calls = 0;
    setNetworkFailureHandler(() => void calls++);
    await expect(
      api.releases({
        fetchImpl: (async () => {
          throw new TypeError('Failed to fetch');
        }) as typeof fetch,
      }),
    ).rejects.toThrow();
    expect(calls).toBe(0);
    setNetworkFailureHandler(null);
  });
});

describe('a required update', () => {
  const base = { status: 'available' as const, releaseTag: 'v2.8.0', skippedTag: 'v2.8.0', minShown: true, serverDown: false, dismissedTag: 'v2.8.0', lastAutoOpenedKey: 'v2.8.0:online' };

  it('opens although the version was skipped, put off and shown before, and then only once', () => {
    expect(autoOpenKeyForBootUpdate(base)).toBeNull();
    expect(autoOpenKeyForBootUpdate({ ...base, required: true })).toBe('v2.8.0:required');
    expect(autoOpenKeyForBootUpdate({ ...base, required: true, lastAutoOpenedKey: 'v2.8.0:required' })).toBeNull();
    expect(autoOpenKeyForBootUpdate({ ...base, required: true, minShown: false })).toBeNull();
  });
});
