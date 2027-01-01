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
  for _ in 1 2 3; do
    if adb exec-out screencap -p >"$shots/$1.png" && [ -s "$shots/$1.png" ]; then return 0; fi
    sleep 2
    timeout 60 adb wait-for-device
  done
  return 1
}
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
width=${size%x*}
height=${size#*x}

# In thousandths of the screen.
tap() {
  adb shell input tap $((width * $1 / 1000)) $((height * $2 / 1000))
}

keys() {
  for key in "$@"; do
    adb shell input keyevent "KEYCODE_DPAD_$key"
    sleep 0.5
  done
}

# Taps the first thing that is described like this, wherever it is.
tap_node() {
  local left top right bottom
  # Not the one of the page before, when this one cannot be read.
  adb shell rm -f /sdcard/window.xml
  timeout 20 adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
  read -r left top right bottom <<<"$(timeout 20 adb exec-out cat /sdcard/window.xml | sed 's|>|>\n|g' | grep -m1 -E "$1" | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')" || true
  if [ -n "${bottom:-}" ]; then adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2)); else echo "Not on the screen: $1"; fi
}

# With this label or text.
tap_label() {
  tap_node "(content-desc|text)=\"$1"
}

swipe_up() {
  adb shell input swipe $((width / 2)) $((height * 3 / 4)) $((width / 2)) $((height / 4)) 600
  sleep 4
}

# The connection of adb goes through the same network, so the device does this part by itself.
offline() {
  # A TV is on a cable, which only root can pull.
  adb root || true
  sleep 5
  timeout 60 adb wait-for-device
  adb shell "id; ip -o link; ip route" || true
  adb shell "setsid nohup sh -c '
    svc wifi disable; svc data disable; ip link set eth0 down; sleep 3
    input keyevent KEYCODE_DPAD_LEFT; sleep 1; input keyevent KEYCODE_DPAD_CENTER; sleep 8
    screencap -p /sdcard/offline.png
    svc wifi enable; svc data enable; ip link set eth0 up; sleep 25
    screencap -p /sdcard/online.png' >/dev/null 2>&1 &"
  sleep 50
  adb kill-server
  adb start-server
  timeout 60 adb wait-for-device
  adb pull /sdcard/offline.png "$shots/$1-8-offline.png"
  adb pull /sdcard/online.png "$shots/$1-9-online.png"
}

# A film and a series: from the top to the end, and the files of an episode.
titles() {
  if [ "${DEVICE:-phone}" = tv ]; then
    keys RIGHT UP UP UP UP UP UP DOWN CENTER
    sleep 8
    keys CENTER
    sleep 6
    shot "$1-1-film"
    keys DOWN DOWN
    sleep 2
    shot "$1-2-film-below"
    # The remote must be on the poster it came from.
    adb shell input keyevent KEYCODE_BACK
    sleep 3
    shot "$1-3-back"
    keys RIGHT UP UP UP UP UP UP DOWN DOWN CENTER
    sleep 8
    keys CENTER
    sleep 10
    shot "$1-4-series"
    keys DOWN DOWN DOWN
    sleep 2
    shot "$1-5-series-below"
    keys LEFT CENTER
    sleep 3
    shot "$1-6-files"
    # The top of the page has no control: it must come back all the same.
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    keys UP UP UP UP UP UP UP
    sleep 2
    shot "$1-7-top"
    # Another series without a connection, which then comes back by itself: the remote must not get lost.
    adb shell input keyevent KEYCODE_BACK
    sleep 3
    offline "$1"
  else
    tap 693 919
    sleep 6
    tap 830 350
    sleep 6
    shot "$1-1-film"
    swipe_up
    shot "$1-2-film-below"
    swipe_up
    shot "$1-3-film-end"
    adb shell input keyevent KEYCODE_BACK
    sleep 3
    tap 500 919
    sleep 6
    tap 830 350
    sleep 10
    shot "$1-4-series"
    swipe_up
    shot "$1-5-series-below"
    tap_label 'کیفیت‌ها و دانلود قسمت'
    sleep 3
    shot "$1-6-files"
  fi
}

# The search with an answer, and the library with one film on the list.
search() {
  if [ "${DEVICE:-phone}" = tv ]; then
    keys RIGHT UP UP UP UP UP UP DOWN DOWN DOWN CENTER
    sleep 5
    shot "$1-1-empty"
    keys LEFT UP
    sleep 2
    shot "$1-1-field"
    keys CENTER
    sleep 3
    shot "$1-1-keyboard"
    adb shell input text matrix
    sleep 8
    shot "$1-2-found"
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    keys DOWN DOWN
    sleep 2
    shot "$1-3-poster"
    keys RIGHT RIGHT RIGHT UP UP UP UP UP UP DOWN DOWN DOWN DOWN CENTER
    sleep 5
    shot "$1-4-library"
    return
  fi
  tap 693 919
  sleep 6
  tap 830 350
  sleep 6
  tap_label 'افزودن به لیست من'
  sleep 1
  shot "$1-0-toast"
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  tap 307 919
  sleep 4
  shot "$1-1-empty"
  adb shell input text matrix
  sleep 10
  shot "$1-2-found"
  adb shell input keyevent KEYCODE_ENTER
  sleep 3
  shot "$1-3-entered"
  tap_label 'پاک کردن'
  sleep 3
  shot "$1-4-recent"
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  tap 117 919
  sleep 4
  shot "$1-5-library"
  tap_label 'پاک کردن لیست'
  sleep 3
  shot "$1-6-question"
  tap_label 'انصراف'
  sleep 2
  tap_label 'تاریخچه'
  sleep 3
  shot "$1-7-history"
}

follow() {
  adb shell "am start -W -a android.intent.action.VIEW -d '$1' $package" >/dev/null
}

# The lists of other players and of download managers. None of them is installed here.
apps() {
  follow 'vispar://movie/36617'
  sleep 12
  if [ "${DEVICE:-phone}" = tv ]; then
    keys DOWN DOWN LEFT
    sleep 1
    shot "$1-1-files"
    keys CENTER
    sleep 3
    shot "$1-2-players"
    keys DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN
    sleep 1
    shot "$1-3-players-end"
    keys CENTER
    sleep 1
    shot "$1-4-after"
    return
  fi
  swipe_up
  tap_label 'پخش [^"]* با پلیر دیگر'
  sleep 3
  shot "$1-1-players"
  tap_node 'checkable="true"'
  sleep 1
  shot "$1-2-remember"
  tap_node 'checkable="true"'
  swipe_up
  shot "$1-3-players-end"
  tap_label 'کپی لینک'
  sleep 1
  shot "$1-4-copied"
  sleep 3
  tap_label 'دانلود [^"]'
  sleep 3
  shot "$1-5-downloaders"
  tap_label 'ADM("|،)'
  sleep 2
  shot "$1-6-missing"
  # Over a film in full screen, whose bars stay away.
  follow "vispar://player?type=movie&id=36617&title=Film&url=$stream"
  sleep 20
  controls
  pause
  tap_label 'گزینه‌های بیشتر'
  sleep 2
  tap_label 'پخش با پلیر دیگر'
  sleep 3
  shot "$1-7-over-film"
}

# Every section from the top to the end, then a few choices that show at once.
settings() {
  # The picture of the home page before this shows what the other app chose; from here on both start the same.
  adb shell pm clear $package >/dev/null
  adb shell monkey -p $package -c "$([ "${DEVICE:-phone}" = tv ] && echo android.intent.category.LEANBACK_LAUNCHER || echo android.intent.category.LAUNCHER)" 1 >/dev/null
  sleep 25
  if [ "${DEVICE:-phone}" = tv ]; then
    keys RIGHT UP UP UP UP UP UP DOWN DOWN DOWN DOWN DOWN CENTER
    sleep 4
    shot "$1-1-top"
    for part in 2 3 4 5 6 7 8; do
      keys DOWN DOWN DOWN DOWN DOWN
      sleep 1
      shot "$1-$part"
    done
    return
  fi
  tap_label 'تنظیمات'
  sleep 4
  shot "$1-1-top"
  for part in 2 3 4 5 6 7; do
    swipe_up
    shot "$1-$part"
  done
  tap_label 'کپی پشتیبان'
  sleep 1
  shot "$1-8-nothing"
  sleep 3
  tap_label 'پاک کردن تاریخچه'
  sleep 2
  shot "$1-9-question"
  tap_label 'انصراف'
  sleep 1
  for _ in 1 2 3 4 5 6 7; do adb shell input swipe $((width / 2)) $((height / 4)) $((width / 2)) $((height * 3 / 4)) 300; sleep 1; done
  sleep 2
  tap_label 'رنگ فیروزه'
  tap_label 'انگلیسی 123'
  tap_label 'تم روشن'
  sleep 3
  shot "$1-10-changed"
  # What was chosen must be there after a restart.
  adb shell am force-stop $package
  sleep 2
  adb shell monkey -p $package -c android.intent.category.LAUNCHER 1 >/dev/null
  sleep 15
  shot "$1-11-kept"
}

# Lets the device believe server.mjs on this machine. The emulator is one that may be changed; its files are not.
own_server() {
  local dir hash
  dir=$(mktemp -d)
  openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj /CN=pictures -keyout "$dir/ca.key" -out "$dir/ca.pem" 2>/dev/null
  openssl req -newkey rsa:2048 -nodes -subj /CN=server -keyout "$dir/key.pem" -out "$dir/server.csr" 2>/dev/null
  openssl x509 -req -in "$dir/server.csr" -CA "$dir/ca.pem" -CAkey "$dir/ca.key" -CAcreateserial -days 30 -out "$dir/cert.pem" \
    -extfile <(echo 'subjectAltName=DNS:api.github.com,DNS:cdnd.ehsanjs.ir,DNS:www.gstatic.com,DNS:cp.cloudflare.com') 2>/dev/null
  hash=$(openssl x509 -subject_hash_old -noout -in "$dir/ca.pem")
  answers=$dir/answers
  mkdir "$answers"
  echo ok >"$answers/mode"
  send "$([ "${PART:-lists}" = start ] && echo 1.0.0 || echo 9.9.0)" false
  # Now and then the machine has a server of its own there.
  sudo fuser -k 443/tcp || true
  # shellcheck disable=SC2024 # The log is ours, only the port is not.
  sudo "$(command -v node)" "$(dirname "$0")/server.mjs" "$dir/key.pem" "$dir/cert.pem" "$answers" >"$shots/server.log" 2>&1 &
  adb root || true
  sleep 5
  curl -sk --max-time 10 --connect-to '::127.0.0.1:443' https://api.github.com/repos/ | grep -q tag_name
  timeout 60 adb wait-for-device
  adb push "$dir/ca.pem" "/data/local/tmp/$hash.0" >/dev/null
  # Android 14 keeps its certificates somewhere else, and gives every app its own view of the files.
  adb shell "
    setenforce 0
    cd /data/local/tmp
    from=/apex/com.android.conscrypt/cacerts
    [ -d \$from ] || from=/system/etc/security/cacerts
    mkdir -p trusted
    cp \$from/* trusted/
    cp $hash.0 trusted/
    chmod 755 trusted
    chmod 644 trusted/*
    printf '127.0.0.1 localhost\n10.0.2.2 api.github.com\n10.0.2.2 cdnd.ehsanjs.ir\n10.0.2.2 www.gstatic.com\n10.0.2.2 cp.cloudflare.com\n' >hosts
    chmod 644 hosts
    mount --bind hosts /system/etc/hosts
    mount --bind trusted \$from
    for pid in \$(pidof zygote64 zygote); do nsenter --mount=/proc/\$pid/ns/mnt -- mount --bind /data/local/tmp/trusted \$from; done"
}

# What the servers answer: this version on GitHub, and a message. `required`: the owner sends the version too.
send() {
  local files='[{"name":"Vispar-'$1'.apk","browser_download_url":"https://example.com/phone.apk","url":"https://example.com/phone.apk","size":61236838},{"name":"Vispar-TV-'$1'.apk","browser_download_url":"https://example.com/tv.apk","url":"https://example.com/tv.apk","size":58123456}]'
  # shellcheck disable=SC2016 # Markdown.
  local notes='## تازه‌ها\n- **پلیر** سریع‌تر شد\n- زیرنویس‌های `srt` بهتر خوانده می‌شوند\n- خط سوم\n- خط چهارم\n- خط پنجم\n- خط ششم\n- خط هفتم\n- خط هشتم\n- خط نهم\n- خط دهم\n- خط یازدهم\n- خط دوازدهم\n- خط سیزدهم\n- خط چهاردهم\n- خط پانزدهم\n- خط شانزدهم\n\n[همه‌ی تغییرات](https://example.com/)'
  echo '[{"tag_name":"v'"$1"'","name":"'"$1"'","body":"'"$notes"'","html_url":"https://example.com/","published_at":"2026-12-20T10:00:00Z","assets":'"$files"'}]' >"$answers/releases.json"
  local sent='[]'
  if [ "$2" = true ]; then sent='[{"version":"'$1'","required":true,"notes":"'$notes'","publishedAt":"2026-12-20T10:00:00Z","files":'$files'}]'; fi
  echo '{"notices":[{"id":"picture","title":"پیام آزمایشی","body":"این پیام از سرور آمده است و تا وقتی بسته نشود، بالای صفحه‌ی خانه می‌ماند.","url":"/library","button":"دیدن کتابخانه","notify":true,"startsAt":"2026-01-01T00:00:00Z"}],"releases":'"$sent"'}' >"$answers/notices.json"
}

# Another message instead: its name, and what makes it special.
say() {
  echo '{"notices":[{"id":"'"$1"'","title":"پیام '"$1"'","body":"متن پیامی که از سرور آمده است.","startsAt":"2026-01-01T00:00:00Z",'"$2"'}],"releases":[]}' >"$answers/notices.json"
}

again() {
  adb shell am force-stop $package
  sleep "${2:-2}"
  adb shell monkey -p $package -c "$([ "${DEVICE:-phone}" = tv ] && echo android.intent.category.LEANBACK_LAUNCHER || echo android.intent.category.LAUNCHER)" 1 >/dev/null
  sleep "${1:-20}"
}

# An app may also ask servers that server.mjs does not play. Without this one of them would keep it connected.
mode() {
  echo "$1" >"$answers/mode"
  local cut=true
  [ "$1" != ok ] || cut=false
  adb shell "
    while iptables -w -D OUTPUT -p tcp --dport 443 ! -d 10.0.2.2 -j REJECT 2>/dev/null; do :; done
    while ip6tables -w -D OUTPUT -p tcp --dport 443 -j REJECT 2>/dev/null; do :; done
    if $cut; then
      iptables -w -I OUTPUT -p tcp --dport 443 ! -d 10.0.2.2 -j REJECT
      ip6tables -w -I OUTPUT -p tcp --dport 443 -j REJECT
    fi"
}

# The first page: while it asks, without internet, without the server, and back again.
start() {
  mode slow
  again 5
  shot "$1-1-steps"
  mode off
  again 4
  shot "$1-2-asking"
  sleep 12
  shot "$1-3-offline"
  mode ok
  sleep 9
  shot "$1-4-back"
  send 9.9.0 false
  mode down
  again 12
  shot "$1-5-update"
  tap_label 'بعداً'
  sleep 2
  shot "$1-6-down"
  tap_label 'ادامه بدون اتصال'
  sleep 4
  shot "$1-7-strip"
  tap 100 910
  sleep 4
  shot "$1-8-library"
  shot "$1-9-retry"
  mode ok
  sleep 9
  shot "$1-10-back"
  echo '{' >"$answers/releases.json"
  echo '{' >"$answers/notices.json"
  mode down
  again 14
  shot "$1-11-no-github"
  send 1.0.0 false
  mode ok
}

# An update, a message and its notification. The sheet is open already.
news() {
  shot "$1-1-sheet"
  tap_label 'بعداً'
  sleep 2
  shot "$1-2-notice"
  adb shell cmd statusbar expand-notifications
  sleep 3
  shot "$1-3-notification"
  tap_label 'پیام آزمایشی'
  sleep 4
  shot "$1-4-library"
  adb shell cmd statusbar collapse
  sleep 2
  tap 883 910
  sleep 2
  tap_label 'بستن پیام'
  sleep 2
  shot "$1-5-closed"
  tap_label 'تنظیمات'
  sleep 3
  swipe_up
  tap_label 'اعلان فیلم و سریال جدید'
  sleep 3
  shot "$1-6-switches"
  for _ in 1 2 3 4 5 6 7; do swipe_up; done
  shot "$1-7-about"
  tap_label 'نصب نسخه'
  sleep 5
  shot "$1-8-browser"
  again
  tap_label 'رد شدن از این نسخه'
  sleep 1
  again
  shot "$1-9-skipped"
  send 9.9.1 true
  again
  shot "$1-10-required"
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  shot "$1-11-stays"
  tap_label 'دانلود برای'
  sleep 5
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  shot "$1-12-tried"
  tap_label 'فعلاً ادامه'
  sleep 2
  shot "$1-13-left"
  send 9.9.0 false
  case "$1" in kotlin-*) alone "$1" ;; esac
}

# What the Expo app does not have: the question about notifications, a message that opens by itself, and one that
# comes while the app is closed.
alone() {
  send 1.0.0 false
  say popup '"popup":true,"notify":true,"url":"/library","button":"دیدن کتابخانه"'
  again
  shot "$1-14-popup"
  tap_label 'دیدن کتابخانه'
  sleep 3
  shot "$1-15-followed"
  adb shell pm revoke $package android.permission.POST_NOTIFICATIONS
  again
  shot "$1-16-question"
  tap_label 'روشن کردن اعلان'
  sleep 3
  shot "$1-17-android-asks"
  adb shell pm grant $package android.permission.POST_NOTIFICATIONS
  again
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  adb shell am kill $package
  say closed '"notify":true'
  adb shell cmd jobscheduler run -f $package 1
  sleep 4
  for n in 1 2 3; do shot "$1-18-closed-$n"; done
  adb shell cmd statusbar expand-notifications
  sleep 3
  shot "$1-19-list"
  adb shell cmd statusbar collapse
  adb shell cmd jobscheduler run -f $package 1
  sleep 15
  # Once is enough.
  adb shell dumpsys notification --noredact | grep -c 'android.title=.*پیام closed' >"$shots/$1-count.txt" || true
  send 9.9.0 false
}

# A tablet held sideways: the bar at the top, its search field, and the columns of the pages.
wide() {
  shot "$1-1-home"
  tap_label 'فیلم‌ها'
  sleep 6
  shot "$1-2-films"
  tap_label 'جستجوی فیلم و سریال'
  sleep 2
  adb shell input text dune
  sleep 1
  shot "$1-3-typed"
  adb shell input keyevent KEYCODE_ENTER
  sleep 8
  shot "$1-4-found"
  tap_label 'کتابخانه'
  sleep 3
  shot "$1-5-library"
  tap_label 'تنظیمات'
  sleep 3
  shot "$1-6-settings"
  swipe_up
  shot "$1-7-further"
  follow "vispar://movie/99999999"
  sleep 8
  shot "$1-8-nowhere"
}

# Every connection that is open dies without a word, as after a change of the network, and a third of the new ones
# never come about.
stall() {
  adb root || true
  sleep 5
  timeout 60 adb wait-for-device
  # Local ports of what is connected to port 443, in hex.
  local port cut=0
  for port in $(adb shell cat /proc/net/tcp /proc/net/tcp6 | tr -d '\r' | awk '$4 == "01" && $3 ~ /:01BB$/ { sub(/.*:/, "", $2); print $2 }' | sort -u); do
    echo "cut: $((16#$port))"
    adb shell "iptables -I OUTPUT -p tcp --sport $((16#$port)) -j DROP && iptables -I INPUT -p tcp --dport $((16#$port)) -j DROP" || return 1
    cut=$((cut + 1))
  done
  ((cut > 0)) || { echo "::error::Nothing was connected"; return 1; }
  # Android takes the ports of its own side from 32768 to 60999, by chance.
  adb shell iptables -I OUTPUT -p tcp --dport 443 --sport 32768:42000 -j DROP || return 1
  follow 'vispar://series/36609'
  for second in 10 25 40 55; do
    sleep 14
    shot "$1-1-after-$second"
  done
  adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
  adb exec-out cat /sdcard/window.xml >"$shots/$1.xml"
  grep -q 'قسمت ۱' "$shots/$1.xml"
}

stream='https%3A%2F%2Ftest-streams.mux.dev%2Fx36xhzz%2Fx36xhzz.m3u8'

# Opens a file in the player by its address, which must be encoded.
play() {
  follow "vispar://player?title=Sample&url=$1"
}

# On a phone that the player turned on its side, in thousandths of the screen.
tap_wide() {
  adb shell input tap $((height * $1 / 1000)) $((width * $2 / 1000))
}

# Shows the controls. A label at the edge cannot be tapped then: the dump leaves out what lies beside the bars.
controls() {
  tap_wide 200 500
  sleep 1
}

# The Expo app sometimes opens a link paused.
pause() {
  if [ "$(adb exec-out screencap | md5sum)" != "$(sleep 1; adb exec-out screencap | md5sum)" ]; then
    controls
    tap_wide 500 500
  fi
  sleep 3
}

# A film and a series of the catalogue: the place that is kept, the question where to go on, and the next episode.
# With a public file, because the machines of GitHub do not reach those of the catalogue.
watch() {
  local film="vispar://player?type=movie&id=36617&title=Film&url=$stream" series="vispar://player?type=serie&id=36609&s=0&e=0&title=Series&url=$stream"
  follow "$film"
  sleep 25
  shot "$1-1-film"
  if [ "${DEVICE:-phone}" = tv ]; then
    keys RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT
    sleep 12
    shot "$1-2-later"
    adb shell input keyevent KEYCODE_BACK
  else
    controls
    tap_wide 500 737
    sleep 12
    shot "$1-2-later"
    controls
    tap_wide 922 113
  fi
  sleep 5
  shot "$1-3-left"
  follow "$film"
  for second in 5 9 13; do
    sleep 3
    shot "$1-4-question-$second"
  done
  if [ "${DEVICE:-phone}" = tv ]; then keys CENTER; else tap_label 'ادامه"'; fi
  sleep 8
  shot "$1-5-goes-on"
  if [ "${DEVICE:-phone}" = tv ]; then
    adb shell input keyevent KEYCODE_BACK
  else
    controls
    tap_wide 922 113
  fi
  sleep 4
  follow "$series"
  sleep 25
  shot "$1-6-episode"
  if [ "${DEVICE:-phone}" = tv ]; then
    keys DOWN
    sleep 1
    shot "$1-7-controls"
    return
  fi
  controls
  shot "$1-7-controls"
  tap_wide 945 737
  for second in 3 6 9 12 15; do
    sleep 2
    shot "$1-8-end-$second"
  done
  sleep 15
  shot "$1-9-next"
}

# A stream, a file with several sounds and subtitles, and a file that is not there.
player() {
  local tracks='https%3A%2F%2Fraw.githubusercontent.com%2Fietf-wg-cellar%2Fmatroska-test-files%2Fmaster%2Ftest_files%2Ftest5.mkv'
  play "$stream"
  sleep 20
  shot "$1-1-stream"
  sleep 3
  shot "$1-1-stream-later"
  if [ "${DEVICE:-phone}" = tv ]; then
    keys RIGHT
    sleep 1
    shot "$1-2-seek"
    sleep 9
    keys CENTER
    sleep 3
    shot "$1-3-paused"
    keys UP CENTER
    sleep 2
    shot "$1-4-more"
  else
    controls
    shot "$1-2-controls"
    sleep 5
    pause
    shot "$1-3-paused"
    tap_label 'گزینه‌های بیشتر'
    sleep 2
    shot "$1-4-more"
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  play "$tracks"
  for second in 8 11 14 17; do
    sleep 3
    shot "$1-5-tracks-$second"
  done
  if [ "${DEVICE:-phone}" = tv ]; then
    keys CENTER
    sleep 3
    keys DOWN DOWN RIGHT RIGHT
    sleep 1
    shot "$1-6-bar"
    keys CENTER
    sleep 2
    shot "$1-7-menu"
  else
    pause
    for menu in 'گزینه‌های بیشتر' 'سرعت پخش' 'کیفیت' 'زیرنویس'; do
      tap_label "$menu"
      sleep 2
      shot "$1-6-menu-$menu"
      adb shell input keyevent KEYCODE_BACK
      sleep 1
    done
    tap_wide 922 888
    sleep 4
    shot "$1-7-upright"
    tap_label 'زیرنویس'
    sleep 2
    shot "$1-7-upright-menu"
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  play 'https%3A%2F%2Ftest-streams.mux.dev%2Fnothing-here.mp4'
  sleep 25
  shot "$1-8-failed"
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  # A kind of stream that the Kotlin app does not know. It must say so, and not crash.
  play 'https%3A%2F%2Ftest-streams.mux.dev%2Fnothing-here.mpd'
  sleep 25
  shot "$1-9-other-kind"
}

# What the system knows of the film: "active 3 75 Title", with 2 for paused and 3 for playing or about to, and the seconds.
told() {
  timeout 20 adb shell dumpsys media_session | tr -d '\r' | awk -v package="$package" '
    /^ *Vispar com\.fazli/ { ours = 1 }
    ours && /active=/ { active = /active=true/ ? "active" : "off" }
    ours && /state=PlaybackState/ {
      match($0, /state=[A-Z]*\(?[0-9]+/); state = substr($0, RSTART, RLENGTH); gsub(/[^0-9]/, "", state)
      match($0, /position=[0-9]+/); at = int(substr($0, RSTART + 9, RLENGTH - 9) / 1000)
    }
    ours && /description=/ { sub(/.*description=/, ""); title = $0; exit }
    END { print (active ? active : "none"), state, at, title }'
}

small() {
  timeout 20 adb shell dumpsys activity activities | grep -qi 'mode=pinned'
}

# Notes what the system says and whether that is right. The pictures come first, so the run fails at its end.
wrong=0
expect() {
  local now place=large
  now=$(told)
  if small; then place=small; fi
  if [[ "$place $now" =~ $2 ]]; then
    echo "ok     $1: $place $now"
  else
    echo "WRONG  $1: $place $now (not $2)"
    wrong=$((wrong + 1))
  fi >>"$shots/told.txt"
  tail -1 "$shots/told.txt"
}

button() {
  # Android 10 has its own word for it.
  if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 31 ]; then adb shell media dispatch "$1"; else adb shell cmd media_session dispatch "$1"; fi
  sleep 2
}

home() {
  adb shell input keyevent KEYCODE_HOME
  sleep 5
}

# The app comes back to the front as it was left.
back_to_app() {
  adb shell monkey -p "$package" -c android.intent.category.LAUNCHER 1 >/dev/null
  sleep 5
}

# Opens a line of the menu of a paused film.
menu() {
  controls
  tap_label 'گزینه‌های بیشتر'
  sleep 2
  tap_label "$1"
  sleep 2
}

# The buttons of headphones and the small window, only in the Kotlin app. The film is a public one, as in watch().
window() {
  local series="vispar://player?type=serie&id=36609&s=0&e=0&title=Series&url=$stream"
  play "$stream"
  sleep 25
  expect 'plays' 'large active 3'
  button pause
  expect 'the button pauses' 'large active 2'
  button fast-forward
  button fast-forward
  expect 'the button goes on' 'large active 2 ([3-9][0-9]|1[0-9][0-9]) '
  menu 'تایمر خواب'
  shot "$1-1-timer"
  tap_label '۳۰ دقیقه'
  sleep 1
  controls
  tap_label 'گزینه‌های بیشتر'
  sleep 2
  shot "$1-2-more"
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  home
  expect 'a paused film does not shrink' 'large off 2'
  button play
  expect 'and does not play unseen' 'large off 2'
  back_to_app
  button play
  expect 'plays again' 'large active 3'
  home
  shot "$1-3-small"
  expect 'shrinks and goes on' 'small active 3'
  sleep 4
  shot "$1-3-small-later"
  button pause
  expect 'pauses there' 'small active 2'
  button play
  expect 'plays there' 'small active 3'
  adb shell input keyevent KEYCODE_SLEEP
  sleep 4
  expect 'the dark screen pauses' '(active|off) 2'
  button play
  sleep 2
  expect 'and no button plays in the dark' '(active|off) 2'
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell input keyevent 82
  sleep 3
  button play
  back_to_app
  shot "$1-4-large"
  expect 'grows again' 'large active 3'
  button pause
  menu 'پنجره‌ی کوچک'
  sleep 3
  shot "$1-5-by-menu"
  expect 'the menu shrinks a paused film' 'small active 2'
  back_to_app
  # Turned off in the settings of Android.
  adb shell appops set "$package" PICTURE_IN_PICTURE ignore
  home
  back_to_app
  button play
  home
  expect 'stops where the small window is not allowed' 'large off 2'
  adb shell appops set "$package" PICTURE_IN_PICTURE allow
  back_to_app
  adb shell input keyevent KEYCODE_BACK
  sleep 4
  button play
  expect 'nothing plays once the player is left' 'large none'

  follow "$series"
  sleep 25
  expect 'an episode' 'large active 3 .*Series|large active 3'
  button pause
  menu 'تایمر خواب'
  shot "$1-6-timer-episode"
  tap_label 'پایان این قسمت'
  button play
  # Until the controls are gone: a tap would only hide them.
  sleep 6
  controls
  tap_wide 945 737
  sleep 25
  shot "$1-7-ended"
  expect 'the timer keeps the next one away' 'large active 2'
  first=$(told | cut -d' ' -f4-)
  button play
  sleep 8
  controls
  tap_wide 945 737
  sleep 1
  home
  shot "$1-8-small-end"
  sleep 25
  shot "$1-9-small-next"
  expect 'the next one comes in the small window' 'small active'
  if [ "$first" = "$(told | cut -d' ' -f4-)" ]; then echo "WRONG  still $first" | tee -a "$shots/told.txt"; wrong=$((wrong + 1)); fi
  return $((wrong > 0))
}

# Waits until the timer has run out. The film is shorter than that, so it is taken back now and then.
asleep() {
  play "$stream"
  sleep 20
  button pause
  menu 'تایمر خواب'
  tap_label '۱۵ دقیقه'
  button play
  home
  expect 'plays in the small window' 'small active 3'
  for _ in 1 2; do
    sleep 400
    expect 'still plays' 'small active 3'
    for _ in $(seq 25); do adb shell cmd media_session dispatch rewind; done
    sleep 5
  done
  sleep 150
  shot "$1-1-stopped"
  expect 'the timer pauses' 'small active 2'
  return $((wrong > 0))
}

if [[ "${PART:-lists}" =~ ^(news|start)$ ]]; then own_server; fi
for app in expo kotlin; do
  [ -f "$apks/$app.apk" ] || continue
  for theme in ${THEMES:-dark light}; do
    adb shell cmd uimode night "$([ "$theme" = dark ] && echo yes || echo no)"
    adb install -r -g "$apks/$app.apk" >/dev/null
    adb logcat -c
    adb shell monkey -p "$package" -c "$([ "${DEVICE:-phone}" = tv ] && echo android.intent.category.LEANBACK_LAUNCHER || echo android.intent.category.LAUNCHER)" 1 >/dev/null
    sleep 5
    shot "$app-$theme-0-start"
    sleep 25
    shot "$app-$theme-1-home"
    if [ "${PART:-lists}" = titles ]; then
      titles "$app-$theme-title"
    elif [ "${PART:-lists}" = search ]; then
      search "$app-$theme-search"
    elif [ "${PART:-lists}" = player ]; then
      player "$app-$theme-player"
    elif [ "${PART:-lists}" = settings ]; then
      settings "$app-$theme-settings"
    elif [ "${PART:-lists}" = apps ]; then
      apps "$app-$theme-apps"
    elif [ "${PART:-lists}" = wide ]; then
      wide "$app-$theme-wide"
    elif [ "${PART:-lists}" = start ]; then
      start "$app-$theme-start"
    elif [ "${PART:-lists}" = news ]; then
      news "$app-$theme-news"
    elif [ "${PART:-lists}" = window ]; then
      window "$app-$theme-window" || failed=1
    elif [ "${PART:-lists}" = asleep ]; then
      asleep "$app-$theme-asleep" || failed=1
    elif [ "${PART:-lists}" = stall ]; then
      stall "$app-$theme-stall" || failed=1
    elif [ "${PART:-lists}" = watch ]; then
      watch "$app-$theme-watch"
    elif [ "${DEVICE:-phone}" = tv ]; then
      adb shell input keyevent KEYCODE_DPAD_DOWN
      sleep 2
      shot "$app-$theme-2-down"
      # Over the side bar to the films, where the first poster has the remote, and up to the filters.
      keys RIGHT UP UP UP UP UP UP DOWN CENTER
      sleep 8
      shot "$app-$theme-4-films"
      keys UP
      sleep 2
      keys CENTER
      sleep 3
      shot "$app-$theme-5-filters"
      adb shell input keyevent KEYCODE_BACK
      sleep 2
      keys DOWN DOWN DOWN
      sleep 2
      shot "$app-$theme-6-further"
    else
      for step in 2 3; do
        swipe_up
        shot "$app-$theme-$step-scrolled"
      done
      # The second tab, its filters, and one genre.
      tap 693 919
      sleep 6
      shot "$app-$theme-4-films"
      tap 870 149
      sleep 3
      shot "$app-$theme-5-filters"
      adb shell input keyevent KEYCODE_BACK
      sleep 2
      tap 380 149
      sleep 8
      shot "$app-$theme-6-genre"
      swipe_up
      shot "$app-$theme-7-further"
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
# A crash of either app, or a wrong answer, fails the run, after all the pictures are taken.
[ -z "${failed:-}" ] && ! find "$shots" -name '*-crash.log' -size +0 | grep -q .
