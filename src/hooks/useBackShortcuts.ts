import { router } from 'expo-router';
import { useEffect } from 'react';

import { isDesktopApp } from '@/update/target';

/**
 * Desktop app only: Alt+← and the mouse's Back side button go to the previous screen, as they do
 * in a browser. A browser already does this for the website, so it is not bound there.
 */
export function useBackShortcuts() {
  useEffect(() => {
    if (!isDesktopApp || typeof window === 'undefined') return;
    const back = (e: Event) => {
      if (!router.canGoBack()) return;
      e.preventDefault();
      router.back();
    };
    const onKey = (e: KeyboardEvent) => {
      if ((e.altKey && !e.ctrlKey && !e.metaKey && !e.shiftKey && e.key === 'ArrowLeft') || e.key === 'BrowserBack') back(e);
    };
    // Button 3 is the "back" side button.
    const onMouse = (e: MouseEvent) => {
      if (e.button === 3) back(e);
    };
    window.addEventListener('keydown', onKey);
    window.addEventListener('mouseup', onMouse);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('mouseup', onMouse);
    };
  }, []);
}
