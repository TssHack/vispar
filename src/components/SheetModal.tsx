import { Modal, type ModalProps } from 'react-native';

/** Every way the app itself can be held. */
const ORIENTATIONS: ModalProps['supportedOrientations'] = ['portrait', 'portrait-upside-down', 'landscape', 'landscape-left', 'landscape-right'];

/**
 * The window under every sheet of the app. On an iPhone a plain `Modal` allows portrait only, and the
 * player locks the phone to landscape: iOS closes an app that presents a window with no orientation in
 * common with it. An iPad allows all of them by default, so it never shows there.
 */
export function SheetModal(props: ModalProps) {
  return <Modal supportedOrientations={ORIENTATIONS} transparent statusBarTranslucent {...props} />;
}
