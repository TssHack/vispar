import { Image } from 'expo-image';
import { useEffect, useMemo, useState } from 'react';
import { Platform, Pressable, ScrollView, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Focusable } from '@/components/Focusable';
import { Icon, type IconName } from '@/components/Icon';
import { SheetModal } from '@/components/SheetModal';
import { Switch } from '@/components/Switch';
import { Text } from '@/components/Text';
import { useLayout } from '@/hooks/useLayout';
import { setSetting } from '@/settings/store';
import { useTheme } from '@/theme/ThemeProvider';

import type { ExternalApp } from './apps';
import { appIcon, appsFor, copyLink, detectInstalled, downloadPlaylist, downloadWithSystem, openInApp, openWithSystemPlayer, shareLink, openInBrowserTab, openWithAndroidChooser, webPlatform } from './launch';
import { setSheetListener, type SheetRequest } from './sheet';
import { sheetExit } from './sheetExit';

function Row({
  icon,
  image,
  title,
  subtitle,
  onPress,
  badge,
  preferred,
}: {
  icon?: IconName;
  image?: string | null;
  title: string;
  subtitle?: string;
  onPress: () => void;
  badge?: string;
  /** TV: takes the remote's focus when the sheet opens. */
  preferred?: boolean;
}) {
  const { colors } = useTheme();
  return (
    <Focusable
      onPress={onPress}
      hasTVPreferredFocus={preferred}
      accessibilityRole="button"
      accessibilityLabel={subtitle ? `${title}، ${subtitle}` : title}
      ringRadius={14}
      style={{ minHeight: 56, borderRadius: 14, paddingHorizontal: 12, flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface2 }}
    >
      <View style={{ width: 36, height: 36, borderRadius: 10, overflow: 'hidden', alignItems: 'center', justifyContent: 'center', backgroundColor: colors.surface }}>
        {image ? <Image source={{ uri: image }} style={{ width: 36, height: 36 }} /> : <Icon name={icon ?? 'play'} size={18} />}
      </View>
      <View style={{ flex: 1 }}>
        <Text size={14} weight={700}>
          {title}
        </Text>
        {subtitle ? (
          <Text size={12} color="muted">
            {subtitle}
          </Text>
        ) : null}
      </View>
      {badge ? (
        <View style={{ paddingHorizontal: 8, borderRadius: 999, backgroundColor: colors.accentSoft }}>
          <Text size={11} weight={700} color="accentText" line={1.8}>
            {badge}
          </Text>
        </View>
      ) : null}
    </Focusable>
  );
}

/** Global "play with…" / "download with…" chooser. Mounted once in the root layout. */
export function ExternalSheetHost() {
  const { colors } = useTheme();
  const { isWide, isTV } = useLayout();
  const insets = useSafeAreaInsets();
  const [req, setReq] = useState<SheetRequest | null>(null);
  const [installed, setInstalled] = useState<Set<string>>(new Set());
  const [icons, setIcons] = useState<Record<string, string | null>>({});
  const [remember, setRemember] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const exit = useMemo(
    () =>
      sheetExit((on) => {
        setLeaving(on);
        if (!on) setReq(null);
      }),
    [],
  );

  useEffect(() => {
    setSheetListener((r) => {
      exit.dismissed();
      setReq(r);
      setRemember(false);
    });
    return () => setSheetListener(null);
  }, [exit]);

  useEffect(() => {
    if (!req) return;
    detectInstalled().then(async (set) => {
      setInstalled(set);
      const apps = appsFor(req.kind, { tv: isTV }).filter((a) => set.has(a.id));
      const entries = await Promise.all(apps.map(async (a) => [a.id, await appIcon(a)] as const));
      setIcons(Object.fromEntries(entries));
    });
  }, [req, isTV]);

  if (!req) return null;
  const close = () => setReq(null);
  const isPlayer = req.kind === 'player';
  const apps = appsFor(req.kind, { tv: isTV });
  // Installed first; on Android only installed apps are listed unless none are.
  const installedApps = apps.filter((a) => installed.has(a.id));
  const shown: ExternalApp[] = Platform.OS === 'android' && installedApps.length ? [...installedApps, ...apps.filter((a) => !installed.has(a.id))] : apps;

  const pick = (fn: () => void, mode?: string) => {
    if (remember && mode) setSetting(isPlayer ? 'playerMode' : 'downloaderMode', mode);
    if (Platform.OS !== 'ios') {
      close();
      fn();
      return;
    }
    exit.leave(fn);
  };

  const centered = isWide || isTV;
  return (
    <SheetModal visible={!leaving} onDismiss={exit.dismissed} animationType={centered ? 'fade' : 'slide'} onRequestClose={close}>
      <View style={{ flex: 1, justifyContent: centered ? 'center' : 'flex-end', alignItems: 'center' }}>
        <Pressable tabIndex={-1} accessibilityLabel="بستن" onPress={close} style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, backgroundColor: 'rgba(4,4,7,0.72)' }} />
        <View
          accessibilityViewIsModal
          style={{
            width: centered ? 520 : '100%',
            maxHeight: '88%',
            backgroundColor: colors.surface,
            borderTopLeftRadius: 28,
            borderTopRightRadius: 28,
            borderRadius: centered ? 28 : undefined,
            paddingTop: 12,
            paddingHorizontal: 16,
            paddingBottom: 16 + (centered ? 0 : insets.bottom),
            gap: 12,
          }}
        >
          {!centered ? <View style={{ alignSelf: 'center', width: 40, height: 5, borderRadius: 3, backgroundColor: colors.lineStrong }} /> : null}
          <View>
            <Text size={18} weight={800} accessibilityRole="header">
              {isPlayer ? 'پخش با…' : 'دانلود با…'}
            </Text>
            <Text size={12} color="muted" numberOfLines={1}>
              {req.title}
            </Text>
          </View>
          {req.note ? (
            <View style={{ flexDirection: 'row', gap: 8, alignItems: 'flex-start', padding: 12, borderRadius: 14, backgroundColor: colors.accentSoft }}>
              <Icon name="info" size={16} color="accentText" />
              <Text size={12} color="text2" style={{ flex: 1 }}>
                {req.note}
              </Text>
            </View>
          ) : null}
          <ScrollView contentContainerStyle={{ gap: 8 }}>
            {isPlayer && req.playInternal ? (
              <Row icon="play" title="پلیر ویسپار" subtitle="پخش داخل برنامه" onPress={() => pick(req.playInternal!, 'internal')} preferred={isTV} />
            ) : null}
            {shown.map((app, i) => (
              <Row
                key={app.id}
                // The remote's focus starts in the sheet, not on the screen behind it.
                preferred={isTV && i === 0 && !(isPlayer && req.playInternal)}
                image={icons[app.id]}
                icon={isPlayer ? 'play' : 'download'}
                title={app.name}
                badge={installed.has(app.id) ? 'نصب‌شده' : undefined}
                subtitle={Platform.OS === 'android' && !installed.has(app.id) ? 'نصب نیست؛ صفحه‌ی دانلودش باز می‌شود' : undefined}
                onPress={() => pick(() => openInApp(app, req.url, req.title), app.id)}
              />
            ))}
            {isPlayer && Platform.OS === 'web' && webPlatform() === 'android' ? (
              <Row icon="tv" title="سایر برنامه‌ها" subtitle="انتخاب از برنامه‌های نصب‌شده روی گوشی" onPress={() => pick(() => openWithAndroidChooser(req.url, req.title))} />
            ) : null}
            {isPlayer && Platform.OS === 'web' && webPlatform() === 'desktop' ? (
              <Row
                icon="tv"
                title="VLC، PotPlayer یا MPC"
                subtitle="فایل پلی‌لیست ‎.m3u دانلود می‌شود؛ بازش کنید تا در پلیر سیستم پخش شود"
                badge="پیشنهادی"
                onPress={() => pick(() => downloadPlaylist(req.url, req.title))}
              />
            ) : null}
            {isPlayer && Platform.OS === 'web' ? (
              <Row icon="globe" title="باز کردن در تب مرورگر" subtitle="پلیر خود مرورگر؛ فایل‌های H.264 معمولاً پخش می‌شوند" onPress={() => pick(() => openInBrowserTab(req.url))} />
            ) : null}
            {isPlayer && Platform.OS !== 'web' ? (
              <Row icon="tv" title="سایر برنامه‌ها" subtitle="انتخاب از برنامه‌های نصب‌شده" onPress={() => pick(() => openWithSystemPlayer(req.url, req.title))} />
            ) : null}
            {!isPlayer ? (
              <Row
                icon="globe"
                title={Platform.OS === 'web' ? 'دانلود با مرورگر' : 'مرورگر / مدیر دانلود سیستم'}
                subtitle={Platform.OS === 'web' ? 'IDM و FDM هم دانلود مرورگر را می‌گیرند' : undefined}
                onPress={() => pick(() => downloadWithSystem(req.url, req.title), 'system')}
              />
            ) : null}
            {Platform.OS !== 'web' ? <Row icon="share" title="اشتراک‌گذاری لینک" subtitle="ارسال به هر برنامه‌ای" onPress={() => pick(() => shareLink(req.url, req.title))} /> : null}
            <Row icon="check" title="کپی لینک" subtitle={Platform.OS === 'web' ? 'برای JDownloader یا IDM' : undefined} onPress={() => pick(() => copyLink(req.url))} />
          </ScrollView>
          <View style={{ display: Platform.OS === 'web' ? 'none' : 'flex', flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', minHeight: 44 }}>
            <Text size={13} color="text2">
              انتخابم را به خاطر بسپار
            </Text>
            <Switch
              value={remember}
              onValueChange={setRemember}
              accessibilityLabel="انتخابم را به خاطر بسپار"
            />
          </View>
        </View>
      </View>
    </SheetModal>
  );
}
