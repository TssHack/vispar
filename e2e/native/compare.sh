#!/usr/bin/env bash
# Takes the same pictures of the Expo app and of the Kotlin app on one emulator, for docs/android-native.md.
# Usage: compare.sh <folder with expo.apk and kotlin.apk> <folder for the pictures>
set -euo pipefail
apks=$1
shots=$2
mkdir -p "$shots"
package=com.fazli.vispar

# The connection to a busy emulator drops now and then. Only the picture is tried again, not the app.
shot() {
  local n
  for n in 1 2 3; do
    if adb exec-out screencap -p >"$shots/$1.png" && [ -s "$shots/$1.png" ]; then return 0; fi
    sleep 2
    timeout 60 adb wait-for-device
  done
  return 1
}
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
width=${size%x*}
height=${size#*x}

for app in expo kotlin; do
  [ -f "$apks/$app.apk" ] || continue
  for theme in dark light; do
    adb shell cmd uimode night "$([ "$theme" = dark ] && echo yes || echo no)"
    adb install -r -g "$apks/$app.apk" >/dev/null
    adb logcat -c
    adb shell monkey -p "$package" -c "$([ "${DEVICE:-phone}" = tv ] && echo android.intent.category.LEANBACK_LAUNCHER || echo android.intent.category.LAUNCHER)" 1 >/dev/null
    sleep 5
    shot "$app-$theme-0-start"
    sleep 25
    shot "$app-$theme-1-home"
    if [ "${DEVICE:-phone}" = tv ]; then
      adb shell input keyevent KEYCODE_DPAD_DOWN
      sleep 2
      shot "$app-$theme-2-down"
    else
      for step in 2 3; do
        adb shell input swipe $((width / 2)) $((height * 3 / 4)) $((width / 2)) $((height / 4)) 600
        sleep 4
        shot "$app-$theme-$step-scrolled"
      done
    fi
    adb logcat -d -b crash >"$shots/$app-$theme-crash.log" || true
    if [ -s "$shots/$app-$theme-crash.log" ]; then
      echo "::error::$app stopped in the $theme theme"
      cat "$shots/$app-$theme-crash.log"
    fi
    # The labels a screen reader and the tests get.
    adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 && adb exec-out cat /sdcard/window.xml >"$shots/$app-$theme.xml" || true
    adb uninstall "$package" >/dev/null
  done
done
# A crash of either app fails the run, after all the pictures are taken.
! find "$shots" -name '*-crash.log' -size +0 | grep -q .
