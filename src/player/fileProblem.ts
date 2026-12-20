/**
 * Desktop app: why a file did not open. Chromium reports a missing file, a dead server and an unknown
 * codec with the same error, so the shell's relay is asked for the file's status.
 *
 * Null when the server does deliver the file, or when nothing certain can be said.
 */
export async function fileProblem(src: string, load: typeof fetch = fetch): Promise<string | null> {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 6000);
  try {
    // Through the relay for https files too: a redirect would fail the browser's own origin check.
    const url = src.startsWith('app:') ? src : `app://vispar/_media?u=${encodeURIComponent(src)}`;
    const { status } = await load(url, { headers: { Range: 'bytes=0-1' }, signal: ctrl.signal });
    if (status >= 500) return `Network error, response code: ${status}`;
    return [401, 403, 404, 410].includes(status) ? `Response code: ${status}` : null;
  } catch {
    return ctrl.signal.aborted ? 'Network timeout' : null;
  } finally {
    clearTimeout(timer);
    ctrl.abort(); // the status was enough; do not download the film
  }
}

/** Only the desktop shell has the relay. A browser may not read the status of another site. */
export const desktopFileProblem = typeof location !== 'undefined' && location.protocol === 'app:' ? fileProblem : undefined;
