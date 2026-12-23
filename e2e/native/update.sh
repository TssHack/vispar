#!/usr/bin/env bash
# Installs the Kotlin app over the released one, the way every viewer will get it, and checks that Android
# accepts it as an update and that the saved list is still there (docs/android-native.md).
# Usage: update.sh <released.apk> <kotlin.apk> <folder for the pictures>
set -euo pipefail
released=$1
kotlin=$2
shots=$3
mkdir -p "$shots"
package=com.fazli.vispar

start() { adb shell monkey -p "$package" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; }

# The screen as text. It fails while something moves, and the emulator drops a connection now and then.
screen() {
  # Without this a failed read would show the screen before it, which may be the other app.
  timeout 20 adb shell rm -f /sdcard/window.xml || return 0
  timeout 20 adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
  timeout 20 adb exec-out cat /sdcard/window.xml 2>/dev/null | sed 's|>|>\n|g' || true
}

# Waits until a line of the screen matches, and prints it.
wait_for() {
  local found
  local until=$((SECONDS + 90))
  while ((SECONDS < until)); do
    found=$(screen | grep -m1 -E "$1" || true)
    if [ -n "$found" ]; then echo "$found"; return 0; fi
    sleep 2
  done
  echo "::error::Not on the screen in time: $1" >&2
  timeout 20 adb exec-out screencap -p >"$shots/failed.png" || true
  screen >"$shots/failed.xml"
  return 1
}

# Presses the button of the slide on screen.
save_title() {
  local button left top right bottom
  button=$(wait_for 'content-desc="افزودن به لیست من"')
  read -r left top right bottom <<<"$(grep -oE 'bounds="[^"]+"' <<<"$button" | grep -oE '[0-9]+' | tr '\n' ' ')"
  adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
}

# The card of the saved title says that it is in the list. Its row is somewhere below the slider.
saved() {
  local found
  for _ in 1 2 3 4 5 6; do
    adb shell input swipe 540 1800 540 1000 800
    sleep 2
    found=$(screen | grep -oE 'content-desc="[^"]+ · در لیست من"' | sort -u || true)
    if [ -n "$found" ]; then echo "$found"; return 0; fi
  done
  wait_for 'content-desc="[^"]+ · در لیست من"' | grep -oE 'content-desc="[^"]+"'
}

# Both apps then hold still, and only a screen that holds still can be read.
adb shell settings put global transition_animation_scale 0
adb install -g "$released" >/dev/null
start
save_title
before=$(saved)
echo "Saved in the released app: $before"
adb exec-out screencap -p >"$shots/1-released.png"
sleep 3
adb shell am force-stop "$package"

# Android refuses here when the key, the package or the version does not fit.
adb logcat -c
adb install -r -g "$kotlin"
start
wait_for 'content-desc="(افزودن به|حذف از) لیست من"' >/dev/null
after=$(saved)
echo "After the update: $after"
adb exec-out screencap -p >"$shots/2-updated.png"
if [ -z "$before" ] || [ "$before" != "$after" ]; then
  echo "::error::The saved list changed with the update"
  exit 1
fi

# This app saves a second title, and the released app must understand what it wrote. The first slide is
# usually the title saved before, but the catalogue may have put another one there since.
adb shell am force-stop "$package"
start
slide=$(wait_for 'content-desc="(افزودن به|حذف از) لیست من"')
if grep -q 'حذف از' <<<"$slide"; then adb shell input swipe 800 700 200 700 300; fi
save_title
sleep 3
both=$(saved)
echo "Saved in this app: $both"
[ "$(wc -l <<<"$both")" = 2 ]
adb shell am force-stop "$package"
adb install -r -g "$released"
start
wait_for 'content-desc="(افزودن به|حذف از) لیست من"' >/dev/null
back=$(saved)
echo "Back in the released app: $back"
adb exec-out screencap -p >"$shots/3-back.png"
adb logcat -d -b crash | tee "$shots/crash.log"
[ ! -s "$shots/crash.log" ]
if [ "$both" != "$back" ]; then
  echo "::error::The released app does not read what this app saved"
  exit 1
fi

# A damaged file must not end the saving for good, and is kept.
databases=/data/data/$package/databases
adb shell am force-stop "$package"
adb install -r -g "$kotlin"
adb root >/dev/null || true
sleep 3
timeout 60 adb wait-for-device
adb shell "dd if=/dev/urandom of=$databases/RKStorage bs=1024 count=8 conv=notrunc" 2>/dev/null
adb logcat -c
start
save_title
sleep 3
adb shell am force-stop "$package"
start
wait_for 'content-desc="(افزودن به|حذف از) لیست من"' >/dev/null
echo "After the damage: $(saved)"
adb shell ls "$databases" | tee "$shots/databases.txt"
grep -q 'RKStorage.damaged' "$shots/databases.txt"
adb logcat -d -b crash | tee "$shots/damaged.log"
[ ! -s "$shots/damaged.log" ]

# After a crash the next start says so, once.
adb shell am crash "$package"
sleep 3
start
wait_for 'مشکلی پیش آمد' >/dev/null
adb exec-out screencap -p >"$shots/4-crash.png"
adb shell am force-stop "$package"
start
wait_for 'content-desc="(افزودن به|حذف از) لیست من"' >/dev/null
