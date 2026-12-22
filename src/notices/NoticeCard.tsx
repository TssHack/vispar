import { router } from 'expo-router';
import { View } from 'react-native';

import { Button } from '@/components/Button';
import { Focusable } from '@/components/Focusable';
import { Icon } from '@/components/Icon';
import { Text } from '@/components/Text';
import { useLayout } from '@/hooks/useLayout';
import { openLink } from '@/lib/openLink';
import { useTheme } from '@/theme/ThemeProvider';

import { isAppPage } from './feed';
import { closeNotice, useNotice } from './store';

/** Opens a page of the app, or an https address in the browser. */
export function openNoticeUrl(url: string) {
  if (isAppPage(url)) router.push(url as never);
  else void openLink(url);
}

/** The newest message from the server, on the home page until it is closed. */
export function NoticeCard() {
  const notice = useNotice();
  const { colors } = useTheme();
  const { gutter } = useLayout();
  if (!notice) return null;
  const { id, title, body, url, button } = notice;
  return (
    <View style={{ paddingHorizontal: gutter, paddingVertical: 12 }}>
      <View
        accessibilityRole="alert"
        style={{ flexDirection: 'row', alignItems: 'flex-start', gap: 12, padding: 14, borderRadius: 18, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.lineStrong }}
      >
        <Icon name="bell" size={20} color="accentText" />
        <View style={{ flex: 1, gap: 4 }}>
          <Text size={15} weight={800}>
            {title}
          </Text>
          <Text size={13} color="text2" line={1.8}>
            {body}
          </Text>
          {url ? <Button label={button ?? 'مشاهده'} onPress={() => openNoticeUrl(url)} style={{ alignSelf: 'flex-start', marginTop: 8 }} /> : null}
        </View>
        <Focusable
          onPress={() => closeNotice(id)}
          accessibilityRole="button"
          accessibilityLabel="بستن پیام"
          ringRadius={14}
          style={{ width: 44, height: 44, marginTop: -8, marginEnd: -8, borderRadius: 14, alignItems: 'center', justifyContent: 'center' }}
        >
          <Icon name="close" size={18} />
        </Focusable>
      </View>
    </View>
  );
}
