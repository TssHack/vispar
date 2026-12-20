"""Exercise a release APK on a clean emulator with UI Automator and D-pad events."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from io import BytesIO
from pathlib import Path
from PIL import Image, ImageChops, ImageStat

PACKAGE = 'com.fazli.vispar'
TO_VLC = 'تغییر موتور به VLC'
TO_SYSTEM = 'تغییر موتور به پلیر ویسپار'
PLAY = 'پخش'
REPLAY = 'پخش دوباره'
TIMELINE = 'نوار پیشرفت'

def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=25)

def shell(*args):
    return adb('shell', *args).decode().strip()

def screen(name):
    data = adb('exec-out', 'screencap', '-p')
    Path(f'shots/{name}.png').write_bytes(data)
    return Image.open(BytesIO(data)).convert('RGB')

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

def label(node):
    return node.get('content-desc') or node.get('text') or ''

def bounds(node):
    return tuple(map(int, re.findall(r'\d+', node.get('bounds'))))

def tap(node):
    x, y, right, bottom = bounds(node)
    shell('input', 'tap', (x+right)//2, (y+bottom)//2)

def assert_motion(name, box=None):
    """Compare real pixels. A playback clock keeps moving over a black or frozen picture."""
    previous = None
    for index in range(6):
        time.sleep(3)
        image = screen(f'{name}-{index}')
        w, h = image.size
        # Ignore the timeline, center spinner, outer system bars and title.
        frame = image.crop(box or (w//8, h//3, w//4, 2*h//3))
        print('Frame', name, index, ImageStat.Stat(frame).mean, flush=True)
        if max(ImageStat.Stat(frame).mean) < 12:
            continue
        if previous is not None:
            delta = ImageStat.Stat(ImageChops.difference(frame, previous)).mean
            if max(delta) > 4:
                print('Decoded frames changed', name, delta, flush=True)
                return
        previous = frame
    raise AssertionError(f'No moving picture from {name}')

def wait(*options, timeout=50, reveal=True):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        items = nodes()
        if not items:
            continue
        for item in items:
            # React Native appends the value of an adjustable control to its label.
            if label(item).split(',')[0] in options:
                print('Found', label(item), flush=True)
                return item
        offline = next((i for i in items if 'ادامه بدون اتصال' in label(i)), None)
        if offline is not None:
            tap(offline)
        elif any('Smoke' in label(i) for i in items):
            print([label(i) for i in items if label(i)], flush=True)
        elif reveal:
            pause()
    raise AssertionError(options)

def pinned():
    """Bounds of the app's picture-in-picture window, or None while it is fullscreen or hidden."""
    inside = False
    for line in shell('dumpsys activity activities').splitlines():
        if 'Task{' in line:
            inside = PACKAGE in line and 'mode=pinned' in line
        match = re.search(r'mBounds=Rect\((-?\d+), (-?\d+) - (-?\d+), (-?\d+)\)', line)
        if inside and match:
            return tuple(map(int, match.groups()))
    return None

def until(check, message, timeout=15):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = check()
        if result:
            return result
        time.sleep(0.5)
    raise AssertionError(message)

def replay():
    """Seek close to the end in VLC, let the title finish and start it again."""
    x, y, right, bottom = bounds(wait(TIMELINE))
    shell('input', 'tap', x + (right-x)*99//100, (y+bottom)//2)
    tap(wait(PLAY))
    again = wait(REPLAY, timeout=90, reveal=False)
    screen('ended')
    tap(again)
    assert_motion('replay')
    pause()
    wait(PLAY, timeout=40)

def picture_in_picture():
    # Release builds shorten the class name, so recognize its <class>_<uuid> tag. Without this
    # fragment expo-video has no activity and cannot enter picture-in-picture.
    helper = bool(re.search(r'mTag=\w+_[0-9a-f]{8}-[0-9a-f-]{27}', shell(f'dumpsys activity {PACKAGE}/.MainActivity')))
    print('expo-video attached to the activity:', helper, shell(f'cmd appops get {PACKAGE} PICTURE_IN_PICTURE'))
    shell('input keyevent KEYCODE_HOME')
    until(pinned, 'The system player did not enter picture-in-picture')
    # The window keeps moving while the launcher rotates back to portrait.
    time.sleep(3)
    x, y, right, bottom = pinned()
    w, h = right-x, bottom-y
    assert_motion('pip', (x+w//5, y+h//5, right-w//5, bottom-h//5))
    # Pausing inside the window must not stop the app from getting its own layout back.
    shell('cmd media_session dispatch pause')
    time.sleep(2)
    assert pinned(), 'Pausing closed picture-in-picture'
    shell(f'am start -n {PACKAGE}/.MainActivity')
    until(lambda: not pinned(), 'The player did not leave picture-in-picture')
    play = wait(PLAY, timeout=40)
    screen('foreground')
    tap(play)
    assert_motion('restored-fullscreen')

tv = os.environ['DEVICE'] == 'tv'
if not tv:
    shell('wm size 1080x2160')
    shell('wm density 320')
try:
    print(shell(f"am start -W -a android.intent.action.VIEW -d 'vispar://player?title=Smoke&url=https%3A%2F%2Ftest-streams.mux.dev%2Fx36xhzz%2Fx36xhzz.m3u8' -n {PACKAGE}/.MainActivity"))
    # Pause before querying accessibility. UI Automator can take longer than the overlay timeout.
    time.sleep(17)
    width, height = screen('start').size
    pause()
    switch = wait(TO_VLC, 'پخش با VLC', timeout=95)
    screen('system')
    tap(switch)
    time.sleep(8)
    screen('switched')
    wait(TO_SYSTEM)
    tap(wait(PLAY))
    time.sleep(9)
    assert_motion('vlc')
    pause()
    wait(PLAY, timeout=40)
    if not tv:
        replay()
    back = wait(TO_SYSTEM)
    screen('paused')
    if tv:
        shell('input keyevent KEYCODE_DPAD_UP')
        screen('focused')
        assert any(n.get('focused') == 'true' and label(n) for n in nodes())
    tap(back)
    wait(TO_VLC)
    play = wait(PLAY)
    screen('restored')
    tap(play)
    time.sleep(8)
    assert_motion('system')
    if not tv:
        picture_in_picture()
finally:
    screen('last')
    Path('shots/crash.log').write_bytes(adb('logcat', '-b', 'crash', '-d'))
    Path('shots/player.log').write_bytes(adb('logcat', '-d', 'ReactNativeJS:E', 'ExpoVideo:V', 'VLC:W', '*:S'))
    for image_path in Path('shots').glob('*.png'):
        with Image.open(image_path) as shot:
            shot.thumbnail((840, 480))
            shot.convert('RGB').save(image_path.with_suffix('.jpg'))
        image_path.unlink()
