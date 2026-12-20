import { useEffect, useState } from 'react';
import { AccessibilityInfo, Platform } from 'react-native';

/** True while TalkBack or VoiceOver is on. Always false on the web: browsers do not say, and the stub there answers yes. */
export function useScreenReader(): boolean {
  const [on, setOn] = useState(false);
  useEffect(() => {
    if (Platform.OS === 'web') return;
    let changed = false;
    const sub = AccessibilityInfo.addEventListener('screenReaderChanged', (enabled) => {
      changed = true;
      setOn(enabled);
    });
    AccessibilityInfo.isScreenReaderEnabled().then(
      (enabled) => {
        // The answer can arrive after a change, or after the screen is gone.
        if (!changed) setOn(enabled);
      },
      () => {},
    );
    return () => {
      changed = true;
      sub.remove();
    };
  }, []);
  return on;
}
