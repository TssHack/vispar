import { useEvent, useEventListener } from 'expo';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import { LinearGradient } from 'expo-linear-gradient';
import { useFocusEffect, useIsFocused, useLocalSearchParams, useNavigation } from 'expo-router';
import * as ScreenOrientation from 'expo-screen-orientation';
import { StatusBar } from 'expo-status-bar';
import { useVideoPlayer, VideoView } from 'expo-video';
import { useCallback, useEffect, useId, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, AppState, BackHandler, Linking, Platform, Pressable, ScrollView, View, type ViewStyle } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import type { ContentType, Source } from '@/api/types';
import { Button } from '@/components/Button';
import { CrashScreen } from '@/components/CrashScreen';
import { goBack } from '@/components/DetailHeader';
import { Focusable } from '@/components/Focusable';
import { Icon, type IconName } from '@/components/Icon';
import { NotFound } from '@/components/NotFound';
import { ErrorState } from '@/components/States';
import { Text } from '@/components/Text';
import { toast } from '@/components/Toast';
import { download, playInternal } from '@/external/actions';
import { copyLink } from '@/external/launch';
import * as Clipboard from 'expo-clipboard';
import { explainPlaybackError, isBlockedByBrowser, playableUrl, upgradeToHttps } from '@/lib/media';
import { openExternalSheet } from '@/external/sheet';
import { useLayout } from '@/hooks/useLayout';
import { useRemote } from '@/hooks/useRemote';
import { useScreenReader } from '@/hooks/useScreenReader';
import { canResume, getProgress, progressKey, saveProgress, snapshot } from '@/library/store';
import { faClock, faNum, shortQuality, isStreamOnly, qualityLabel } from '@/lib/format';
import { liftLabel, liftPx, stepLift, SUBTITLE_LIFTS } from '@/lib/subtitlePosition';
import { canPlayInApp, containerLabel, containerOf, isTrailer, likelyUnsupportedOn } from '@/lib/containers';
import { appPlatform } from '@/lib/platform';
import { sortSources } from '@/lib/sources';
import { alternatives, carryOver, diagnostic, recovery, shouldTryDecoder } from '@/player/recovery';
import { attachHls, needsHls } from '@/player/hls';
import { needsScreen, ScreenAwake } from '@/player/awake';
import { describeAudio, findAudio, getPlaybackChoice, rememberPlayback, rememberQuality, sourceFor, type AudioChoice } from '@/player/choices';
import { backStep, hideDelay, isRevealClick, MouseWake } from '@/player/controls';
import { Decoder, engineLabel, type Engine } from '@/player/engine';
import { EngineSurface, alternative, only } from '@/player/EngineSurface';
import { enterFullscreen } from '@/player/fullscreen';
import { SeekBar } from '@/player/SeekBar';
import { usePlayContext } from '@/player/usePlayContext';
import { observeWebVideoError } from '@/player/webVideoError';
import { SubtitleOverlay } from '@/components/SubtitleOverlay';
import { useSubtitles } from '@/hooks/useSubtitles';
import { subtitleHint } from '@/lib/subtitles/parse';
import { subtitleKey } from '@/lib/subtitles/store';
import { isPersianTrack, subtitleLinkFrom } from '@/lib/subtitles/tracks';
import { getSettings, setSetting, useSetting, type SubtitleBackground, type SubtitleSize } from '@/settings/store';
import { useTheme } from '@/theme/ThemeProvider';

/** A player crash returns to the previous screen instead of replacing the whole app. */
export function ErrorBoundary({ error, retry }: { error: Error; retry: () => Promise<void> }) {
  return <CrashScreen error={error} retry={() => void retry()} onBack={goBack} />;
}

function audioIdentity(track: { id?: string; language: string; label: string }, index: number) {
  return track.id ?? JSON.stringify([track.language, track.label, index]);
}

const SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 2];
const FIT_NEXT = { contain: 'cover', cover: 'fill', fill: 'contain' } as const;
const FIT_LABEL = { contain: 'اصلی', cover: 'پر کردن', fill: 'کشیده' } as const;
type Menu = null | 'quality' | 'speed' | 'more' | 'subtitles' | 'subStyle';

const SUB_SIZES: [SubtitleSize, string][] = [
  ['sm', 'کوچک'],
  ['md', 'معمولی'],
  ['lg', 'بزرگ'],
];
const SUB_BACKGROUNDS: [SubtitleBackground, string][] = [
  ['none', 'بدون'],
  ['soft', 'نیمه‌شفاف'],
  ['solid', 'تیره'],
];

function CtrlButton({ icon, label, onPress, size = 48, iconSize = 24, filled }: { icon: IconName; label: string; onPress: () => void; size?: number; iconSize?: number; filled?: boolean }) {
  return (
    <Focusable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={label}
      ringRadius={size / 2}
      style={{ width: size, height: size, borderRadius: size / 2, alignItems: 'center', justifyContent: 'center', backgroundColor: filled ? 'rgba(30,33,42,0.84)' : 'transparent' }}
    >
      <Icon name={icon} size={iconSize} color="#F4F1EA" />
    </Focusable>
  );
}

function PillButton({ icon, text, label, onPress, compact = false, active = false, tv = false }: {
  icon: IconName; text: string; label: string; onPress: () => void; compact?: boolean; active?: boolean; tv?: boolean;
}) {
  const { colors } = useTheme();
  const color = active ? colors.accent : '#F6F5FA';
  return (
    <Focusable onPress={onPress} accessibilityRole="button" accessibilityLabel={label} accessibilityHint={text}
      ringRadius={14} grow={tv}
      style={{ height: tv ? 56 : 44, minWidth: tv ? 56 : 44, paddingHorizontal: compact ? 0 : tv ? 20 : 14,
        flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, borderRadius: 14, borderWidth: 1,
        borderColor: active ? colors.accent : 'rgba(255,255,255,0.13)', backgroundColor: 'rgba(32,34,41,0.84)' }}>
      <Icon name={icon} size={tv ? 25 : 20} color={color} />
      {!compact ? <Text size={tv ? 17 : 14} numberOfLines={1} weight={700} color={color}>{text}</Text> : null}
    </Focusable>
  );
}

/** Section title inside a player menu (not focusable). */
function MenuHeading({ text }: { text: string }) {
  return (
    <Text size={12} weight={700} color="#A7A3B3" style={{ paddingHorizontal: 14, paddingTop: 10, paddingBottom: 4 }}>
      {text}
    </Text>
  );
}

function MenuRow({ label, sub, selected, preferred, onPress }: { label: string; sub?: string; selected?: boolean; preferred?: boolean; onPress: () => void }) {
  const { colors } = useTheme();
  return (
    <Focusable
      onPress={onPress}
      accessibilityRole="menuitem"
      aria-selected={!!selected}
      {...(preferred ? ({ hasTVPreferredFocus: true } as object) : {})}
      ringRadius={12}
      style={{ minHeight: 48, paddingHorizontal: 14, borderRadius: 12, flexDirection: 'row', alignItems: 'center', gap: 10, backgroundColor: selected ? 'rgba(255,255,255,0.1)' : 'transparent' }}
    >
      <View style={{ flex: 1 }}>
        <Text size={14} weight={selected ? 800 : 600} color="#F4F1EA">
          {label}
        </Text>
        {sub ? (
          <Text size={12} color="#A7A3B3">
            {sub}
          </Text>
        ) : null}
      </View>
      {selected ? <Icon name="check" size={18} color={colors.accent} /> : null}
    </Focusable>
  );
}

export default function PlayerScreen() {
  const tag = 'vispar-player' + useId();
  // Owned here, not by one playback: a quality change or the next episode must not let go of the screen.
  const [awake] = useState(() => new ScreenAwake({ hold: () => activateKeepAwakeAsync(tag), free: () => deactivateKeepAwake(tag) }));
  useEffect(() => () => awake.release(), [awake]);
  const params = useLocalSearchParams<PlayerParams>();
  return <Session key={JSON.stringify([params.type, params.id, params.s, params.e, params.url])} params={params} awake={awake} />;
}

/** `ep`: the episode's id, so Continue Watching finds it after the catalogue moved it. */
type PlayerParams = { url?: string; q?: string; title?: string; type?: string; id?: string; s?: string; e?: string; ep?: string };
type Attempt = {
  engine: Engine;
  manualEngine: boolean;
  source: Source;
  failed: string[];
  position: number;
  playing: boolean;
  rate: number;
  muted: boolean;
  volume: number;
  resumed: boolean;
  full: boolean;
  fit: ReturnType<typeof getSettings>['videoFit'];
  audio?: AudioChoice;
};

function Session({ params, awake }: { params: PlayerParams; awake: ScreenAwake }) {
  const [{ attempt, generation }, setAttempt] = useState<{ attempt: Attempt | null; generation: number }>({ attempt: null, generation: 0 });
  const change = useCallback((next: Attempt) => {
    setAttempt(previous => ({ attempt: next, generation: previous.generation + 1 }));
  }, []);
  return <ResolveSource key={generation} params={params} attempt={attempt} change={change} awake={awake} />;
}

// Each attempt owns its decoder, event subscriptions and timers. A late event from a
// released player cannot change the pending seek or the end screen of its successor.
function useSessionSource(params: PlayerParams, attempt: Attempt | null) {
  const type = params.type === 'movie' || params.type === 'serie' ? (params.type as ContentType) : undefined;
  const id = Number(params.id ?? 0);
  const sIdx = params.s !== undefined ? Number(params.s) : undefined;
  const eIdx = params.e !== undefined ? Number(params.e) : undefined;
  const ctx = usePlayContext(type, id, sIdx, eIdx, params.ep ? Number(params.ep) || undefined : undefined);

  const fallbackSource = useMemo<Source | null>(() => (params.url ? { id: 0, quality: params.q ?? '', type: '', url: params.url } : null), [params.url, params.q]);
  const sources = useMemo(() => (ctx.sources.length ? sortSources(ctx.sources) : fallbackSource ? [fallbackSource] : []), [ctx.sources, fallbackSource]);
  const [current, setCurrent] = useState<Source | null>(() =>
    attempt?.source ?? ctx.sources.find(s => s.url === fallbackSource?.url) ?? fallbackSource,
  );
  const title = ctx.poster?.title ?? params.title ?? '';
  /** Where progress is kept. A trailer has none: it would overwrite the position of the film. */
  const key = type && !(current && isTrailer(current)) ? progressKey(type, id, ctx.episode?.episodeId) : null;
  /** Sound, speed and quality belong to the whole series, not to one episode. */
  const titleKey = type ? progressKey(type, id) : null;
  useEffect(() => {
    // Opened without a URL (e.g. from "continue watching"): use the usual quality once known.
    if (!current && ctx.sources.length) setCurrent(sourceFor(titleKey, ctx.sources));
  }, [current, ctx.sources, titleKey]);

  const [https, setHttps] = useState<string | false>();
  const needsUpgrade = !!current && isBlockedByBrowser(current.url);
  useEffect(() => {
    if (!current || !needsUpgrade) return;
    let active = true;
    void upgradeToHttps(current.url).then(url => {
      if (active) setHttps(url ?? false);
    });
    return () => { active = false; };
  }, [current, needsUpgrade]);
  const blocked = needsUpgrade && !https;
  const checkingHttps = blocked && https === undefined;
  const uri = current && !blocked && canPlayInApp(current, appPlatform()) ? playableUrl(https || current.url) : null;
  const hls = !!current && containerOf(current) === 'm3u8';
  const useMse = useMemo(() => hls && needsHls(), [hls]);
  return { type, id, sIdx, ctx, sources, current, title, key, titleKey, blocked, checkingHttps, uri, hls, useMse, manifest: https || current?.url };
}

type PlaybackProps = { attempt: Attempt | null; change: (next: Attempt) => void; awake: ScreenAwake };

function ResolveSource({ params, ...props }: PlaybackProps & { params: PlayerParams }) {
  const session = useSessionSource(params, props.attempt);
  // Mount with a final URL: Expo's web replaceAsync starts playback even when paused.
  return <Playback key={session.uri} session={session} {...props} />;
}

function Playback({ session, attempt, change, awake }: PlaybackProps & { session: ReturnType<typeof useSessionSource> }) {
  const focused = useIsFocused();
  const [foreground, setForeground] = useState(AppState.currentState !== 'background');
  useEffect(() => {
    const sub = AppState.addEventListener('change', state => setForeground(state === 'active'));
    return () => sub.remove();
  }, []);
  const active = focused && foreground;
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const { isTV, isWide, width, height: screenH, gutter } = useLayout();
  const skip = useSetting('skipSeconds');
  const autoplayNext = useSetting('autoplayNext');
  const phone = Platform.OS !== 'web' && !isTV && Math.min(width, 900) < 700;
  const [full, setFull] = useState(attempt?.full ?? phone);
  const navigation = useNavigation();
  // iOS asks the page for its status bar, not the StatusBar element below (#94): light on the black
  // player in either theme, and gone in full screen.
  useLayoutEffect(() => {
    if (Platform.OS === 'ios') navigation.setOptions({ statusBarStyle: 'light', statusBarHidden: full });
  }, [navigation, full]);
  useEffect(() => {
    if (Platform.OS !== 'web') return;
    const sync = () => setFull(!!document.fullscreenElement);
    sync();
    document.addEventListener('fullscreenchange', sync);
    return () => document.removeEventListener('fullscreenchange', sync);
  }, []);
  const [fit, setFit] = useState(attempt?.fit ?? getSettings().videoFit);

  const { type, id, sIdx, ctx, sources, current, title, key, titleKey, blocked, checkingHttps, uri, hls, useMse } = session;
  const [metadata] = useState({ title, artist: ctx.subtitle || undefined });
  const [preference] = useState(() => getSettings().playbackEngine);
  const supported = current && /^(https?|file):\/\//i.test(current.url) ? alternative : null;
  const engine = attempt?.engine ?? (only && supported ? only : supported && preference === supported ? supported : 'system');
  const [decoder] = useState(() => engine === 'system' ? null : new Decoder());
  const system = useVideoPlayer(!decoder && uri && !useMse ? { uri, metadata, contentType: hls ? 'hls' : 'auto' } : null, p => {
    if (!decoder && Platform.OS !== 'web') p.timeUpdateEventInterval = 0.5;
  });
  const player = decoder ?? system;
  useEffect(() => {
    if (decoder || Platform.OS !== 'web') return;
    system.timeUpdateEventInterval = 0.5;
    return () => { system.timeUpdateEventInterval = 0; };
  }, [system, decoder]);

  // Whatever takes the user away from the player (a link, a notification, the back stack), the
  // video must not keep playing unseen behind the new screen.
  useFocusEffect(
    useCallback(
      () => () => {
        try {
          player.pause();
        } catch {
          // Already released on unmount.
        }
      },
      [player],
    ),
  );

  const videoViewRef = useRef<VideoView>(null);
  const { status, error } = useEvent(player, 'statusChange', { status: player.status });
  const [webError, setWebError] = useState<string | null>(null);
  const { isPlaying } = useEvent(player, 'playingChange', { isPlaying: player.playing });
  const { currentTime } = useEvent(player, 'timeUpdate', { currentTime: player.currentTime, currentLiveTimestamp: null, currentOffsetFromLive: null, bufferedPosition: 0 });
  const { playbackRate } = useEvent(player, 'playbackRateChange', { playbackRate: player.playbackRate, oldPlaybackRate: 1 });
  const { muted } = useEvent(player, 'mutedChange', { muted: player.muted });
  const { availableAudioTracks } = useEvent(player, 'availableAudioTracksChange', { availableAudioTracks: player.availableAudioTracks });
  const { audioTrack } = useEvent(player, 'audioTrackChange', { audioTrack: player.audioTrack });
  const duration = player.duration || 0;

  const [fatal, setFatal] = useState<string>();
  const getVideo = useCallback(() => {
    if (Platform.OS !== 'web') return null;
    const ref = videoViewRef.current as unknown as { nativeRef?: { current?: HTMLVideoElement } } | null;
    const mounted = (player as unknown as { _mountedVideos?: Set<HTMLVideoElement> })._mountedVideos;
    return ref?.nativeRef?.current ?? mounted?.values().next().value ?? null;
  }, [player]);

  useEffect(() => {
    if (decoder || Platform.OS !== 'web' || !uri) return;
    if (useMse) {
      const video = getVideo();
      if (!video) {
        setFatal('HLS unsupported');
        return;
      }
      // hls.js handles recoverable errors itself. Only a fatal error should replace it.
      return attachHls(video, session.manifest ?? uri, setFatal, playableUrl);
    }
    // Expo can miss an error that predates the VideoView mount effect (#60).
    return observeWebVideoError({ getVideo, onError: setWebError });
  }, [decoder, getVideo, useMse, uri, session.manifest]);

  const effectiveStatus = fatal || webError ? 'error' : status;
  const effectiveError = fatal || webError ? { message: fatal || webError } : error;
  const message = effectiveError?.message ?? '';
  const started = useRef(false);
  const wantsPlay = useRef(attempt?.playing ?? true);
  const position = useRef(attempt?.position ?? 0);
  const startedAt = useRef(Date.now());
  const readyAfter = useRef<number | null>(null);
  const stalls = useRef(0);
  useEffect(() => {
    if (effectiveStatus === 'loading' && started.current && wantsPlay.current) stalls.current += 1;
  }, [effectiveStatus]);
  useEffect(() => {
    if (!active || !uri || effectiveStatus !== 'readyToPlay' || started.current) return;
    started.current = true;
    readyAfter.current = Date.now() - startedAt.current;
    if (attempt) {
      player.muted = attempt.muted;
      player.volume = attempt.volume;
      player.playbackRate = attempt.rate;
      if (engine !== 'vlc' && position.current > 0) player.currentTime = duration > 0 ? Math.min(position.current, Math.max(0, duration - 1)) : position.current;
    } else if (type === 'serie') {
      const { rate } = getPlaybackChoice(titleKey);
      if (rate) player.playbackRate = rate;
    }
    if (wantsPlay.current && engine !== 'vlc') {
      // Autoplay with sound may be refused. Leave the play control available.
      const video = getVideo();
      if (Platform.OS === 'web' && video) void video.play().catch(() => {});
      else player.play();
    }
  }, [active, uri, effectiveStatus, player, attempt, duration, getVideo, engine, type, titleKey]);

  // Once per player: go back to the sound chosen for this title, or playing before a quality or engine
  // change. VLC reports tracks one at a time, so no match yet does not end the search.
  const [wantedAudio] = useState(() => attempt?.audio ?? getPlaybackChoice(titleKey).audio);
  const audioSettled = useRef(!wantedAudio);
  useEffect(() => {
    if (audioSettled.current || !wantedAudio || effectiveStatus !== 'readyToPlay' || availableAudioTracks.length < 2) return;
    const live = findAudio(player.availableAudioTracks, wantedAudio);
    if (!live) return;
    audioSettled.current = true;
    const now = player.audioTrack && describeAudio(player.audioTrack);
    const next = describeAudio(live);
    if (now?.language !== next.language || now.label !== next.label) player.audioTrack = live;
  }, [wantedAudio, effectiveStatus, availableAudioTracks, player]);

  useEffect(() => {
    if (!active || !uri || effectiveStatus === 'error') return;
    // Some decoders report ready while the playback clock is frozen. A deliberate
    // pause, rejected autoplay or a background tab must not trigger recovery.
    if (effectiveStatus === 'readyToPlay' && !isPlaying) return;
    if (started.current && !wantsPlay.current && !isPlaying) return;
    const timer = setTimeout(() => {
      if (Platform.OS === 'web' && document.hidden) return;
      if (player.playing || player.status !== 'readyToPlay') {
        player.pause();
        setFatal('Network timeout');
      }
    }, 30000);
    return () => clearTimeout(timer);
  }, [active, uri, player, effectiveStatus, isPlaying, currentTime]);

  useEffect(() => {
    if (started.current && effectiveStatus === 'readyToPlay' && currentTime > 0) position.current = currentTime;
  }, [currentTime, effectiveStatus]);

  // ---------- subtitles ----------
  const subtitleStyle = useSetting('subtitleSize');
  const subtitleBackground = useSetting('subtitleBackground');
  const subtitleLift = useSetting('subtitleLift');
  const subs = useSubtitles({
    key: type ? subtitleKey(type, id, ctx.episode?.episodeId) : null,
    source: current,
    title,
    player,
    engineTracks: !!decoder,
  });
  /** Short label for the control bar: what the subtitle button currently shows. */
  const activeTrackInfo = subs.tracks.find((t) => t.id === subs.activeTrack);
  const subtitleLabel =
    !subs.cues.length && !subs.activeTrack
      ? 'خاموش'
      : (activeTrackInfo && isPersianTrack({ ...activeTrackInfo, name: activeTrackInfo.label })) || (subs.sidecarUrl && /\.(fa|persian|per)\.(srt|vtt)/i.test(subs.sidecarUrl))
        ? 'فارسی'
        : 'روشن';

  // ---------- controls visibility ----------
  const [visible, setVisible] = useState(true);
  const [menu, setMenu] = useState<Menu>(null);
  const [scrubbing, setScrubbing] = useState(false);
  /** TV: which control takes focus when the overlay appears. Left/right on a hidden overlay start a seek, so the bar gets it. */
  const [entry, setEntry] = useState<'play' | 'seek'>('play');
  const [seekFocused, setSeekFocused] = useState(false);
  useEffect(() => {
    // The overlay unmounts without a blur event, so forget the focus state when it hides.
    if (visible) return;
    setSeekFocused(false);
    setEntry('play');
  }, [visible]);
  const screenReader = useScreenReader();
  const hideTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const poke = useCallback(() => {
    setVisible(true);
    if (hideTimer.current) clearTimeout(hideTimer.current);
    const delay = hideDelay({ playing: isPlaying, busy: !!menu || scrubbing, isTV, screenReader });
    if (delay !== null) hideTimer.current = setTimeout(() => setVisible(false), delay);
  }, [isTV, isPlaying, menu, scrubbing, screenReader]);
  useEffect(() => {
    if (!isPlaying || menu || scrubbing) {
      setVisible(true);
      if (hideTimer.current) clearTimeout(hideTimer.current);
    } else poke();
  }, [isPlaying, menu, scrubbing, poke]);

  useEffect(() => () => {
    if (hideTimer.current) clearTimeout(hideTimer.current);
  }, []);

  // ---------- actions ----------
  const [ended, setEnded] = useState(false);
  const searching = checkingHttps || (!current && ctx.lookup === 'loading');
  const wantsScreen = needsScreen({ playing: isPlaying, status: effectiveStatus, searching, paused: !wantsPlay.current, ended });
  // A browser drops the lock of a hidden page, so it has to be taken again on the way back.
  const hidden = Platform.OS === 'web' && !foreground;
  useEffect(() => {
    if (hidden) awake.release();
    else awake.set(wantsScreen);
  }, [awake, hidden, wantsScreen]);
  const [countdown, setCountdown] = useState<number | null>(null);
  const leaveEnd = useCallback(() => {
    setEnded(false);
    setCountdown(null);
  }, []);
  // React to a new start, not to `isPlaying`: a player can report the end before it reports the stop.
  useEventListener(player, 'playingChange', (e) => {
    if (e.isPlaying) leaveEnd();
  });
  const seekTo = useCallback(
    (t: number) => {
      leaveEnd();
      position.current = Math.max(0, duration ? Math.min(t, duration - 1) : t);
      player.currentTime = position.current;
    },
    [player, duration, leaveEnd],
  );
  const toggle = useCallback(() => {
    wantsPlay.current = !player.playing;
    if (!wantsPlay.current) return player.pause();
    if (ended) seekTo(0);
    player.play();
  }, [player, ended, seekTo]);
  const seekBy = useCallback(
    (d: number) => {
      leaveEnd();
      player.seekBy(d);
      poke();
    },
    [player, poke, leaveEnd],
  );
  const resumeChecked = useRef(attempt?.resumed ?? false);
  const switchSource = useCallback((source: Source, automatic = false, target: Engine = engine) => {
    if (!current || !focused) return;
    const ready = started.current && player.status === 'readyToPlay' && effectiveStatus !== 'error';
    // During buffering the last progress event can lag behind a manual pause or seek.
    const live = started.current && effectiveStatus !== 'error' && !automatic ? player.currentTime : 0;
    change({
      source,
      engine: target,
      manualEngine: (!automatic && target !== engine) || !!attempt?.manualEngine,
      failed: automatic ? [...(attempt?.failed ?? []), current.url] : [],
      playing: ready && !automatic ? player.playing : wantsPlay.current,
      rate: started.current ? player.playbackRate : attempt?.rate ?? 1,
      muted: started.current ? player.muted : attempt?.muted ?? false,
      volume: started.current ? player.volume : attempt?.volume ?? 1,
      ...carryOver(current, source, {
        position: Number.isFinite(live) && live > 0 ? live : position.current,
        resumed: resumeChecked.current,
        // Until the wanted sound is found, keep looking for it rather than for the default.
        audio: audioSettled.current && player.audioTrack ? describeAudio(player.audioTrack) : wantedAudio,
      }),
      fit,
      full,
    });
  }, [attempt, change, current, effectiveStatus, engine, fit, full, focused, player, wantedAudio]);

  const report = current && effectiveStatus === 'error'
    ? diagnostic(appPlatform(), current, message, (attempt?.failed.length ?? 0) + 1, position.current)
      + (only ? '' : ' engine=' + engine) + '\nreadyMs=' + (readyAfter.current ?? 'unknown') + ' stalls=' + stalls.current
    : '';
  const otherEngine: Engine | null = only ? null : decoder ? 'system' : supported;
  const switchEngine = () => {
    if (current && otherEngine) switchSource(current, false, otherEngine);
  };
  const retryEngine = !decoder && !attempt?.manualEngine && supported && preference !== 'system' && shouldTryDecoder(message, attempt?.failed.length ?? 0)
    ? supported : null;
  const nextTry = (!decoder || only) && current && effectiveStatus === 'error' && !blocked
    ? retryEngine ? current : recovery(current, sources, attempt?.failed ?? [], message)
    : null;
  useEffect(() => {
    if (!nextTry || !active) return;
    const timer = setTimeout(() => switchSource(nextTry, true, retryEngine ?? engine), 1500);
    return () => clearTimeout(timer);
  }, [active, nextTry, switchSource, retryEngine, engine]);

  // ---------- resume ----------
  const [resumeAt, setResumeAt] = useState<number | null>(null);

  useEffect(() => {
    if (!active || effectiveStatus !== 'readyToPlay' || resumeChecked.current || !key || (type === 'serie' && !ctx.episode)) return;
    resumeChecked.current = true;
    const saved = getProgress(key);
    if (!canResume(saved)) return;
    if (getSettings().autoResume) {
      seekTo(saved!.position);
      toast(`ادامه از ${faClock(saved!.position)}`, 'history');
    } else {
      setResumeAt(saved!.position);
    }
  }, [active, effectiveStatus, key, seekTo, type, ctx.episode]);
  useEffect(() => {
    // Longer on TV: the remote has to reach the buttons first.
    if (resumeAt === null) return;
    const timer = setTimeout(() => setResumeAt(null), isTV ? 15000 : 9000);
    return () => clearTimeout(timer);
  }, [resumeAt, isTV]);

  // ---------- progress saving ----------
  const lastSaved = useRef(0);
  const save = useCallback(() => {
    if (!key || !started.current || !ctx.poster || !player.duration || player.status === 'error') return;
    if ((position.current > 0 && !player.currentTime) || (type === 'serie' && !ctx.episode)) return;
    saveProgress({
      poster: snapshot(ctx.poster),
      episode: ctx.episode
        ? { seasonIndex: ctx.episode.seasonIndex, episodeIndex: ctx.episode.episodeIndex, episodeId: ctx.episode.episodeId, title: ctx.episode.title }
        : undefined,
      position: player.currentTime,
      duration: player.duration,
    });
  }, [key, ctx.poster, ctx.episode, player, type]);
  useEffect(() => {
    if (Math.abs(currentTime - lastSaved.current) >= 5) {
      lastSaved.current = currentTime;
      save();
    }
  }, [currentTime, save]);
  useEffect(() => {
    if (!isPlaying) save();
  }, [isPlaying, save]);
  useEffect(() => () => save(), [save]);

  // ---------- end of video / next episode ----------
  const goNext = useCallback(() => {
    if (!ctx.next) return;
    const src = sourceFor(titleKey, ctx.next.sources);
    if (!src) {
      toast('برای قسمت بعد لینکی ثبت نشده', 'alert');
      return;
    }
    playInternal(src, ctx.next.ctx, true);
  }, [ctx.next, titleKey]);
  useEventListener(player, 'playToEnd', () => {
    // An empty player reports the end at once: "continue watching" opens the player before its URL is
    // resolved, and the end screen then covered the film, its controls and the resume prompt (#86).
    if (!uri || !started.current || !player.duration) return;
    save();
    setEnded(true);
    if (ctx.next && autoplayNext) setCountdown(5);
  });
  useEffect(() => {
    if (countdown === null) return;
    if (countdown <= 0) {
      setCountdown(null);
      goNext();
      return;
    }
    const t = setTimeout(() => setCountdown((c) => (c === null ? null : c - 1)), 1000);
    return () => clearTimeout(t);
  }, [countdown, goNext]);

  // ---------- fullscreen & orientation ----------
  useEffect(() => {
    if (Platform.OS === 'web' || isTV) return;
    (full ? ScreenOrientation.lockAsync(ScreenOrientation.OrientationLock.LANDSCAPE) : ScreenOrientation.unlockAsync()).catch(() => {});
  }, [full, isTV]);
  useEffect(
    () => () => {
      if (Platform.OS !== 'web') ScreenOrientation.unlockAsync().catch(() => {});
    },
    [],
  );
  const toggleFull = () => {
    if (Platform.OS === 'web' && typeof document !== 'undefined') {
      if (document.fullscreenElement) return void document.exitFullscreen().catch(() => {});
      if (enterFullscreen(document.documentElement, getVideo())) return;
      toast('این مرورگر حالت تمام‌صفحه ندارد', 'alert');
      return;
    }
    setFull((f) => !f);
  };

  // ---------- keyboard (web) ----------
  useEffect(() => {
    if (Platform.OS !== 'web' || typeof window === 'undefined') return;
    const onKey = (ev: KeyboardEvent) => {
      if ((ev.target as HTMLElement)?.tagName === 'INPUT') return;
      // Alt+← is "back" in the desktop app (useBackShortcuts), not a seek.
      if (ev.altKey || ev.ctrlKey || ev.metaKey) return;
      const k = ev.key.toLowerCase();
      if (k === 'escape' && menu) { setMenu(null); ev.preventDefault(); return; }
      if (k === ' ' && (ev.target as HTMLElement)?.closest?.('[role="button"],[role="menuitem"]')) return;
      if (k === ' ' || k === 'k') toggle();
      else if (k === 'arrowright' || k === 'l') seekBy(skip);
      else if (k === 'arrowleft' || k === 'j') seekBy(-skip);
      else if (k === 'arrowup') player.volume = Math.min(1, player.volume + 0.1);
      else if (k === 'arrowdown') player.volume = Math.max(0, player.volume - 0.1);
      else if (k === 'm') player.muted = !player.muted;
      else if (k === 'f') toggleFull();
      else if (k === 'n' && ctx.next) goNext();
      else if (k === 'escape' && !document.fullscreenElement) goBack();
      else return;
      ev.preventDefault();
      poke();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }); // re-bind each render so handlers see current state

  // ---------- mouse (web, desktop) ----------
  const [mouse] = useState(() => new MouseWake());
  const shownByMouse = useRef(0);
  useEffect(() => {
    if (Platform.OS !== 'web' || isTV || typeof window === 'undefined') return;
    const onMove = (ev: PointerEvent) => {
      if (!mouse.moved(ev.pointerType, ev.clientX, ev.clientY, Date.now())) return;
      if (!visible) shownByMouse.current = Date.now();
      poke();
    };
    window.addEventListener('pointermove', onMove);
    return () => window.removeEventListener('pointermove', onMove);
  }, [isTV, mouse, poke, visible]);

  // ---------- remote control (Android TV) ----------
  // With the controls hidden the D-pad drives playback directly; with them shown it moves focus
  // and every key press just keeps them on screen.
  //
  // Left/right seek in two cases: the overlay is hidden (it then opens with the seek bar focused, so
  // the next presses keep seeking instead of moving focus), or the seek bar has focus (it keeps
  // left/right to itself through nextFocusLeft/Right). Media controls stay left-to-right.
  useRemote((k) => {
    if (!isTV) return;
    // Play/pause keys are handled by Android's media session (expo-video registers one); acting on
    // them here as well toggled twice, i.e. not at all. Pausing still shows the controls through the
    // `isPlaying` effect.
    if (decoder && resumeAt === null) {
      if (k === 'playPause') toggle();
      if (k === 'play') player.play();
      if (k === 'pause') player.pause();
    }
    if (k === 'playPause' || k === 'play' || k === 'pause') return;
    // The resume prompt has the focus: its buttons take the keys, not playback.
    if (resumeAt !== null) return;
    if (k === 'rewind') seekBy(-skip * 2);
    else if (k === 'fastForward') seekBy(skip * 2);
    else if (!visible && !menu && !ended) {
      if (k === 'left' || k === 'right') {
        seekBy(k === 'right' ? skip : -skip);
        setEntry('seek');
      } else if (k === 'select') {
        toggle();
        setEntry('play');
      } else if (k === 'up' || k === 'down' || k === 'menu') setEntry('play');
      else return;
    } else if (visible && seekFocused && !menu && (k === 'left' || k === 'right')) seekBy(k === 'right' ? skip : -skip);
    else if (k !== 'left' && k !== 'right' && k !== 'up' && k !== 'down' && k !== 'select' && k !== 'menu') return;
    poke();
  });
  useEffect(() => {
    // A screen opened over the player has its own Back.
    if (Platform.OS !== 'android' || !focused) return;
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      const step = backStep({ menu: !!menu, controls: visible && !screenReader, playing: isPlaying, ended, isTV });
      if (step === 'close-menu') setMenu(null);
      else if (step === 'hide-controls') setVisible(false);
      return step !== null;
    });
    return () => sub.remove();
  }, [focused, isTV, menu, visible, isPlaying, ended, screenReader]);

  // ---------- double-tap to seek (touch) ----------
  const lastTap = useRef<{ t: number; side: 'l' | 'r' } | null>(null);
  const [flash, setFlash] = useState<'l' | 'r' | null>(null);
  const onSurfacePress = (side: 'l' | 'r') => {
    const now = Date.now();
    if (lastTap.current && now - lastTap.current.t < 280 && lastTap.current.side === side) {
      lastTap.current = null;
      seekBy(side === 'r' ? skip : -skip);
      setFlash(side);
      setTimeout(() => setFlash(null), 450);
      return;
    }
    lastTap.current = { t: now, side };
    setTimeout(() => {
      if (lastTap.current && lastTap.current.t === now) {
        lastTap.current = null;
        if (menu) setMenu(null);
        else if (visible && isPlaying && !screenReader && !isRevealClick(shownByMouse.current, now)) setVisible(false);
        else poke();
      }
    }, 290);
  };

  const resolving = !current && ctx.lookup === 'loading';
  if (!current && ctx.lookup === 'failed') {
    return (
      <View style={{ flex: 1, backgroundColor: colors.bg, alignItems: 'center', justifyContent: 'center', gap: 8 }}>
        <ErrorState error={ctx.error} onRetry={ctx.retry} />
        <Button label="بازگشت" variant="surface" onPress={goBack} />
      </View>
    );
  }
  if (!current && ctx.lookup === 'missing') {
    return sIdx !== undefined ? (
      <NotFound title="این قسمت پیدا نشد" body="شاید فهرست قسمت‌ها عوض شده باشد. از صفحه‌ی سریال انتخابش کنید." />
    ) : (
      <NotFound title="لینک پخش نامعتبر است" body="دوباره از صفحه‌ی فیلم امتحان کنید." />
    );
  }

  /** The container is the likely reason a failure happened here (MKV on iOS): say so on the error screen. */
  const containerRisk = !only && !!current && likelyUnsupportedOn(current, appPlatform());
  const big = isTV || isWide;
  const side = Math.max(insets.left, insets.right, gutter);
  const compact = width - 2 * side < (isTV ? 690 : 565);
  const short = screenH - insets.top - insets.bottom < 440;
  const dial = short ? 60 : isTV ? 98 : big ? 86 : 72;
  const waiting = effectiveStatus === 'loading' || effectiveStatus === 'idle' || resolving || checkingHttps;
  const toolSize = isTV ? 56 : 44;
  /** The mouse pointer leaves the film together with the controls. */
  const cursor = Platform.OS === 'web' && !visible ? ({ cursor: 'none' } as unknown as ViewStyle) : null;
  const menuTitles = { more: 'گزینه‌های پخش', quality: 'کیفیت تصویر', subtitles: 'زیرنویس', speed: 'سرعت پخش', subStyle: 'ظاهر زیرنویس' };
  const top = Math.max(insets.top, isTV ? 32 : big ? 24 : short ? 6 : 14);
  const bottom = Math.max(insets.bottom, isTV ? 36 : big ? 24 : short ? 6 : 14);

  return (
    <View style={{ flex: 1, minHeight: 0, overflow: 'hidden', backgroundColor: '#000' }}>
      <StatusBar hidden={full} style="light" />
      <View style={{ position: 'absolute', top: 0, left: 0, bottom: 0, right: 0, overflow: 'hidden' }}>
      {decoder && current && uri ? (
        <EngineSurface player={decoder} url={current.url} fit={fit} hls={hls}
          startPaused={!active || attempt?.playing === false} startTime={attempt?.position} muted={attempt?.muted}
          // The overlay applies the offset to the cues it draws; tracks inside the file are drawn by the engine.
          subtitleDelayMs={subs.cues.length ? 0 : subs.offsetMs} />
      ) : (
        <VideoView ref={videoViewRef} player={system} playsInline style={{ width: '100%', height: '100%' }} contentFit={fit} nativeControls={false}
          allowsPictureInPicture={!isTV} startsPictureInPictureAutomatically={!isTV} />
      )}

      </View>

      {/* Subtitles sit above the video and below the controls, and never take a tap. */}
      {subs.cues.length ? (
        <SubtitleOverlay
          cues={subs.cues}
          time={currentTime}
          offsetMs={subs.offsetMs}
          style={{ size: subtitleStyle, background: subtitleBackground }}
          bottomInset={bottom + 96 + liftPx(subtitleLift, screenH)}
          scale={isTV ? 1.35 : 1}
          playing={isPlaying}
          rate={playbackRate}
        />
      ) : null}

      {/* Browsers do not report a screen reader, so there the hidden controls leave this way back to them. */}
      {Platform.OS === 'web' && !isTV && !visible ? (
        <Pressable accessibilityRole="button" accessibilityLabel="نمایش دکمه‌های پخش" onPress={poke} onFocus={poke}
          style={{ position: 'absolute', top: 0, left: 0, width: 1, height: 1, overflow: 'hidden' }} />
      ) : null}

      {/* Tap surface: halves for double-tap seek */}
      <View style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, flexDirection: 'row', direction: 'ltr' }}>
        <Pressable accessible={false} focusable={false} style={[{ flex: 1 }, cursor]} onPress={() => onSurfacePress('l')} />
        <Pressable accessible={false} focusable={false} style={[{ flex: 1 }, cursor]} onPress={() => onSurfacePress('r')} />
      </View>

      {flash ? (
        <View pointerEvents="none" style={{ position: 'absolute', top: 0, bottom: 0, [flash === 'r' ? 'right' : 'left']: 0, width: '35%', alignItems: 'center', justifyContent: 'center', backgroundColor: 'rgba(255,255,255,0.08)' }}>
          <Icon name={flash === 'r' ? 'forward' : 'rewind'} size={34} color="#F4F1EA" />
          <Text size={13} weight={700} color="#F4F1EA">
            {faNum(skip)} ثانیه
          </Text>
        </View>
      ) : null}

      {(waiting && !visible && !blocked) || checkingHttps || nextTry ? (
        <View pointerEvents="none" style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, alignItems: 'center', justifyContent: 'center' }}>
          <ActivityIndicator size="large" color={colors.accent} />
          {nextTry ? <Text color="#fff">{retryEngine ? 'در حال پخش با ' + engineLabel[retryEngine] : nextTry.url === current?.url ? 'تلاش دوباره برای اتصال…' : 'تغییر کیفیت به ' + shortQuality(nextTry.quality)}</Text> : null}
        </View>
      ) : null}

      {/*
        Android TV: a key press travels down the view tree only along the focused view. With the
        controls hidden nothing was focused, so no remote key reached the app (#53): this invisible view
        holds focus meanwhile, and the remote handler above does the rest. It has no onPress, so select
        is handled once, by the remote handler.
      */}
      {isTV && !visible && !menu && resumeAt === null ? (
        <View
          focusable
          accessible={false}
          // A TV mouse click must reach the tap surface below (it brings the controls back); focus and
          // remote keys do not depend on touch handling.
          pointerEvents="none"
          {...({ hasTVPreferredFocus: true } as object)}
          style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0 }}
        />
      ) : null}

      {/* Overlay controls */}
      {visible && !menu && effectiveStatus !== 'error' && !ended && !blocked ? (
        <View pointerEvents="box-none" style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, justifyContent: 'space-between' }}>
          <LinearGradient pointerEvents="box-none" colors={['rgba(5,7,12,0.96)', 'rgba(5,7,12,0.54)', 'transparent']}
            style={{ paddingTop: top, paddingHorizontal: side, paddingBottom: short ? 8 : big ? 64 : 32, flexDirection: 'row', alignItems: 'center', gap: big ? 18 : 10 }}>
            {!isTV ? <CtrlButton icon="back" label="بستن پخش" onPress={goBack} size={44} iconSize={22} filled /> : null}
            <View style={{ flex: 1, minWidth: 0 }}>
              <Text size={isTV ? 27 : big ? 23 : 16} line={1.35} weight={800} color="#FFFFFF" numberOfLines={1}>
                {title || 'ویسپار'}
              </Text>
              {ctx.subtitle ? <Text size={isTV ? 17 : 13} color="#D1D4DF" numberOfLines={1}>{ctx.subtitle}</Text> : null}
            </View>
            {otherEngine && current && !compact ? (
              <PillButton label={'تغییر موتور به ' + engineLabel[otherEngine]} text={engineLabel[engine]} icon="settings" tv={isTV} active={!!decoder} onPress={switchEngine} />
            ) : null}
            <CtrlButton icon="more" label="گزینه‌های بیشتر" onPress={() => setMenu('more')} size={toolSize} iconSize={isTV ? 28 : 23} filled />
          </LinearGradient>

          {/* Keep transport centered independently of title and timeline heights. */}
          <View pointerEvents="box-none" style={{ position: 'absolute', top: '50%', marginTop: -dial / 2 - (short ? 15 : 0), left: 0, right: 0,
            flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: isTV ? 60 : big ? 46 : 26, direction: 'ltr' }}>
            <CtrlButton icon="rewind" label={faNum(skip) + ' ثانیه عقب'} onPress={() => seekBy(-skip)} size={isTV ? 72 : big ? 60 : 48} iconSize={big ? 32 : 25} filled />
            <Focusable
              onPress={() => { toggle(); poke(); }}
              accessibilityRole="button"
              accessibilityLabel={isPlaying ? 'توقف' : 'پخش'}
              hasTVPreferredFocus={isTV && entry === 'play' && resumeAt === null}
              ringRadius={dial / 2} grow={isTV}
              style={{ width: dial, height: dial, borderRadius: dial / 2, alignItems: 'center', justifyContent: 'center',
                backgroundColor: waiting ? '#181A21' : colors.accent, borderWidth: 2, borderColor: 'rgba(255,255,255,0.32)' }}
            >
              {waiting ? <ActivityIndicator size="large" color={colors.accent} /> : <Icon name={isPlaying ? 'pause' : 'play'} size={Math.round(dial * 0.43)} color={colors.onAccent} />}
            </Focusable>
            <CtrlButton icon="forward" label={faNum(skip) + ' ثانیه جلو'} onPress={() => seekBy(skip)} size={isTV ? 72 : big ? 60 : 48} iconSize={big ? 32 : 25} filled />
          </View>

          <LinearGradient pointerEvents="box-none" colors={['transparent', 'rgba(6,8,14,0.72)', 'rgba(6,8,14,0.98)']}
            style={{ paddingTop: short ? 8 : big ? 64 : 36, paddingBottom: bottom, paddingHorizontal: side, gap: short ? 3 : big ? 16 : 10 }}>
            <SeekBar
              position={currentTime}
              duration={duration}
              buffered={player.bufferedPosition}
              accent={colors.accent}
              onSeek={seekTo}
              onScrubbing={setScrubbing}
              tv={isTV}
              preferredFocus={isTV && entry === 'seek'}
              onFocusChange={setSeekFocused}
              onSelect={() => {
                toggle();
                poke();
              }}
            />
            <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: compact ? 2 : 10, direction: 'ltr' }}>
              <CtrlButton icon={muted ? 'mute' : 'volume'} label={muted ? 'صدا روشن' : 'بی‌صدا'} onPress={() => (player.muted = !player.muted)} size={toolSize} iconSize={isTV ? 28 : 23} />
              {ctx.next ? <CtrlButton icon="next" label="قسمت بعد" onPress={goNext} size={toolSize} iconSize={isTV ? 28 : 23} /> : null}
              {!compact ? <View style={{ flex: 1 }} /> : null}
              <PillButton icon="gauge" text={faNum(playbackRate + '×')} label="سرعت پخش" compact={compact} tv={isTV} active={playbackRate !== 1} onPress={() => setMenu('speed')} />
              {current ? <PillButton icon="layers" text={shortQuality(current.quality).slice(0, 10) || (hls ? 'خودکار' : 'کیفیت')} label="کیفیت" compact={compact} tv={isTV} onPress={() => setMenu('quality')} /> : null}
              <PillButton icon="subtitles" text={'زیرنویس · ' + subtitleLabel} label="زیرنویس" compact={compact} tv={isTV} active={!!subs.activeTrack || !!subs.cues.length} onPress={() => setMenu('subtitles')} />
              {!isTV ? <CtrlButton icon={full ? 'fullscreenExit' : 'fullscreen'} label={full ? 'خروج از تمام‌صفحه' : 'تمام‌صفحه'} onPress={toggleFull} size={44} iconSize={23} /> : null}
            </View>
          </LinearGradient>
        </View>
      ) : null}

      {/* Menus */}
      {menu ? (
        <View style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0, justifyContent: 'flex-end', backgroundColor: 'rgba(0,0,0,0.48)' }}>
          <Pressable onPress={() => setMenu(null)} accessible={false} focusable={false} style={{ position: 'absolute', top: 0, bottom: 0, left: 0, right: 0 }} />
          <View accessibilityViewIsModal style={{
            marginBottom: bottom, marginHorizontal: side, alignSelf: compact ? 'center' : 'flex-start',
            width: Math.min(isTV ? 460 : 380, width - side * 2), maxHeight: Math.min(isTV ? 600 : 510, screenH - top - bottom),
            borderRadius: 22, backgroundColor: '#14161E', borderWidth: 1, borderColor: 'rgba(255,255,255,0.16)', padding: 10,
          }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: 8, paddingBottom: 8, borderBottomWidth: 1, borderColor: '#30323B' }}>
              <View style={{ width: 4, height: 20, borderRadius: 2, backgroundColor: colors.accent }} />
              <Text size={isTV ? 22 : 17} weight={800} color="#fff" style={{ flex: 1 }}>{menuTitles[menu]}</Text>
              <CtrlButton icon="close" label="بستن منو" onPress={() => setMenu(null)} size={44} iconSize={20} />
            </View>
          <ScrollView style={{ flexShrink: 1 }} contentContainerStyle={{ paddingVertical: 6 }}>
            {menu === 'speed'
              ? SPEEDS.map((r) => (
                  <MenuRow
                    key={r}
                    label={r === 1 ? 'عادی' : faNum(`${r}x`)}
                    selected={Math.abs(playbackRate - r) < 0.01}
                    preferred={isTV && Math.abs(playbackRate - r) < 0.01}
                    onPress={() => {
                      player.playbackRate = r;
                      if (type === 'serie') rememberPlayback(titleKey, { rate: r });
                      setMenu(null);
                    }}
                  />
                ))
              : menu === 'subtitles'
                ? [
                    <MenuRow
                      key="off"
                      label="خاموش"
                      selected={!subs.cues.length && !subs.activeTrack}
                      preferred={isTV && !subs.tracks.some((t) => subs.activeTrack === t.id)}
                      onPress={() => {
                        subs.selectTrack(null);
                        subs.setSidecarOff();
                        setMenu(null);
                      }}
                    />,
                    ...subs.tracks.map((t) => (
                      <MenuRow
                        key={`track-${t.id}`}
                        label={t.label || t.language}
                        sub={current && subtitleHint(current) === 'hard' ? 'زیرنویس داخل تصویر' : 'زیرنویس داخلی فایل'}
                        selected={subs.activeTrack === t.id}
                        preferred={isTV && subs.activeTrack === t.id}
                        onPress={() => {
                          subs.selectTrack({ id: t.id, language: t.language });
                          setMenu(null);
                        }}
                      />
                    )),
                    subs.status === 'disabled' && current && subtitleHint(current) !== 'hard' ? (
                      <MenuRow key="turn-on" label="روشن کردن زیرنویس" sub="دوباره دنبال فایل زیرنویس می‌گردد" onPress={() => { subs.turnOn(); setMenu(null); }} />
                    ) : null,
                    subs.tracks.length || subs.cues.length || subs.status === 'disabled' ? null : subs.status === 'idle' || subs.status === 'loading' ? (
                      <MenuRow key="searching" label="در حال پیدا کردن زیرنویس…" sub="زیرنویس داخل فایل یا کنار آن" onPress={() => setMenu(null)} />
                    ) : (
                      <MenuRow key="none" label="زیرنویسی پیدا نشد" sub="لینک فایل ‎.srt یا ‎.vtt را کپی کنید و «چسباندن لینک زیرنویس» را بزنید" onPress={() => setMenu(null)} />
                    ),
                    <MenuRow
                      key="paste"
                      label="چسباندن لینک زیرنویس"
                      sub="لینک ‎.srt یا ‎.vtt از کلیپ‌بورد"
                      onPress={async () => {
                        setMenu(null);
                        let text = '';
                        try {
                          text = await Clipboard.getStringAsync();
                        } catch {
                          return toast('دسترسی به کلیپ‌بورد داده نشد', 'alert');
                        }
                        const link = subtitleLinkFrom(text);
                        if (!link) return toast('در کلیپ‌بورد لینک زیرنویس پیدا نشد', 'alert');
                        toast('در حال بارگذاری زیرنویس…', 'subtitles');
                        const ok = await subs.loadFromUrl(link);
                        toast(ok ? 'زیرنویس اضافه شد' : 'این لینک زیرنویس قابل خواندن نبود', ok ? 'check' : 'alert');
                      }}
                    />,
                    <MenuRow
                      key="offset-down"
                      label="زیرنویس زودتر · ۰٫۵ ثانیه"
                      sub={`فاصله‌ی فعلی: ${faNum((subs.offsetMs / 1000).toFixed(1))} ثانیه`}
                      onPress={() => subs.setOffset(subs.offsetMs - 500)}
                    />,
                    <MenuRow key="offset-up" label="زیرنویس دیرتر · ۰٫۵ ثانیه" onPress={() => subs.setOffset(subs.offsetMs + 500)} />,
                    // Same setting as «ارتفاع زیرنویس» in Settings; the menu stays open to see the effect.
                    <MenuRow
                      key="lift-up"
                      label="زیرنویس بالاتر"
                      sub={`ارتفاع فعلی: ${liftLabel(subtitleLift)}`}
                      onPress={() => setSetting('subtitleLift', stepLift(subtitleLift, 1))}
                    />,
                    <MenuRow key="lift-down" label="زیرنویس پایین‌تر" onPress={() => setSetting('subtitleLift', stepLift(subtitleLift, -1))} />,
                    // Changed here, inside the player: going to Settings left the video playing behind it
                    // with no way back to it.
                    <MenuRow
                      key="style"
                      label="ظاهر زیرنویس"
                      sub={`${SUB_SIZES.find(([v]) => v === subtitleStyle)?.[1]} · ${SUB_BACKGROUNDS.find(([v]) => v === subtitleBackground)?.[1]} · ارتفاع ${liftLabel(subtitleLift)}`}
                      onPress={() => setMenu('subStyle')}
                    />,
                  ].filter(Boolean)
              : menu === 'subStyle'
                ? [
                    <MenuRow key="back" label="بازگشت به زیرنویس" onPress={() => setMenu('subtitles')} />,
                    <MenuHeading key="h-size" text="اندازه" />,
                    ...SUB_SIZES.map(([v, label]) => (
                      <MenuRow key={`size-${v}`} label={label} selected={subtitleStyle === v} preferred={isTV && subtitleStyle === v} onPress={() => setSetting('subtitleSize', v)} />
                    )),
                    <MenuHeading key="h-bg" text="پس‌زمینه" />,
                    ...SUB_BACKGROUNDS.map(([v, label]) => (
                      <MenuRow key={`bg-${v}`} label={label} selected={subtitleBackground === v} onPress={() => setSetting('subtitleBackground', v)} />
                    )),
                    <MenuHeading key="h-lift" text="ارتفاع" />,
                    ...SUBTITLE_LIFTS.map((v) => (
                      <MenuRow key={`lift-${v}`} label={liftLabel(v)} selected={subtitleLift === v} onPress={() => setSetting('subtitleLift', v)} />
                    )),
                  ]
                : menu === 'quality'
                ? sources.map((s) => (
                    <MenuRow
                      key={s.url}
                      label={s.quality || qualityLabel(s.quality)}
                      sub={[qualityLabel(s.quality), s.type.toUpperCase(), isStreamOnly(s) ? 'پخش آنلاین' : null].filter(Boolean).join(' · ')}
                      selected={current?.url === s.url}
                      preferred={isTV && current?.url === s.url}
                      onPress={() => {
                        // Only this choice counts: the player may also step down by itself after a failure.
                        if (type === 'serie') rememberQuality(titleKey, s);
                        if (current?.url === s.url) setMenu(null);
                        else switchSource(s);
                      }}
                    />
                  ))
                : (
                    <>
                      <MenuRow
                        preferred={isTV}
                        label={`نمای تصویر: ${FIT_LABEL[fit]}`}
                        sub="جا شدن، پر کردن صفحه یا کشیدن"
                        onPress={() => setFit(FIT_NEXT[fit])}
                      />
                      {otherEngine && current ? (
                        <MenuRow label={'پخش با ' + engineLabel[otherEngine]} sub={'موتور فعلی · ' + engineLabel[engine]} onPress={switchEngine} />
                      ) : null}
                      {(decoder || Platform.OS !== 'web') && availableAudioTracks.length > 1 ? (
                        <>
                          <MenuHeading text="زبان صدا" />
                          {availableAudioTracks.map((track, index) => {
                            const identity = audioIdentity(track, index);
                            return (
                              <MenuRow
                                key={identity}
                                label={track.label || track.language || faNum(index + 1)}
                                sub={track.language}
                                selected={!!audioTrack && audioIdentity(audioTrack, index) === identity}
                                onPress={() => {
                                  const live = player.availableAudioTracks.find((candidate, i) => audioIdentity(candidate, i) === identity);
                                  if (!live) return;
                                  audioSettled.current = true;
                                  player.audioTrack = live;
                                  rememberPlayback(titleKey, { audio: describeAudio(live) });
                                  setMenu(null);
                                }}
                              />
                            );
                          })}
                        </>
                      ) : null}
                      <MenuRow
                        label="پخش با پلیر دیگر"
                        sub="VLC، MX Player و…"
                        onPress={() => {
                          setMenu(null);
                          player.pause();
                          if (current) openExternalSheet({ kind: 'player', url: current.url, title });
                        }}
                      />
                      {current && !isStreamOnly(current) && !isTV ? (
                        <MenuRow
                          label="دانلود این کیفیت"
                          sub="با دانلودر دلخواه"
                          onPress={() => {
                            setMenu(null);
                            download(current, title, { forceChooser: true });
                          }}
                        />
                      ) : null}
                      {current ? (
                        <MenuRow
                          label="کپی لینک"
                          onPress={() => {
                            setMenu(null);
                            copyLink(current.url);
                          }}
                        />
                      ) : null}
                    </>
                  )}
          </ScrollView>
          </View>
        </View>
      ) : null}

      {/* Resume prompt */}
      {resumeAt !== null ? (
        <View
          style={{
            position: 'absolute',
            top: top + 64,
            alignSelf: 'center',
            flexDirection: 'row',
            alignItems: 'center',
            gap: 10,
            padding: 10,
            paddingHorizontal: 14,
            borderRadius: 18,
            backgroundColor: 'rgba(17,17,24,0.95)',
            borderWidth: 1,
            borderColor: 'rgba(255,255,255,0.1)',
          }}
        >
          <Icon name="history" size={20} color={colors.accent} />
          <Text size={13} weight={600} color="#F4F1EA">
            از {faClock(resumeAt)} ادامه بدهم؟
          </Text>
          <Button
            label="ادامه"
            onPress={() => {
              seekTo(resumeAt);
              setResumeAt(null);
            }}
            hasTVPreferredFocus={isTV}
          />
          <Button label="از اول" variant="onImage" onPress={() => setResumeAt(null)} />
        </View>
      ) : null}

      {/* HTTPS page + plain-HTTP media: the browser refuses to load it, so explain and offer the way out */}
      {blocked && !checkingHttps && current ? (
        <View style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, alignItems: 'center', justifyContent: 'center', gap: 14, padding: 24, backgroundColor: '#000' }}>
          <Icon name="alert" size={36} color="#F4F1EA" />
          <Text size={17} weight={800} color="#F4F1EA" align="center">
            مرورگر اجازه‌ی پخش این فایل را نمی‌دهد
          </Text>
          <Text size={13} color="#C9C5D3" align="center" style={{ maxWidth: 520 }}>
            فایل‌ها روی سرور بدون HTTPS هستند و مرورگر آن‌ها را در صفحه‌ی امن مسدود می‌کند. با پلیر دیگر مثل VLC پخش کنید، یا برنامه‌ی اندروید و دسکتاپ ویسپار را نصب کنید که همین فایل را مستقیم پخش می‌کنند.
          </Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center', gap: 10 }}>
            <Button label="پخش با VLC و پلیرهای دیگر" icon="external" onPress={() => openExternalSheet({ kind: 'player', url: current.url, title })} />
            <Button label="باز کردن در تب مرورگر" icon="play" variant="onImage" onPress={() => void Linking.openURL(current.url)} />
            <Button label="کپی لینک" icon="link" variant="onImage" onPress={() => copyLink(current.url)} />
            {!isStreamOnly(current) ? <Button label="دانلود" icon="download" variant="onImage" onPress={() => download(current, title, { forceChooser: true })} /> : null}
            <Button label="بازگشت" variant="onImage" onPress={goBack} />
          </View>
        </View>
      ) : null}

      {/* Error */}
      {effectiveStatus === 'error' && current && !blocked && !nextTry ? (
        <ScrollView style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, backgroundColor: '#090B10' }}
          contentContainerStyle={{ flexGrow: 1, alignItems: 'center', justifyContent: 'center', gap: 14, paddingHorizontal: side, paddingTop: top, paddingBottom: bottom }}>
          <Icon name="alert" size={36} color="#F4F1EA" />
          {(() => {
            const hint = only
              ? explainPlaybackError(effectiveError?.message)
              : decoder
              ? { title: 'پخش با ' + engineLabel[engine] + ' ممکن نشد', body: 'دسترسی به موتور پخش یا فایل را بررسی کنید، یا به پلیر داخلی برگردید.' }
              : containerRisk
              ? {
                  title: `پلیر داخلی این فایل ${containerLabel(containerOf(current!))} را پخش نکرد`,
                  body: 'پلیر آیفون و آیپد بعضی فایل‌های MKV را نمی‌شناسد. همین فایل را با VLC، Infuse یا nPlayer باز کنید، یا کیفیت دیگری را امتحان کنید.',
                }
              : explainPlaybackError(effectiveError?.message);
            return (
              <>
                <Text size={17} weight={800} color="#F4F1EA" align="center">
                  {hint.title}
                </Text>
                <Text size={13} color="#C9C5D3" align="center" style={{ maxWidth: 560 }}>
                  {hint.body}
                </Text>
              </>
            );
          })()}
          <Text size={11} color="#8E8A9E" align="center" style={{ maxWidth: 640, writingDirection: 'ltr' }} numberOfLines={7} selectable>
            {report}
          </Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center', gap: 10 }}>
            {containerRisk && current ? (
              <Button label="پخش با پلیر دیگر" icon="external" onPress={() => openExternalSheet({ kind: 'player', url: current.url, title })} hasTVPreferredFocus={isTV} />
            ) : null}
            {otherEngine ? <Button label={'پخش با ' + engineLabel[otherEngine]} onPress={switchEngine} /> : null}
            <Button label="تلاش دوباره برای پخش" onPress={() => switchSource(current)} hasTVPreferredFocus={isTV && !containerRisk} />
            {alternatives(current, sources, [])
              .slice(0, 1)
              .map((s) => (
                <Button key={s.url} label={`امتحان با ${s.quality}`} onPress={() => switchSource(s)} />
              ))}
            {current && !containerRisk ? <Button label="پخش با پلیر دیگر" variant="onImage" icon="external" onPress={() => openExternalSheet({ kind: 'player', url: current.url, title })} /> : null}
            <Button
              label="کپی جزئیات خطا"
              variant="onImage"
              icon="link"
              onPress={() => {
                void Clipboard.setStringAsync(report).then(
                  () => toast('جزئیات خطا کپی شد', 'check'),
                  () => toast('کپی جزئیات ممکن نشد', 'alert'),
                );
              }}
            />
            <Button label="بازگشت" variant="onImage" onPress={goBack} />
          </View>
        </ScrollView>
      ) : null}

      {/* End / next episode */}
      {ended ? (
        <View style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, alignItems: 'center', justifyContent: 'center', gap: 14, padding: 24, backgroundColor: 'rgba(0,0,0,0.75)' }}>
          {ctx.next ? (
            <>
              <Text size={13} color="#C9C5D3">
                قسمت بعد
              </Text>
              <Text size={18} weight={800} color="#F4F1EA" align="center">
                {ctx.next.label}
              </Text>
              <View style={{ flexDirection: 'row', gap: 10 }}>
                <Button label={countdown !== null ? `پخش در ${faNum(countdown)}` : 'پخش قسمت بعد'} icon="next" onPress={goNext} hasTVPreferredFocus={isTV} />
                <Button label={countdown !== null ? 'لغو' : 'بازگشت'} variant="onImage" onPress={() => (countdown !== null ? setCountdown(null) : goBack())} />
              </View>
            </>
          ) : (
            <>
              <Text size={18} weight={800} color="#F4F1EA">
                پایان
              </Text>
              <View style={{ flexDirection: 'row', gap: 10 }}>
                <Button
                  label="پخش دوباره"
                  icon="rewind"
                  onPress={toggle}
                  hasTVPreferredFocus={isTV}
                />
                <Button label="بازگشت" variant="onImage" onPress={goBack} />
              </View>
            </>
          )}
        </View>
      ) : null}
    </View>
  );
}
