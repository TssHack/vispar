/**
 * - checking: probe in flight
 * - online:   internet works and the catalog API answered
 * - offline:  no internet at all
 * - server:   internet works but the catalog API is unreachable
 */
export type NetStatus = 'checking' | 'online' | 'offline' | 'server';

/** Which step of the probe is running (shown on the splash). */
export type NetPhase = 'internet' | 'server' | 'done';

/** What the catalogue servers said: one answered properly, the best was a server error, or nothing came back. */
export type ServerAnswer = 'up' | 'down' | 'silent';

/**
 * The result of one check. A server that answers is all the app needs, whatever the probes say: on some
 * networks the probe addresses are blocked. Even an error from a server proves there is internet.
 */
export function statusFor(internet: boolean, server: ServerAnswer): Exclude<NetStatus, 'checking'> {
  if (server === 'up') return 'online';
  return internet || server === 'down' ? 'server' : 'offline';
}

/**
 * Whether the app is cut off, for the strip above it. A check that is running does not answer that: the
 * strip stays until there is an answer, with the retry button the viewer has just pressed.
 */
export const isCutOff = (before: boolean, status: NetStatus): boolean => (status === 'checking' ? before : status !== 'online');

export const REPORT_GAP_MS = 10_000;

/** Whether a failure report should start a probe: only while online, and at most once per gap. Pure for tests. */
export function shouldProbe(status: NetStatus, now: number, lastProbe: number, gap = REPORT_GAP_MS): boolean {
  return status === 'online' && now - lastProbe >= gap;
}
