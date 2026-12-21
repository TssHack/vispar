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
PLAY = 'پخش'
REPLAY = 'پخش دوباره'
TIMELINE = 'نوار پیشرفت'
FILMS = 'فیلم‌ها'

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

def replay():
    """Seek close to the end, let the title finish and start it again."""
    x, y, right, bottom = bounds(wait(TIMELINE))
    shell('input', 'tap', x + (right-x)*99//100, (y+bottom)//2)
    tap(wait(PLAY))
    again = wait(REPLAY, timeout=90, reveal=False)
    screen('ended')
    tap(again)
    assert_motion('replay')
    pause()
    wait(PLAY, timeout=40)

def posters():
    """Posters of the film list on screen, by their size in dp: neither the side rail nor a button is this large."""
    dp = int(re.findall(r'\d+', shell('wm', 'density'))[-1]) / 160
    items = nodes()
    # The home page has posters too, and never went blank: count only under the title of the list.
    if not any(label(node) == FILMS for node in items):
        return []
    found = []
    for node in items:
        x, y, right, bottom = bounds(node)
        if node.get('focusable') == 'true' and label(node) and 90 <= (right-x)/dp <= 260 and (bottom-y)/dp >= 120:
            found.append(node)
    return found

def film_list():
    """The TV fork once gave every list no height, so the film list was blank (#52)."""
    print(shell(f"am start -W -a android.intent.action.VIEW -d 'vispar://movies' -n {PACKAGE}/.MainActivity"))
    deadline = time.monotonic() + 90
    while len(posters()) < 4:
        if time.monotonic() > deadline:
            screen('films')
            seen = [label(n) for n in nodes() if label(n)]
            raise AssertionError(f'No posters in the film list. An error or offline text here means the catalogue was out of reach: {seen}')
        time.sleep(2)
    screen('films')
    for _ in range(4):
        cards = posters()
        if any(card.get('focused') == 'true' for card in cards):
            print('Film list:', len(cards), 'posters, one has the focus. Sizes:', sorted({bounds(c)[2]-bounds(c)[0] for c in cards}), flush=True)
            return
        shell('input keyevent KEYCODE_DPAD_DOWN')
        time.sleep(2)
    raise AssertionError('The remote cannot reach a poster')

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
    play = wait(PLAY, timeout=95)
    screen('paused-start')
    # One engine, never named: no control offers another.
    assert not any('موتور' in label(n) for n in nodes()), 'An engine choice is still on screen'
    tap(play)
    time.sleep(9)
    assert_motion('playing')
    pause()
    wait(PLAY, timeout=40)
    if not tv:
        replay()
    screen('paused')
    if tv:
        shell('input keyevent KEYCODE_DPAD_UP')
        screen('focused')
        assert any(n.get('focused') == 'true' and label(n) for n in nodes())
        film_list()
finally:
    screen('last')
    Path('shots/crash.log').write_bytes(adb('logcat', '-b', 'crash', '-d'))
    Path('shots/player.log').write_bytes(adb('logcat', '-d', 'ReactNativeJS:E', 'ExpoVideo:V', 'VLC:W', '*:S'))
    for image_path in Path('shots').glob('*.png'):
        with Image.open(image_path) as shot:
            shot.thumbnail((840, 480))
            shot.convert('RGB').save(image_path.with_suffix('.jpg'))
        image_path.unlink()
