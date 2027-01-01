# Changelog

All notable changes to Vispar. The format follows [Keep a Changelog](https://keepachangelog.com/), and the project uses semantic versioning.

## [Unreleased]

## [2.9.0] - 2027-01-01

### Added

- **Android: a small window.** A film goes on over other apps when you leave Vispar, and so do its next episodes. The menu of the player opens it too ([#292](https://github.com/TssHack/vispar/issues/292)).
- **Android: the buttons of headphones, watches and cars** play, pause, jump and go to the next episode.
- **Android: a sleep timer** in the menu of the player, for 15 to 90 minutes or the end of the episode.

### Fixed

- **Android: the server is found again by itself** after the network changes or a VPN is turned on or off. The app could go on saying that the server is out of reach until it was opened again.
- **Android: a faster start on shaky networks.** When a connection does not come about within three seconds, another one is tried beside it instead of waiting for half a minute ([#294](https://github.com/TssHack/vispar/issues/294)).

## [2.8.0] - 2026-12-24

### Changed

- **Android has a new app, written in Kotlin** ([docs/android-native.md](docs/android-native.md)). It looks and works like the one before, installs over it and keeps the library, and its file is about 3 MB instead of 100. One file is for phones, tablets and TVs.
- **Android plays films with the decoders of the device.** A film whose sound the device does not know offers another quality or another player.

### Added

- **Android: notifications also come while the app is closed** ([#280](https://github.com/TssHack/vispar/issues/280)): new episodes of your series, messages, and new versions. They show themselves on the screen, and the app asks once whether it may send them.
- **Android: after a crash the app says so** and offers its details to copy, and a damaged store no longer ends the saving for good ([#282](https://github.com/TssHack/vispar/issues/282)).
- **Messages and updates straight from our server** ([#261](https://github.com/TssHack/vispar/issues/261)). An important message shows on the home page and can come as a notification (Settings has a switch), and a new version is announced even where GitHub does not open.
- **Search finds titles written another way**: other spacing, hyphens, punctuation or Arabic letters ([#258](https://github.com/TssHack/vispar/pull/258)).

### Fixed

- **A subtitle language chosen for a title stays chosen**, however its files write the language ([#286](https://github.com/TssHack/vispar/issues/286)).
- **Android: lists and search on slow connections** no longer wait behind pictures or behind searches for half a word ([#284](https://github.com/TssHack/vispar/issues/284)).

### Removed

- **The Yalda theme, greeting and snow**, now that Yalda is over. The start screen is as short as before.

## [2.7.1] - 2026-12-21

### Changed

- **Expo SDK 58.1 patch set and React Native 0.88.2** ([#241](https://github.com/TssHack/vispar/pull/241)).
- **The phone apps no longer ask for background audio** ([#250](https://github.com/TssHack/vispar/pull/250)). Playback already stopped when you leave the app.

### Fixed

- **iPhone and iPad: the clock and battery can be read in the light theme** while iOS is in dark mode, and stay light over the black player ([#246](https://github.com/TssHack/vispar/pull/246)).
- **Continue Watching opens the right episode** after the catalogue adds files to earlier episodes or seasons: a saved episode is found by its id, not by its old position ([#230](https://github.com/TssHack/vispar/pull/230)).
- **Restoring a backup brings newer watch positions** for titles that are already in the library, and its message counts only what is kept ([#220](https://github.com/TssHack/vispar/pull/220)).
- **New-episode alerts**: nothing is marked as seen while notifications are not allowed ([#224](https://github.com/TssHack/vispar/pull/224)), and overlapping checks announce an episode once ([#228](https://github.com/TssHack/vispar/pull/228)).
- **Player**: an automatic resume of an HLS title on Android waits until the stream has settled ([#238](https://github.com/TssHack/vispar/pull/238)), "subtitle earlier" and "subtitle later" are also applied to subtitles inside MP4 and HLS files ([#242](https://github.com/TssHack/vispar/pull/242)), and a track without a language no longer shows "und" ([#222](https://github.com/TssHack/vispar/pull/222)).
- **Easier to use by touch, remote and screen reader**: larger touch areas on phones ([#226](https://github.com/TssHack/vispar/pull/226), [#244](https://github.com/TssHack/vispar/pull/244)), a visible focus on the search fields ([#232](https://github.com/TssHack/vispar/pull/232)), readable accent text in the light theme ([#234](https://github.com/TssHack/vispar/pull/234)), and tabs that say which one is selected ([#236](https://github.com/TssHack/vispar/pull/236)).
- **Settings are centered on tablets held upright** ([#252](https://github.com/TssHack/vispar/pull/252)).

## [2.7.0] - 2026-12-21

### Added

- **A Yalda greeting on the start screen** ([#214](https://github.com/TssHack/vispar/pull/214)). Pomegranate seeds open around the mark, and a signed wish for the people of Iran rises line by line. Everything Yalda ends by itself at midnight at the start of 2 Dey in Tehran.
- **The next episode keeps the chosen quality** ([#205](https://github.com/TssHack/vispar/pull/205)).
- **New titles are looked for when you come back to the app** ([#183](https://github.com/TssHack/vispar/pull/183)).
- **Desktop: the controls appear when the mouse moves** ([#206](https://github.com/TssHack/vispar/pull/206)), and the app follows the system theme ([#170](https://github.com/TssHack/vispar/pull/170)).

### Changed

- **A simpler player** ([#216](https://github.com/TssHack/vispar/pull/216)). Fewer settings and buttons in the installed apps, and a plain message when a file cannot be played. Picture-in-picture on phones is no longer available.
- **Clearer messages** when a title, a page of a list, Continue Watching or a search cannot be loaded, with a retry where it helps ([#188](https://github.com/TssHack/vispar/pull/188), [#190](https://github.com/TssHack/vispar/pull/190), [#194](https://github.com/TssHack/vispar/pull/194), [#203](https://github.com/TssHack/vispar/pull/203)).

### Fixed

- **iPhone: "play with another player" no longer closes the app** ([#199](https://github.com/TssHack/vispar/pull/199)). The player turns the phone to landscape, and the sheets allowed portrait only.
- **iPhone: "share link" opens the share sheet again** ([#212](https://github.com/TssHack/vispar/pull/212)).
- **Your library is never saved over when it could not be read** ([#181](https://github.com/TssHack/vispar/pull/181)).
- **Connection checks**: one answering probe is enough, the catalogue is asked even when the probes are blocked, an offline list shows an error rather than "nothing found", and the connection banner has its own space ([#179](https://github.com/TssHack/vispar/pull/179), [#180](https://github.com/TssHack/vispar/pull/180), [#182](https://github.com/TssHack/vispar/pull/182), [#184](https://github.com/TssHack/vispar/pull/184)).
- **Player**: the screen may sleep while a film is paused or over, Back closes an open menu, a trailer no longer takes the film's position, and the controls stay reachable with a screen reader ([#200](https://github.com/TssHack/vispar/pull/200), [#201](https://github.com/TssHack/vispar/pull/201), [#202](https://github.com/TssHack/vispar/pull/202), [#204](https://github.com/TssHack/vispar/pull/204)).
- **Series, lists and search**: a missing saved season, genre links on series pages, repeated filters, endless retries and saved titles that are no longer new ([#189](https://github.com/TssHack/vispar/pull/189), [#191](https://github.com/TssHack/vispar/pull/191), [#192](https://github.com/TssHack/vispar/pull/192), [#193](https://github.com/TssHack/vispar/pull/193), [#198](https://github.com/TssHack/vispar/pull/198)).
- **TV**: the episode sheet scrolls and takes the remote's focus, the crash screen shows its focus, and a link that no browser opens shows its address ([#174](https://github.com/TssHack/vispar/pull/174), [#185](https://github.com/TssHack/vispar/pull/185), [#187](https://github.com/TssHack/vispar/pull/187)).
- **External players and subtitles**: players installed while the app is open are noticed, no promise of a store page that does not open, a dead saved subtitle link falls back to the file's own, and every followed series is checked for new episodes ([#175](https://github.com/TssHack/vispar/pull/175), [#176](https://github.com/TssHack/vispar/pull/176), [#177](https://github.com/TssHack/vispar/pull/177), [#178](https://github.com/TssHack/vispar/pull/178)).
- **Desktop**: Esc in full screen no longer closes the film, the media relay refuses every local address, and a dead or missing file is named as such ([#169](https://github.com/TssHack/vispar/pull/169), [#171](https://github.com/TssHack/vispar/pull/171), [#172](https://github.com/TssHack/vispar/pull/172)).
- Smaller fixes to messages, the update sheet and covers on the home screen ([#173](https://github.com/TssHack/vispar/pull/173), [#186](https://github.com/TssHack/vispar/pull/186), [#195](https://github.com/TssHack/vispar/pull/195), [#196](https://github.com/TssHack/vispar/pull/196)).

## [2.6.0] - 2026-12-21

### Added

- **Yalda night** ([#144](https://github.com/TssHack/vispar/issues/144)). From 28 Azar until the end of 1 Dey the app wears pomegranate colours in both themes, with a Yalda greeting on the splash and home screens, a verse of Hafez on request, and a row of animated and family titles. Snow falls over the home screen and pomegranates swing on the splash screen, unless motion is reduced. Your own theme and colour come back by themselves afterwards, and Settings has a switch to turn it off at once.
- **VLC and mpv inside the player** ([#138](https://github.com/TssHack/vispar/pull/138)). Android, Android TV and iOS can play with VLC, and the desktop app with mpv, without leaving Vispar. In the automatic mode the second engine is tried when the system player cannot read a file.
- **The player remembers the sound and the speed** ([#147](https://github.com/TssHack/vispar/issues/147)). The chosen audio language stays after a change of quality or engine and for every episode of a series. A series keeps its speed too.
- **New player controls** ([#138](https://github.com/TssHack/vispar/pull/138)), laid out for phones, wide screens and TV remotes.

### Changed

- **The catalogue has a reserve** ([#153](https://github.com/TssHack/vispar/issues/153)). When one server does not give a usable answer, the installed apps ask another one.
- **Failed streams recover** ([#136](https://github.com/TssHack/vispar/pull/136)). The player tries the connection again and then a lower quality, and keeps the position, sound and speed.

### Fixed

- **Picture-in-picture on Android no longer depends on how the app started** ([#138](https://github.com/TssHack/vispar/pull/138)). On some launches it never worked until the app was restarted.
- **The end screen no longer covers a film that is playing** ([#142](https://github.com/TssHack/vispar/issues/142)). Pressing play or seeking after the end closes the end screen and stops the next-episode countdown.
- **Fullscreen works in Safari on iPhone** ([#142](https://github.com/TssHack/vispar/issues/142)), where only the video itself may fill the screen.

## [2.5.7] - 2026-12-10

### Added

- **Check for updates on the splash screen** ([#133](https://github.com/TssHack/vispar/pull/133)). As soon as internet connectivity is confirmed at launch, the app checks GitHub Releases and Expo OTA in parallel with the content-server health probe, and keeps `UpdateSheet` mounted above `BootScreen`. Even if the content server domain is filtered or unreachable, users are immediately notified about available updates (including previously skipped versions) and get a direct update card or GitHub Releases link on the error screen.
- **Direct video playback on the web via HTTPS media relay.** `DEFAULT_MEDIA_BASE` now points to `https://cdnd.ehsanjs.ir`, allowing plain-HTTP catalog streams to play directly inside the HTTPS web app.

### Fixed

- **Web player: detect HTML `<video>` load errors directly** ([#60](https://github.com/TssHack/vispar/issues/60)). Unsupported or broken media now transitions straight to the error state with codec/source details instead of hanging indefinitely on the loading spinner.
- **iOS: sync status bar and system sheets with theme preference** ([#94](https://github.com/TssHack/vispar/issues/94)). `ThemeProvider` calls `Appearance.setColorScheme` on iOS so the status bar text stays visible in light mode.

## [2.5.6] - 2026-12-10

### Changed

- **Switched default API and web domains to `ehsanjs.ir`.** The default API proxy base URL is now `https://cdnd.ehsanjs.ir/api`, and the web app canonical/SEO URLs now point to `https://vispar.ehsanjs.ir`.

## [2.5.5] - 2026-12-02

### Added

- **Subtitles can sit higher in the picture** ([#112](https://github.com/TssHack/vispar/pull/112)). A new setting raises the subtitle above its usual place (just above the seek bar) by 0, 10, 20, 30 or 40 percent of the player's height, to move it off text burnt into the picture or a TV's overscan. Settings → Subtitles has «ارتفاع زیرنویس» chips with a preview, and the player subtitle menu steps the same setting up and down («زیرنویس بالاتر / پایین‌تر») while staying open. It applies to subtitles the app draws itself (.srt/.vtt files and MKV tracks it reads); embedded tracks drawn by the native Android/iOS player keep the platform's position.
- **Subtitle look inside the player, without leaving it** ([#128](https://github.com/TssHack/vispar/pull/128)). The player's subtitle menu had an «اندازه، پس‌زمینه و ارتفاع» row that opened Settings while the video kept playing out of sight, with no way back to it. It now opens a «ظاهر زیرنویس» submenu inside the player (size, background, height), applied at once to the subtitle on screen and saved to the same settings, and leaving the player pauses the video.
- **Back button on movie and series pages everywhere** ([#111](https://github.com/TssHack/vispar/pull/111)). It was only shown on phones and tablets; on a desktop-width window the page had no way back except the browser. It now shows on every non-TV layout — a round icon under the status bar on phones and tablets, and a labelled «بازگشت» button below the top bar on desktop widths — and the loading state shows it too. In the desktop app, Alt+Left and the mouse Back side button go back, as in a browser.
- **Mouse drag for horizontal lists and the home slider** ([#110](https://github.com/TssHack/vispar/pull/110)). On the website, PWA and desktop app a mouse could not move a poster rail: there is no swipe, and most mice have no horizontal wheel. Every horizontal list (home rails, continue watching, similar titles, home genre chips, the filter bar, series seasons) now scrolls when dragged with the mouse, with a short glide after a quick drag, and the home slider changes slide on a mouse drag the way it does on a touch swipe. A press that moves less than 6px is still a click.
- **Scrollbars follow the theme** ([#119](https://github.com/TssHack/vispar/pull/119)). Page scrollbars on the website, PWA and desktop app were the browser's light grey ones in both themes: a white bar along the edge of the dark theme. They now take the theme's colours, and switch with the theme. `color-scheme` is set on the document too, so native form controls match.

### Changed

- **On wide screens the story starts under the poster, full width** ([#121](https://github.com/TssHack/vispar/pull/121)). On desktop widths the synopsis and credits sat in the column beside the poster, under the play and bookmark buttons, so they were only as wide as that column (and capped at 820px). They now come right after the poster row and run across the page's full width, starting under the poster. Phones are unchanged: there the story already follows the actions, with the 820px cap kept for readable lines.
- **Large and full-screen desktop windows use the full window width** ([#102](https://github.com/TssHack/vispar/pull/102)). The 1440px cap is dropped: the top bar, home rails, catalog grid, library, detail pages and footer now span the window instead of sitting in a centered column. Above 1600px, posters, wide cards and gutters grow with the window (1440px and below unchanged). Series episodes flow into as many ~440px columns as fit, and Settings has three columns from 1800px.
- **Responsive layout for settings, hero and detail actions** ([#100](https://github.com/TssHack/vispar/pull/100)). Settings has two centered columns on desktop widths instead of a 760px strip pinned to one side. Hero and detail buttons grow from their content size and the action row wraps, so play labels are no longer cut to a letter on narrow phones. Text starting with a Latin letter is laid out LTR on the web, so the ellipsis lands at the end of the title.

### Fixed

- **The app icon has rounded corners wherever the system shows it as it is.** It was a sharp square on Windows, macOS, Linux, the window and taskbar, installed web apps, the browser tab and Android 7. It is now a rounded square (a squircle, drawn from the logo at every size):
  - **macOS** gets its own icon on Apple's grid (824 px body on 1024, with a soft shadow), so macOS 26 no longer shrinks it into a grey box.
  - **Android 7** gets a full-size rounded icon; launchers with a round frame cut a clean circle from it.
  - **iOS, Android 8+ and maskable web icons stay square:** those systems round or mask the icon themselves, and iOS rejects transparent corners.

- **The top bar stays at the top on movie and series pages** ([#118](https://github.com/TssHack/vispar/pull/118)). On desktop widths it was rendered inside the scroll view, so it scrolled away with the page and the scrollbar ran over it. It now sits above the scroll view, like the tab pages.
- **The History tab keeps the layout** ([#120](https://github.com/TssHack/vispar/pull/120)). It used a different container from the other two (max 820px, centred), so on desktop widths picking it moved the title, the tabs and the clear button into a narrow column in the middle, and the remove (×) buttons ended up far from their rows. It now uses the same container as the other tabs; on wide screens the rows sit in columns of about 400px, each row a card with its remove button.
- **Grids are sized from the width inside the page, not the window** ([#122](https://github.com/TssHack/vispar/pull/122)). On the web the window width includes the ~15px the page's scrollbar takes, so grids were that much too wide: series episodes wrapped to one column fewer than computed, leaving an empty column, and the movie/series grids and the library overflowed their left padding. They now use the content width (window width minus the measured scrollbar width). Episodes fill the row at every width, and episode rows are cards now.
- **The switch thumb stays white when a switch is on** ([#108](https://github.com/TssHack/vispar/pull/108)). react-native-web painted the thumb of an on switch with its own default blue-green (#009688); a shared Switch component now sets the white thumb on the web, and both switches in the app use it.
- **The website footer is left out of the desktop app** ([#109](https://github.com/TssHack/vispar/pull/109)). The home page footer lists download links for every platform and other website material; inside the installed desktop app it was noise at the bottom of the home page, so it is only rendered on the website now.

### Faster

- **The boot screen's minimum time counts from launch** ([#126](https://github.com/TssHack/vispar/pull/126)). It stayed up for a flat 2 s after the fonts had loaded, on top of however long loading took. It now counts from launch (still at least 0.6 s once it can be drawn, so it doesn't flash), and the connection check starts at launch instead of after the fonts. Desktop app, time to the home page: 2.51–2.57 s before, 2.17–2.21 s after.
- **A progress save no longer re-renders every poster card** ([#125](https://github.com/TssHack/vispar/pull/125)). The player saves the playback position every 5 seconds, and every PosterCard subscribed to the whole progress map, so each save re-rendered every card mounted anywhere. A card now subscribes to its own entry only, and rails are memoised. Measured in the desktop app with a seeded library, one progress change with the home page mounted: about 5,300 component renders before, about 950 after.

## [2.5.1] - 2026-11-26

### Fixed

- **iPhone and iPad: "play with another player" works inside the player** ([#91](https://github.com/TssHack/vispar/issues/91)). When the built-in player could not play a file, the list of players only appeared after going back to the episodes page. The player was a separate iOS window, and nothing could be shown on top of it. For the same reason, messages raised in the player never appeared on iPhone: "لینک کپی شد", "ادامه از …", "بارگذاری ویدیو ممکن نشد". The player is now an ordinary full-screen page, and both show on top of it. Checked on an iPad Simulator, before and after.
- **iPhone: text no longer runs under the clock and battery** on the film and series pages once you scroll; the status bar gets a background there.
- **iPhone: new versions are announced again** ([#89](https://github.com/TssHack/vispar/issues/89)). The iOS app never checked for updates, and "check for updates" always said it was up to date. It now checks the releases like Android does. It offers the new `.ipa` and says to install it with AltStore, SideStore or Sideloadly, as before. Safari and the home-screen web app are unchanged: they always run the latest version.

## [2.5.0] - 2026-11-26

### Added

- **Linux: `.rpm` for Fedora and `.pacman` for Arch** in every release, next to the AppImage and `.deb`. Install with `sudo dnf install ./Vispar-*.rpm` or `sudo pacman -U Vispar-*.pacman`.
  - The Arch package lists dependencies that exist in the Arch repositories. electron-builder's defaults include `http-parser`, which is only in the AUR, so `pacman -U` would refuse the package.
  - The `.rpm` skips `/usr/lib/.build-id` links, so it does not conflict with other Electron apps on Fedora.
- **`npm run test:linux-packages`**: installs the built Linux packages on clean Arch, Fedora, Debian and Ubuntu containers (Docker or Podman, on your machine) and checks that each installs with its package manager, has no missing library, has its menu entry and icons, and opens its window. It is how the ALSA bug below was found.

### Changed

- **Linux: the update offer matches how you installed Vispar.** A `.deb`, `.rpm` or `.pacman` install is offered the same format, so your package manager keeps tracking it; an AppImage gets the AppImage. The update sheet names the format and shows the command that installs the file. When the release has no file of that format, or the app cannot tell, it offers the AppImage as before.
- **Desktop apps without 53 unused Chromium languages.** Electron ships its own interface strings in 55 languages (44 MB); the app has no Chromium menus and is in Persian, so only `fa` and `en-US` (Chromium's fallback) are kept. Measured on Linux: installed size 42 MB smaller; AppImage 110 → 99 MB, `.deb` 86 → 78 MB, `.rpm` 77 → 70 MB, `.pacman` 78 → 71 MB. Checked with a Persian and a German system language: the app opens and works in both.
- **Smaller desktop apps.** The web build prerenders 18,000 title pages, list pages and a sitemap for search engines; the desktop packages carried all of them, but the desktop app never opens them (it serves `index.html` for every route). They are now left out, with `og.png`, `robots.txt` and `app.html`. Measured on Linux: installed size 506 → 286 MB, AppImage 150 → 111 MB, `.pacman` 87 → 79 MB.
- **The web app and PWA stop downloading the app again on every visit.** The service worker served the cached JavaScript and fonts but also fetched every one of them again in the background, so each visit downloaded the whole app (about 1.5 MB) for nothing. Those files have the content hash in their name and never change, so they now come from the cache alone. Measured over three loads: 30 downloads of the hashed files before, 10 after (each once). Old files from earlier releases are removed from the cache instead of piling up. Icons, whose names do not change, still refresh in the background.
- **Web, PWA and desktop load the fonts in half the size.** The first screen waits for all five Arad weights; they are now WOFF2 (126 KB) instead of TTF (290 KB), with identical glyphs. Android and iOS keep the TTF files. `scripts/build-fonts.py` writes both.
- **A smaller web bundle.** `expo-notifications`, `expo-updates` and `expo-intent-launcher` only work on Android and iOS, but the web build bundled them because they were imported unconditionally. The web build now gets small platform stubs instead (`*.web.ts`): the shared chunk is 406 → 320 KB (106 → 87 KB gzipped), and none of the three modules is in the web bundle. Native builds are unchanged; web notifications already used the browser's Notification API.

### Fixed

- **Resuming from "Continue watching" opened the end screen** ([#86](https://github.com/TssHack/vispar/issues/86)). The player opens before it knows the file, and the empty player reported "finished" at once. The "پایان" screen then covered the film and the resume prompt, and both of its buttons started from the beginning. Now the player offers to resume, and "ادامه" goes to the saved spot. On TV the prompt keeps the remote's focus and stays up for 15 seconds.
- **Subtitles no longer drop lines in fast dialogue.** When a line started before the previous one ended, only the first was shown; a short reply inside a longer line never appeared. Overlapping lines now show together, and lines appear and disappear on their exact times instead of up to half a second late. A line of an MKV subtitle that failed to download is tried once more at the end, instead of staying missing for the whole film.
- **Android TV: a mouse (air mouse) can seek.** Clicking or dragging the seek bar goes to that point; it used to only pause. A click on the video while the controls are hidden brings them back. The remote works as before.
- **Android TV: the "play with…" sheet takes the remote's focus** when it opens.
- **Linux: the app icon was missing in GNOME (and other desktops).** Only a 1024×1024 icon was installed, and the hicolor icon theme has no folder for that size. Every Linux package now installs 16 to 512 px icons, generated from the logo by `scripts/build-icons.js`.
  - The window icon file was never packaged, so the window and task switcher had no icon either. It is now inside the app.
  - The running window is now tied to its menu entry (`desktopName`, so `StartupWMClass` and the window class are both `vispar-desktop`). Checked on X11; GNOME on Wayland is checked by installing the package.
- **Linux: the `.deb` did not start on a minimal Debian or Ubuntu** (`libasound.so.2` not found). It never listed ALSA as a dependency; desktops usually have it, so it went unnoticed until the package was installed on a clean system. The `.deb` now depends on `libasound2t64` (Ubuntu 24.04, Debian 13) or `libasound2` (older releases), in that order: on Ubuntu 24.04 the name `libasound2` resolves to an OSS emulation library that lacks ALSA functions, and the app crashed at start. The `.rpm` now depends on `alsa-lib`, which Fedora only had because another package pulled it in.
- **Desktop builds no longer depend on finding the git remote.** Without it, electron-builder 26 built every file and then exited with an error (`Cannot read properties of null (reading 'channel')`). `desktop/package.json` now names the repository.

## [2.4.2] - 2026-11-21

### Fixed

- **iOS: MKV files play in the built-in player again** ([#58](https://github.com/TssHack/vispar/issues/58), [#59](https://github.com/TssHack/vispar/pull/59)). 2.4.0 refused MKV on iPhone and iPad *before trying* and sent you to VLC/Infuse. That was based on an assumption about Apple's player that was never checked on a device, and on real iPhones those files had been playing.
  - The file is always tried again, at the quality you chose, with its embedded subtitle (2.4.1).
  - If an MKV really cannot play on your device, the player says so and puts *play with another player* first.

## [2.4.1] - 2026-11-21

Every item here was checked on the official Android TV emulator image, and the subtitle fix with a real catalogue file.

### Fixed

- **Android TV: Movies, Series, Search and Library rendered blank** ([#52](https://github.com/TssHack/vispar/issues/52), [#55](https://github.com/TssHack/vispar/pull/55)). The TV fork of React Native wraps every list in a focus guide with no size, so a full-screen list collapsed to 2 dp. That is why the list pages were empty while Home and Settings worked. It was already broken in 2.3.0. The TV build now gives that wrapper the list's size, and fails the build if the fork's code changes.
- **Android TV: the remote did nothing in the player** ([#53](https://github.com/TssHack/vispar/issues/53), [#55](https://github.com/TssHack/vispar/pull/55)). There were two causes:
  - Android TV sends a press only as a key-up by default, and the app ignored key-ups.
  - With the controls hidden, nothing had focus, and Android delivers keys only along the focused path.

  Left/right now seek ±10 s per press (and repeat while held), the controls open with the seek bar focused, and Play/Pause toggles exactly once.
- **Subtitles inside MKV files now show in the built-in player, on every platform** ([#54](https://github.com/TssHack/vispar/issues/54), [#56](https://github.com/TssHack/vispar/pull/56)). Most of the catalogue (`SoftSub`, `زیرنویس`) carries the subtitle inside the MKV. VLC showed it; the app said "no subtitle", or on Android drew it tiny.
  - The app now reads the subtitle straight from the file with small range requests, without downloading the film, starting with the lines around the playback position.
  - It draws the subtitle in its own overlay, with your size, background and sync settings.
  - Works with mkvmerge and ffmpeg files; SubRip, ASS/SSA and WebVTT tracks; UTF-8 and Windows-1256 text.
  - Checked with a real 860 MB catalogue file on the Android TV emulator and in the browser.
  - Reading the subtitle never takes more than two connections, so the video keeps streaming. Each request is retried after a stall.

## [2.4.0] - 2026-11-21

### Fixed: subtitles, at the root ([#49](https://github.com/TssHack/vispar/issues/49), [#50](https://github.com/TssHack/vispar/pull/50))

Most of the catalogue is MKV with the subtitle *inside* the file (`SoftSub`, `زیرنویس`). That path never worked:

- **Embedded tracks never reached the app.** The track list was read once, before the file had loaded, and nothing listened for `expo-video`'s `sourceLoad` / `availableSubtitleTracksChange`. The menu said "no subtitle found" for files that have a Persian track, and no track was ever selected. The player's events now drive the list.
- **"Off" was only remembered, never applied.** The native player selects a track flagged *default* in the file on its own, so it kept showing after subtitles were turned off globally or for one title. "Off" now sets the player's track to none, and the menu mirrors what the player really shows (`subtitleTrackChange`).
- **Two subtitles at once.** The sidecar search ran before the tracks were known, so a found `.srt` was drawn on top of the embedded track. The search now waits for the tracks (with an 8 s timeout), and only one subtitle is visible at a time.
- **Better track choice:** the language picked for that title before, then Persian by language code *or* track name ("Farsi", "فارسی", `per`/`fas`), preferring the default-flagged track. The menu shows the file's own track names.
- **The menu promised a feature that did not exist.** "Not found" pointed to adding a subtitle from a link, but nothing could. The menu now has **چسباندن لینک زیرنویس** (paste a `.srt`/`.vtt` link from the clipboard), and shows "searching" while it is still looking.
- Known limits, recorded in #49: `expo-video` drops subtitle tracks that have no language tag, and embedded subtitles follow the system caption style rather than the app's size and background settings.

### Fixed: Android TV ([#47](https://github.com/TssHack/vispar/issues/47), [#48](https://github.com/TssHack/vispar/pull/48))

- **Focus was invisible on every button.** Buttons clipped their own focus ring. The hero slider dots had no focus state at all.
- **Focus jumped on its own.** A virtualised list's first poster pulled focus back to the top when it remounted, and every route change pulled focus into the side rail. Lists now ask for initial focus only once.
- **Search trapped the remote.** On TV the text field no longer takes focus and opens the keyboard by itself.
- **Seeking with the remote** works repeatedly: left/right with the controls hidden open them with the seek bar focused, and the bar keeps left/right for seeking. The speed, quality and subtitle menus focus their selected row.
- **Layout on a 1080p TV (960×540 dp):** the side rail fits (Settings was cut off), grids no longer overflow by 16 dp, and the hero leaves room for the first rail.
- **Picture-in-picture is off on TV.**
- **The TV APK is built on the stable TV fork that matches React Native exactly** (`react-native-tvos@0.88.1-0`). It was a hand-pinned release candidate, `0.88.0-0rc2`. The version now comes from `package.json` (`scripts/tvos-version.js`).

### Added

- **Recent searches** when the search box is empty, with remove and clear-all ([#26](https://github.com/TssHack/vispar/issues/26)).
- **Library backup and restore through the clipboard** (Settings → Data): the list and history, merged on restore, source URLs never included ([#32](https://github.com/TssHack/vispar/issues/32)).
- **Crash screen instead of a blank page,** with *Try again*, *Back* and *Copy details*. A crash in the player returns to the previous screen ([#14](https://github.com/TssHack/vispar/issues/14)).
- **Web link previews** (Open Graph and Twitter card), a real `robots.txt` and `sitemap.xml`, and `dir="rtl"` on the document ([#24](https://github.com/TssHack/vispar/issues/24)).
- **iOS builds** ([#7](https://github.com/TssHack/vispar/issues/7)): CI builds the iOS Simulator app (`Vispar-<version>-ios-simulator.zip`) and an unsigned iPhone/iPad IPA (`Vispar-<version>-ios-unsigned.ipa`). The IPA must be re-signed (AltStore, Sideloadly or your own certificate) to install on a device.
- **Docs:** a guide to sign and install the unsigned iOS IPA from Linux with xtool and a free Apple ID ([#11](https://github.com/TssHack/vispar/issues/11)).

### Changed

- **iOS: MKV files are no longer handed to the built-in player** (part of [#6](https://github.com/TssHack/vispar/issues/6)). Apple's player cannot decode MKV, about 89% of the catalogue's full-length files. The app picks a full-length MP4 when one exists, otherwise *Play* opens the external-player chooser with an explanation. Android, desktop and web behave as before.
- **Descriptions show the synopsis** and the useful fields (director, stars, language, age rating), not the catalogue's info card ([#20](https://github.com/TssHack/vispar/issues/20)).
- **Short quality labels** (`1080p`) in the play button, the player pill and the source badge, so they are not clipped on phones ([#22](https://github.com/TssHack/vispar/issues/22)).
- **Dependencies:** Expo SDK 58 patch releases, React Native 0.88.1 and react-query 5.108. Every package is back on the version SDK 58 expects, and Dependabot no longer moves Expo's exact pins ([#44](https://github.com/TssHack/vispar/issues/44)). The CI actions are on their current major versions.

### Fixed

- **A connection lost after launch** is detected: the screen stays, a banner shows, and failed rows reload when the connection returns ([#16](https://github.com/TssHack/vispar/issues/16)).
- **Settings and library changes are saved** when the app goes to the background or the page is hidden. A change made just before closing could be lost ([#18](https://github.com/TssHack/vispar/issues/18)).
- **iOS artifact names** ([#9](https://github.com/TssHack/vispar/issues/9)): the packaged app was `wyspar.app`. It is now `Vispar.app`.

### Project

- Issue and PR templates, Dependabot, and a security policy ([#30](https://github.com/TssHack/vispar/issues/30)). CI runs with a read-only token and a 15-minute timeout, and cancels superseded PR runs ([#28](https://github.com/TssHack/vispar/issues/28)).

### Not verified before release

- The Android TV changes and the embedded-subtitle path need a real device. Their checklists are in #47 and #49. The web build was tested in a browser, including the TV preview (`?tv=1`, 960×540) and a Windows-1256 sidecar subtitle.

## [2.3.0] - 2026-10-20

### Added

- **Subtitles in the built-in player** ([#3](https://github.com/TssHack/vispar/pull/3)): embedded tracks on Android/iOS, sidecar `.srt`/`.vtt` files on every platform, Persian-first language choice, size and background settings with a live preview, per-title choice and a sync offset.

### Fixed — subtitles review ([#4](https://github.com/TssHack/vispar/issues/4))

The subtitles feature from [#3](https://github.com/TssHack/vispar/pull/3) shipped with these defects; all are fixed here.

- **Player screen crashed into a render loop.** `useSubtitleChoice` returned a *new* `{}` on every call when a title had no saved choice, so `useSyncExternalStore` kept seeing a "changed" snapshot and React gave up with *Maximum update depth exceeded* (error #185). On the web the player rendered blank; on native it would crash the player for any title without a saved subtitle choice. It now returns one shared frozen empty value, with a regression test on the selector.
- **Windows-1256 Persian subtitles showed as garbage.** Files were always decoded as UTF-8. They are now read as bytes and sniffed: UTF-8 (with or without BOM), UTF-16 with BOM, otherwise Windows-1256 through a built-in table (Hermes only has a UTF-8 `TextDecoder`). Arabic `ي`/`ك` from those files are normalised to Persian `ی`/`ک`.
- **The most common sidecar name was never tried.** The default probe tries two names, but `Movie.srt` was fourth in the list. The order is now `.fa.srt`, `.srt`, `.persian.srt`, `.fa.vtt`, `.vtt`.
- **"Off for this title" was ignored for sidecar subtitles.** Turning subtitles off removed the saved URL, which re-ran the probe and showed the sidecar again; the saved "off" was also not read on the next play. The decision now lives in one pure function (`planSidecar`) where "off" wins over everything, and the menu has a **Turn subtitles on** row to undo it.
- **Subtitles from the previous episode could remain.** Cues were only replaced on a successful load, and the hook survives the next-episode `router.replace`. State is now reset when the title changes, and results of superseded requests are discarded.
- **Sync buttons moved subtitles the wrong way.** The labels said "later/ahead" but the maths did the opposite. They now read **Subtitles earlier / later · 0.5 s** and match what they do.

### Changed

- The subtitle choice store re-inserts a title on every update, so a title you use daily is no longer evicted first when the 500-entry cap is reached.
- The control-bar subtitle label says "فارسی" only for Persian-named sidecars, and "روشن" otherwise.
- The subtitle overlay is no longer an accessibility live region: it repeated the audio and made screen readers talk over it.
- Code tidy-ups in the player (imports order, a redundant wrapper) and in settings (a merged line).

### Tests

- New `tests/subtitles-review.test.ts`: cp1256, UTF-8/UTF-16 detection, loading a cp1256 file end to end, probe order, the sidecar decision table, selector identity (the render-loop regression) and store ordering.
- 85 tests pass.

## [2.2.0] - 2026-10-17

### Added

- New-episode notifications for series in *My list* and series being watched.
- MIT license.

## [2.1.4]

### Added

- Clearer playback errors with a copy-details button; the web player tries HTTPS when the host offers it.

## [2.1.3]

### Fixed

- Playback on Android (cleartext HTTP allowed), desktop relay for HTTP media, and an explanation for blocked media on HTTPS web.

## [2.1.2] and earlier

- Android x86_64 builds, health-based startup check, update checks for every platform, PWA, notifications, TV remote support, desktop apps and the splash screen. See the [releases](https://github.com/TssHack/vispar/releases).
