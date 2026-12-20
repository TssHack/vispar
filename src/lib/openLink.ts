import { Linking } from 'react-native';

import { toast } from '@/components/Toast';

/** Long enough to read an address off a TV and start typing it on a phone. */
const ADDRESS_MS = 12_000;

/**
 * Opens a web address in the browser. Some TV boxes have none, and then nothing at all happened: the
 * address is shown instead, to open on another device. Resolves to whether it opened.
 */
export async function openLink(url: string): Promise<boolean> {
  try {
    await Linking.openURL(url);
    return true;
  } catch {
    toast(`مرورگری پیدا نشد. این نشانی را در دستگاه دیگری باز کنید:\n${url.replace(/^https:\/\//, '')}`, 'alert', ADDRESS_MS);
    return false;
  }
}
