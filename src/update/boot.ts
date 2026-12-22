import type { NetPhase, NetStatus } from '@/net/connectivity-rules';

export type CheckStatus = 'idle' | 'checking' | 'upToDate' | 'available' | 'error';

export type BootStepId = 'internet' | 'update' | 'server';
export type BootStepState = 'wait' | 'run' | 'done' | 'warn';
export type BootStep = { id: BootStepId; label: string; state: BootStepState; highlight?: boolean };

/**
 * Cap on how long the splash waits for an in-flight update check once the content server is
 * already online (measured from launch, overlapping the 2 s minimum splash time).
 */
export const BOOT_UPDATE_WAIT_MS = 4000;

/**
 * Bounded timeout for the splash update request so a slow or blocked GitHub endpoint settles to
 * `'error'` promptly instead of hanging for 30 s.
 */
export const BOOT_UPDATE_FETCH_TIMEOUT_MS = 10_000;

/**
 * Minimum gap between automatic update re-checks while stuck on `server`, so the 8 s connectivity
 * poll cannot hammer the unauthenticated GitHub API limit (60 req/hr).
 */
export const SERVER_UPDATE_RECHECK_MS = 60_000;

/**
 * Decides whether the splash/boot flow should start an automatic update check now.
 *
 * - Waits until internet connectivity is confirmed (`phase !== 'internet'` and `net !== 'offline'`).
 * - On native/desktop builds, runs once per launch in parallel with the content-server check.
 * - On plain web (including cached PWAs), stays quiet during normal loads and only checks GitHub
 *   Releases when the content server is unreachable (`net === 'server'`).
 * - While stuck on `server`, allows a throttled retry if the previous GitHub check failed.
 */
export function shouldTriggerBootUpdateCheck(input: {
  net: NetStatus;
  phase: NetPhase;
  supported: boolean;
  otaSupported: boolean;
  checkedThisBoot: boolean;
  updateStatus: CheckStatus;
  lastAttemptAt: number;
  now: number;
}): boolean {
  if (input.net === 'offline') return false;
  if (input.net === 'checking' && input.phase === 'internet') return false;
  if (input.updateStatus === 'checking' || input.updateStatus === 'available') return false;

  const canCheckNormally = input.supported || input.otaSupported;
  if (!canCheckNormally && input.net !== 'server') return false;

  if (!input.checkedThisBoot) return true;

  if (input.net === 'server' && input.updateStatus === 'error') {
    return input.now - input.lastAttemptAt >= SERVER_UPDATE_RECHECK_MS;
  }

  return false;
}

/**
 * Keeps the splash up briefly while an update check is still running and the content server is
 * already online, until either the check finishes or `BOOT_UPDATE_WAIT_MS` elapses.
 */
export function isBootWaitingForUpdate(input: {
  net: NetStatus;
  showUpdateStep: boolean;
  updateStatus: CheckStatus;
  waitTimedOut: boolean;
}): boolean {
  if (!input.showUpdateStep) return false;
  if (input.net !== 'online') return false;
  if (input.waitTimedOut) return false;
  return input.updateStatus === 'idle' || input.updateStatus === 'checking';
}

/**
 * Decides whether the boot flow should auto-open `UpdateSheet` right now. Returns a deduplication
 * key (`"<tag>:server"` or `"<tag>:online"`) when it should open, or `null` otherwise.
 *
 * When the content server is unreachable (`serverDown`), a previously skipped version is still
 * surfaced once so the user is not stranded on a filtered domain. Once dismissed during this
 * session, it will not pop up again automatically (the BootScreen button remains available).
 */
export function autoOpenKeyForBootUpdate(input: {
  status: CheckStatus;
  releaseTag: string | null;
  skippedTag: string | null;
  minShown: boolean;
  serverDown: boolean;
  dismissedTag: string | null;
  lastAutoOpenedKey: string | null;
  /** The owner wants everyone on this version: an earlier "later" or "skip" does not count. */
  required?: boolean;
}): string | null {
  if (!input.minShown) return null;
  if (input.status !== 'available' || !input.releaseTag) return null;
  if (input.required) {
    const key = `${input.releaseTag}:required`;
    return input.lastAutoOpenedKey === key ? null : key;
  }
  if (input.dismissedTag === input.releaseTag) return null;

  const mode = input.serverDown ? 'server' : 'online';
  if (!input.serverDown && input.skippedTag === input.releaseTag) return null;

  const key = `${input.releaseTag}:${mode}`;
  if (input.lastAutoOpenedKey === key) return null;
  if (mode === 'online' && input.lastAutoOpenedKey === `${input.releaseTag}:server`) return null;
  return key;
}

/** Ordered steps shown on the splash while probing connectivity and updates. */
export function getBootSteps(input: {
  phase: NetPhase;
  net: NetStatus;
  showUpdateStep: boolean;
  updateStatus: CheckStatus;
  updateVersionLabel?: string | null;
}): BootStep[] {
  const internetState: BootStepState = input.phase === 'internet' ? 'run' : 'done';
  const steps: BootStep[] = [{ id: 'internet', label: 'بررسی اینترنت', state: internetState }];

  if (input.showUpdateStep) {
    let state: BootStepState;
    let label = 'بررسی به‌روزرسانی';
    let highlight = false;
    if (input.phase === 'internet') {
      state = 'wait';
    } else if (input.updateStatus === 'idle' || input.updateStatus === 'checking') {
      state = 'run';
    } else if (input.updateStatus === 'error') {
      state = 'warn';
    } else if (input.updateStatus === 'available') {
      state = 'done';
      highlight = true;
      label = input.updateVersionLabel ? `نسخه‌ی جدید ${input.updateVersionLabel} آماده است` : 'نسخه‌ی جدید آماده است';
    } else {
      state = 'done';
    }
    steps.push({ id: 'update', label, state, highlight });
  }

  const serverState: BootStepState =
    input.phase === 'internet' ? 'wait' : input.phase === 'server' ? 'run' : input.net === 'server' ? 'warn' : 'done';
  steps.push({ id: 'server', label: 'اتصال به سرور محتوا', state: serverState });

  return steps;
}
