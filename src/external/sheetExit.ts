/**
 * Holds the action picked in a sheet until the sheet has gone.
 *
 * iOS presents the share sheet over the topmost window. Started while the picking sheet is still on its
 * way out, it is presented on that window and leaves with it, so the viewer sees nothing. The action
 * waits for the sheet's dismissal, or for `ms` if the platform never reports one.
 */
export function sheetExit(setLeaving: (leaving: boolean) => void, ms = 1500) {
  let pending: (() => void) | null = null;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const dismissed = () => {
    clearTimeout(timer);
    const action = pending;
    pending = null;
    if (!action) return;
    setLeaving(false);
    action();
  };

  return {
    /** Starts closing the sheet; `action` runs once it is gone. */
    leave(action: () => void) {
      dismissed();
      pending = action;
      setLeaving(true);
      timer = setTimeout(dismissed, ms);
    },
    /** The sheet is gone, or another request replaces it: run what was picked. */
    dismissed,
  };
}
