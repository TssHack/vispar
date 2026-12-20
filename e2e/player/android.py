"""Exercise a release APK on a clean emulator with UI Automator and D-pad events."""
import os
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image, ImageChops, ImageStat

def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=25)

def shell(*args):
    return adb('shell', *args).decode().strip()

def screen(name):
    data = adb('exec-out', 'screencap', '-p')
    Path(f'shots/{name}.png').write_bytes(data)
    return struct.unpack('>II', data[16:24])

def pause():
    if tv:
        shell('input keyevent KEYCODE_DPAD_CENTER')
    else:
        shell(f'input tap {width//5} {height//2}; sleep 0.65; input tap {width//2} {height//2}')
    time.sleep(1)

def nodes():
    # Never read the previous screen if UI Automator times out during animation.
    name = f'/sdcard/window-{time.monotonic_ns()}.xml'
    if 'dumped to' not in shell('uiautomator', 'dump', name):
        return []
    data = adb('exec-out', 'cat', name)
    Path('shots/window.xml').write_bytes(data)
    return list(ET.fromstring(data).iter('node'))

def assert_motion(engine):
    previous = None
    for index in range(6):
        time.sleep(3)
        name = f'{engine}-{index}'
        w, h = screen(name)
        # Ignore the timeline, center spinner, outer system bars and title.
        with Image.open(f'shots/{name}.png') as image:
            frame = image.crop((w//8, h//3, w//4, 2*h//3)).convert('RGB')
            print('Frame', index, ImageStat.Stat(frame).mean, flush=True)
            if max(ImageStat.Stat(frame).mean) < 12:
                continue
            if previous is not None:
                delta = ImageStat.Stat(ImageChops.difference(frame, previous)).mean
                if max(delta) > 4:
                    print('Decoded frames changed', delta, flush=True)
                    return
            previous = frame
    pause()
    print([label(n) for n in nodes() if label(n)], flush=True)
    raise AssertionError(f'No moving picture from {engine}')

def label(node):
    return node.get('content-desc') or node.get('text') or ''

def tap(node):
    x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    shell('input', 'tap', (x+right)//2, (y+bottom)//2)

def wait(*options, timeout=50):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        items = nodes()
        if not items:
            continue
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
            pause()
    raise AssertionError(options)

tv = os.environ['DEVICE'] == 'tv'
if not tv:
    shell('wm size 1080x2160')
    shell('wm density 320')
try:
    print(shell("am start -W -a android.intent.action.VIEW -d 'vispar://player?title=Smoke&url=https%3A%2F%2Ftest-streams.mux.dev%2Fx36xhzz%2Fx36xhzz.m3u8' -n com.fazli.vispar/.MainActivity"))
    # Pause before querying accessibility. UI Automator can take longer than the overlay timeout.
    time.sleep(17)
    width, height = screen('start')
    pause()
    switch = wait('تغییر موتور به VLC', 'پخش با VLC', timeout=95)
    screen('system')
    tap(switch)
    time.sleep(8)
    screen('switched')
    wait('تغییر موتور به پلیر ویسپار')
    tap(wait('پخش'))
    time.sleep(9)
    assert_motion('vlc')
    pause()
    wait('پخش', timeout=15)
    back = wait('تغییر موتور به پلیر ویسپار')
    screen('paused')
    if tv:
        shell('input keyevent KEYCODE_DPAD_UP')
        screen('focused')
        assert any(n.get('focused') == 'true' and label(n) for n in nodes())
    tap(back)
    wait('تغییر موتور به VLC')
    play = wait('پخش')
    screen('restored')
    if not tv:
        tap(play)
        time.sleep(8)
        assert_motion('system')
        print([line.strip() for line in shell('dumpsys activity activities').splitlines() if 'pictureinpicture' in line.lower()][:10])
        print(shell('cmd appops get com.fazli.vispar PICTURE_IN_PICTURE'))
        shell('input keyevent KEYCODE_HOME')
        # Launcher transitions and orientation changes can take several seconds.
        pinned = False
        for _ in range(12):
            time.sleep(1)
            tasks = shell('dumpsys activity activities')
            lines = [line for line in tasks.splitlines() if 'com.fazli.vispar' in line and 'Task{' in line]
            print(lines[:1], flush=True)
            if any('mode=pinned' in line for line in lines):
                pinned = True
                break
        time.sleep(2)
        screen('home')
        assert pinned, 'The system player did not enter picture-in-picture'
        shell('am start -n com.fazli.vispar/.MainActivity')
        time.sleep(3)
        screen('foreground')
finally:
    screen('last')
    Path('shots/crash.log').write_bytes(adb('logcat', '-b', 'crash', '-d'))
    Path('shots/player.log').write_bytes(adb('logcat', '-d', 'ReactNativeJS:E', 'VLC:W', '*:S'))
    for image_path in Path('shots').glob('*.png'):
        with Image.open(image_path) as shot:
            shot.thumbnail((840, 480))
            shot.convert('RGB').save(image_path.with_suffix('.jpg'))
        image_path.unlink()
