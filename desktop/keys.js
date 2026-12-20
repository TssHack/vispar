'use strict';

/**
 * F11 toggles full screen, Esc leaves it. The Esc press that leaves full screen belongs to the window
 * alone: its key-down, repeats and key-up stay away from the page, which would also go back.
 */
function fullScreenKeys(win) {
  let leaving = false;
  return (e, input) => {
    if (input.key === 'Escape' && leaving && (input.type === 'keyUp' || input.isAutoRepeat)) {
      if (input.type === 'keyUp') leaving = false;
      e.preventDefault();
      return;
    }
    if (input.type !== 'keyDown') return;
    leaving = false;
    if (input.key === 'F11') {
      win.setFullScreen(!win.isFullScreen());
      e.preventDefault();
    } else if (input.key === 'Escape' && win.isFullScreen() && !input.isAutoRepeat) {
      leaving = true;
      win.setFullScreen(false);
      e.preventDefault();
    }
  };
}

module.exports = { fullScreenKeys };
