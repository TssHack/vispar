"""Exercise a release APK on a clean emulator with UI Automator and D-pad events."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=25)

def shell(*args):
    return adb('shell', *args).decode().strip()

def screen(name):
    Path(f'shots/{name}.png').write_bytes(adb('exec-out', 'screencap', '-p'))

def nodes():
    shell('uiautomator dump /sdcard/window.xml >/dev/null')
    data = adb('exec-out', 'cat', '/sdcard/window.xml')
    Path('shots/window.xml').write_bytes(data)
    return list(ET.fromstring(data).iter('node'))

def label(node):
    return node.get('content-desc') or node.get('text') or ''

def tap(node):
    x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    shell('input', 'tap', (x+right)//2, (y+bottom)//2)

def wait(*options, timeout=50):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        items = nodes()
        for item in items:
            if label(item) in options:
                print('Found', label(item), flush=True)
                return item
        offline = next((i for i in items if 'ادامه بدون اتصال' in label(i)), None)
        if offline is not None:
            tap(offline)
        elif any('Smoke' in label(i) for i in items):
            print([label(i) for i in items if label(i)], flush=True)
        else:
            shell('input keyevent KEYCODE_DPAD_CENTER' if tv else 'input tap 330 540; sleep 0.6; input tap 1080 540')
    raise AssertionError(options)

tv = os.environ['DEVICE'] == 'tv'
if not tv:
    shell('wm size 1080x2160')
    shell('wm density 320')
try:
    shell("am start -W -a android.intent.action.VIEW -d 'vispar://player?title=Smoke&url=https%3A%2F%2Ftest-streams.mux.dev%2Fx36xhzz%2Fx36xhzz.m3u8' com.fazli.vispar")
    # Pause before querying accessibility. UI Automator can take longer than the overlay timeout.
    time.sleep(17)
    screen('start')
    shell('input keyevent KEYCODE_DPAD_CENTER' if tv else 'input tap 330 540; sleep 0.6; input tap 1080 540')
    switch = wait('تغییر موتور به VLC', 'پخش با VLC', timeout=95)
    screen('system')
    tap(switch)
    time.sleep(8)
    screen('switched')
    play = wait('پخش', 'توقف')
    if label(play) == 'پخش':
        tap(play)
    time.sleep(9)
    screen('vlc')
    if tv:
        shell('input keyevent KEYCODE_DPAD_CENTER')
    else:
        shell('input tap 330 540; sleep 0.6; input tap 1080 540')
    wait('پخش', timeout=15)
    back = wait('تغییر موتور به پلیر ویسپار')
    screen('paused')
    if tv:
        shell('input keyevent KEYCODE_DPAD_UP')
        screen('focused')
        assert any(n.get('focused') == 'true' and label(n) for n in nodes())
    tap(back)
    wait('تغییر موتور به VLC')
    wait('پخش')
    screen('restored')
finally:
    screen('last')
    Path('shots/crash.log').write_bytes(adb('logcat', '-b', 'crash', '-d'))
    Path('shots/player.log').write_bytes(adb('logcat', '-d', 'ReactNativeJS:E', 'VLC:E', '*:S'))
