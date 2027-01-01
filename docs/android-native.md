# Vispar for Android in Kotlin

The Android app (phone, tablet and TV) is written in Kotlin and Jetpack Compose, in `native-android/`, and
is released from there since 2.8.0. iOS, desktop and web stay on the Expo code. It can still build an
Android app by hand ("Android builds"), to compare the two.

## Rules

1. **Same look, same words, same behaviour.** The Expo app is the specification. A difference is a bug
   unless it is listed under "Allowed differences" below.
2. **The logic is proven equal, not believed equal.** `tests/native-golden.test.ts` runs the TypeScript
   functions on many inputs and keeps the answers in `native-android/core/src/test/resources/golden/`.
   The Kotlin tests must give the same answers. A change of a rule in either language breaks a test
   until the other one follows: run `UPDATE_GOLDEN=1 npx vitest run tests/native-golden.test.ts`, then
   change the Kotlin side.
3. **The same data.** The new app reads and writes the same store (`RKStorage`, table
   `catalystLocalStorage`) in the same JSON. Updating keeps the library, and going back works too.
4. **It installs over the released app:** the same package `com.fazli.vispar`, the version of
   `app.json`, and the same signing key.
5. Regular expressions name their characters. On Android `\d`, `\s`, `\w` and `\b` follow Unicode, in
   JavaScript they mostly do not, and the JVM tests would not show the difference.

## Parity list

Ticked when it is in the Kotlin app, compared with the Expo app, and tested.

### Logic (`core`, plain Kotlin)
- [x] Reading the catalogue, leaving out what cannot be played, server order and rests
- [x] Persian digits, scores, times, qualities and file kinds
- [x] Choice of a file, next episode, finding a saved episode
- [x] Search: clean-up, fallbacks, word splitting, ranking
- [x] Recent searches
- [x] Filters and sorting (the alphabetical order is still to be compared on a device)
- [x] Library, progress, history cap, backup and restore
- [x] Settings, with everything earlier versions saved
- [x] Description cards
- [x] Audio, speed, quality and subtitle remembered for each title
- [ ] The store itself on a device: opening the data of the released app, and going back (the saved list, a film
  that was begun and the digits are checked on an emulator with every build)
- [x] Versions, update choice, messages from the server, which series to look up for new episodes
- [x] Subtitles: encodings, SRT/VTT, sidecar files, tracks inside MKV
- [x] Rules of the player: what to try after a failure, what to say, the "back" key, the next episode

### Screens
- [ ] Start screen with its checks, offline and server-down pages, the strip of a lost connection
- [ ] Navigation: phone tabs, wide top bar, TV side bar; deep links (phone and TV bars compared; the top bar was not)
- [ ] Home: slider, rows, continue watching, messages (slider and rows compared; continue watching was not
  seen with a watched film)
- [ ] Films and series: grid, filters, sorting, endless scroll (compared on a phone in both themes and on a TV in
  the dark one; the sorted list and turning the device were not seen running)
- [ ] Search with recent searches (written)
- [ ] Library: list and history (written)
- [ ] Film page and series page with seasons and episodes (compared on a phone and a TV in both themes)
- [ ] Settings: every switch and section (compared on a phone and a TV; wide windows were not)
- [ ] Player: gestures, controls, speed, sound, quality, subtitles, next episode, resume (compared on a phone and a TV
  in both themes, with public files; the files of the catalogue, calls and a real remote were not tried)
- [ ] Play with / download with other apps (the lists compared on a phone and a TV in both themes, without any of those
  apps installed)
- [ ] Update sheet, messages, notifications (compared on a phone and a TV with made-up answers; new titles
  and episodes were not seen arriving)

### Devices
- [ ] Phone, tablet, right-to-left everywhere, light and dark, five accents, three densities
- [ ] TV: remote focus on every control, overscan, no touch
- [ ] TalkBack labels, 44 dp targets, reduced motion

## Allowed differences
- Films are played with the decoders of the device instead of an engine inside the app, which was nine tenths of its
  size. A film whose sound the device does not know (AC3 or DTS on some phones) offers another quality or another
  player instead of playing without sound. In a sample of 204 files of the catalogue, one had such a sound.
- A failure says what went wrong: no network, a refusal, a missing file, or a format that the device cannot play.
- Pulling out the headphones pauses the film.
- The buttons of headphones, watches and cars play, pause, jump and go to the next episode while the film is on the
  screen. After that they do nothing: a film never plays unseen.
- On phones and tablets from Android 8 on, a film that plays goes on in a small window when the viewer leaves the app,
  next episodes included. The menu opens it too. It can be turned off for the app in the settings of Android.
  Turning the screen off or closing the window pauses.
- A sleep timer in the menu of the player pauses after 15 to 90 minutes, or keeps the next episode from starting.
- Notifications also come while the app is closed: Android starts a small job about every three hours, when there is a
  network. In the Expo app they only come while it is open. A new version is announced that way too, once.
- Messages and new episodes have channels of their own and show themselves on the screen; of several episodes only the
  first one does. New titles stay a silent line. Who has silenced the channel of the Expo app stays undisturbed.
- From Android 13 on the app asks once whether it may send notifications, and the settings say when it may not.
- A message of the server with `popup` opens over the page. The Expo app shows it as a card on the home page.
- Updates of the code without a new APK do not exist in the Kotlin app, and neither do their card and their bar.
- The date of a new version is a Persian one, as on the web. The Expo app shows a Gregorian date in Persian words on
  Android.
- On a TV "down" from the last button of the update sheet moves its notes, and "up" from the first one moves them back.
- The IMDb score on the slider and the title pages of a TV stays on one line. The Expo app breaks it in two there,
  or leaves the room for it.
- On the title pages of a TV, "down" goes to the next control however much text lies between. The Expo app first
  moves the page by half a screen, and the control follows with the second press.
- The top bar of wide windows starts below the status bar of the device. In the Expo app the two overlap.
- The remove button of a continue-watching card is beside the title, as in the Expo app since #269.
- When the episodes of a series are asked for again after ten minutes and that fails, those already read stay on
  the page. The Expo app shows the error in their place.
- The questions before clearing a list follow the theme chosen in the app. In the Expo app they follow the device.
- On a TV the remote stays in the search field while results come in. In the Expo app the first result takes it, in the
  middle of a word and with the keyboard still open.
- A phone held on its side when the player opens starts in full screen too, and the next episode stays as the one
  before was: full screen or not, and with the same fit of the picture. The Expo app looks at the width at that moment
  and starts over with every episode.
- The seconds before the next episode wait while the app is in the background. The Expo app goes on to it unseen.
- A paused picture keeps its shape when the phone turns. The Expo app stretches it until it plays again.
- When Android has closed the app in the background, the player comes back paused where it was. The Expo app starts
  at the home page.
- An app chosen from the list opens itself. The Expo app names it to Android in a way that has no effect, so the default
  app or the browser opens instead. An app that is installed but refuses the link is not sent to the store.
- The bar with the three buttons follows the theme as soon as it is changed in the app. In the Expo app it keeps the
  colours of the device until the next start.

## The signing key
Releases are signed with the debug key of the Expo template, which is public. Anyone can sign an APK
that Android accepts as an update of Vispar. A new key cannot simply replace it: Android refuses an
update with another key, and reinstalling loses the library. APK Signature Scheme v3 can hand over from
the old key to a new one on Android 9 and later. So far the key has stayed the same.

All 57 Android files published so far (2.1.1 to 2.7.1, phone and TV) carry the same certificate, SHA-256
`FA:C6:17:45:…`, so one signing key serves everybody who has the app. A release of the Kotlin app must:
- be signed with that key, or with a new one that the old key vouches for (v3 rotation; Android 8 and
  earlier still need a file with the old signature);
- have the same package and a higher `versionCode`;
- pass "Update of the released app" in `android-native.yml`: it installs 2.7.1, the last Expo release, saves a
  title, installs this app over it and looks for the title again, then saves one here and goes back.
  The test uses the shrunk release build on a phone, and also looks at a film that was begun and at the
  settings. It does not cover a TV.

A release has one Android file, `Vispar-<version>-android.apk`, for phones, tablets and TVs. The Expo app on
a TV takes a file with "tv" in its name first, so there must be none beside it.

## Order
1. Project, checks and logic.  2. Storage and settings.  3. Theme and components.  4. Home, lists,
search, library.  5. Title pages.  6. Player and subtitles.  7. TV.  8. Updates, messages,
notifications, other apps.  9. The switch, with 2.8.0. What is not ticked above is still to be compared on devices.
