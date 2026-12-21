# Player checks

Run **Android builds** and **iOS builds** on the revision to test, with **checks** (or **both**) as the files to build. Leave the release tag empty. A version tag builds only what is released. Once both builds finish, open **Test player builds** in Actions, select the same revision and enter the two numeric run IDs. The workflow downloads the x86_64 APKs and the iOS simulator app from this repository. It also runs the Electron preload against the host's libmpv on macOS and Linux.

- Android and TV start a stream paused, check that no control offers another engine, play, and sample a video region away from the controls: the pixels must change. TV exercises the D-pad, then opens the film list: posters must have a real size and take the focus.
- Mobile also seeks to the end and replays the title.
- The iPad test checks for motion, then opens a deliberately unreachable URL and expects the error screen with the external players and no other engine.
- The iPhone test opens "play with another player" from the error screen while the player holds the phone in landscape, copies the link and expects the player to be there still.
- Electron checks for a nonblack frame after requesting a seek. The development shell needs libmpv 2. On Windows, run the **Fetch pinned LGPL libmpv for Windows** step from the desktop workflow in PowerShell first. It places the verified DLL and the Node CA bundle in `.zwork/mpv`. Run `npm ci --prefix desktop` and launch `e2e/player/mpv.cjs` with the Electron binary installed in `desktop/node_modules/.bin`.

The tests use public Mux HLS and MDN MP4 samples. Check stream availability when investigating a network failure. Inspect screenshots and crash logs in the player artifacts. A moving timeline alone can hide a stalled or black picture.

## Device checks before release

1. On a physical phone and TV, test a long film, rapid seeking and a slow network. Check thermal load and dropped frames. Android uses software decoding for HLS.
2. Select both audio tracks and a Persian subtitle, disable subtitles and switch titles. Listen for overlapping audio and verify sync after seeking.
3. Press Home while playing and return; repeat with an incoming interruption. Check the physical remote's media keys and directional focus.
4. Test the packaged desktop app with HTTPS media on a clean machine. The Windows build ships libmpv. macOS and AppImage users need a compatible libmpv installed. Verify that an unavailable library leads back to the system player.
