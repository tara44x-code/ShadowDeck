"""Drives the real APK on an emulator: install, add a game, fetch a cover, open every screen, launch."""
import os, re, subprocess, sys, time
from xml.etree import ElementTree

PKG = 'com.shadowdk'
os.makedirs('shots', exist_ok=True)

def sh(*args, check=True, timeout=180):
    r = subprocess.run(['adb', *args], capture_output=True, timeout=timeout)
    if check and r.returncode: raise SystemExit(f'adb {args}: {r.stderr.decode()}')
    return r.stdout

def shot(name):
    time.sleep(1.2)
    if name == 'FAILED':
        print(sh('logcat', '-d', '-b', 'crash', check=False).decode('utf8', 'ignore')[-7000:])
        print(sh('logcat', '-d', '-t', '150', check=False).decode('utf8', 'ignore')[-7000:])
    open(f'shots/{name}.png', 'wb').write(sh('exec-out', 'screencap', '-p'))

def nodes():
    for _ in range(6):
        # A failed dump (moving progress ring) must not leave the previous screen behind.
        sh('shell', 'rm', '-f', '/sdcard/ui.xml', check=False)
        sh('shell', 'uiautomator', 'dump', '/sdcard/ui.xml', check=False)
        x = sh('shell', 'cat', '/sdcard/ui.xml', check=False).decode('utf8', 'ignore')
        if '<node' in x: break
        time.sleep(1)
    out = []
    try: tree = ElementTree.fromstring(x[x.index('<?xml'):x.rindex('>') + 1])
    except (ValueError, ElementTree.ParseError): return out  # The dump was cut off; whoever waits asks again.
    for n in tree.iter('node'):
        out.append((n.get('text', ''), n.get('content-desc', ''), list(map(int, re.findall(r'\d+', n.get('bounds', '[0,0][0,0]'))))))
    return out

def find(text, exact=True):
    for t, d, b in nodes():
        if (t == text or d == text) if exact else (text in t or text in d): return b

def wait(text, seconds=30, exact=True):
    end = time.time() + seconds
    while time.time() < end:
        b = find(text, exact)
        if b: return b
        time.sleep(1.5)
    shot('FAILED')
    print([n[0] or n[1] for n in nodes() if n[0] or n[1]])
    raise SystemExit(f'"{text}" did not appear')

def tap(text, seconds=30, exact=True):
    b = wait(text, seconds, exact)
    sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    time.sleep(1)

def scroll_to(text, exact=True):
    for _ in range(12):
        b = find(text, exact)
        if b and b[3] - b[1] > 20: return b
        sh('shell', 'input', 'swipe', '800', '700', '800', '350', '400')
        time.sleep(.6)
    shot('FAILED'); raise SystemExit(f'"{text}" not found by scrolling')

def no_crash(where):
    log = sh('logcat', '-d', '-b', 'crash').decode('utf8', 'ignore')
    # Box64 is an ARM Linux program: the emulator's translator refuses it. ci/wine-smoke.sh covers it on real ARM64.
    log = '\n'.join(l for l in log.splitlines() if 'ndk_translation_program_runner' not in l)
    if PKG in log:
        print(log[-6000:]); shot('CRASH'); raise SystemExit('Crash: ' + where)

sh('root', check=False); time.sleep(3); sh('wait-for-device')
print('network at start:', sh('shell', 'ping -c 1 -W 5 api.github.com 2>&1 | head -2', check=False).decode().strip())
sh('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
sh('shell', 'wm', 'density', '240')
print(sh('shell', 'getprop', 'ro.product.cpu.abilist').decode())
sh('shell', 'mkdir', '-p', "'/sdcard/Download/Darksiders II Deathinitive Edition'")
open('sample/dx.exe', 'wb').write(open('sample/game.exe', 'rb').read() + b'\0D3D9.dll\0d3d11.dll\0')
sh('push', 'sample/dx.exe', '/sdcard/Download/Darksiders II Deathinitive Edition/Darksiders2.exe')
sh('push', 'sample/game.exe', '/sdcard/Download/Darksiders II Deathinitive Edition/trainer.exe')
sh('shell', 'mkdir', '-p', "'/sdcard/Download/Tomb Raider GOTY'")
sh('push', 'sample/game.exe', '/sdcard/Download/Tomb Raider GOTY/TombRaider.exe')
print(sh('install', '-g', 'forged/ShadowDeck.apk', timeout=400).decode())
sh('logcat', '-c')
sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity')
time.sleep(5); shot('01-first-run'); no_crash('start')
for _ in range(80):
    if sh('shell', f'ls /data/data/{PKG}/files/rootfs/.winlator/.rfs_version', check=False).strip(): break
    time.sleep(3)
else: shot('FAILED'); raise SystemExit('System files were not installed')
time.sleep(2); shot('02-empty-library')
left = sh('shell', f'grep -rlF /data/data/com.winlator /data/data/{PKG}/files/rootfs | head', check=False).decode().strip()
print('old paths:', left or 'none')
if left: raise SystemExit('Old paths left in rootfs')

tap('Add game')
wait('Darksiders II Deathinitive Edition'); shot('03-picker')
tap('Darksiders II Deathinitive Edition'); tap('Darksiders2.exe')
wait('OK'); shot('04-name')
b = [n for n in nodes() if n[0] == 'Darksiders II Deathinitive Edition' or 'Notepad' in n[0] or 'Wine' in n[0]]
print('suggested name:', b)
tap('OK')
wait('Games: 1', 120); no_crash('add game'); shot('05-library')
# First tap chooses, second tap would start; each effect must show on the chosen cover.
def card():
    b = wait('Play Darksiders II Deathinitive Edition'); sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(1)
def in_game(): return 'XServerDisplayActivity' in sh('shell', 'dumpsys activity activities | grep -i ResumedActivity', check=False).decode()
def menu(item):
    sh('shell', 'input', 'tap', '40', '80' ); time.sleep(1.5)
    if not find(item): sh('shell', 'input', 'swipe', '2', '500', '700', '500', '250'); time.sleep(1.5)
    tap(item)
menu('Appearance'); wait('Green smoke'); scroll_to('My pointers')
# Real files through the system's picker: an own wallpaper and a pack of own pointers.
import struct, zipfile
from PIL import Image, ImageDraw
def cur(draw, hot=(2, 2), side=48):
    im = Image.new('RGBA', (side, side)); draw(ImageDraw.Draw(im)); px = im.load()
    body = struct.pack('<IiiHHIIiiII', 40, side, side * 2, 1, 32, 0, 0, 0, 0, 0, 0) + b''.join(bytes((px[x, y][2], px[x, y][1], px[x, y][0], px[x, y][3])) for y in range(side - 1, -1, -1) for x in range(side)) + b'\0' * (((side + 31) // 32) * 4 * side)
    return struct.pack('<HHH', 0, 2, 1) + struct.pack('<BBBBHHII', side, side, 0, 0, hot[0], hot[1], len(body), 22) + body
def chunk(name, data): return name + struct.pack('<I', len(data)) + data + b'\0' * (len(data) % 2)
arrow = cur(lambda d: d.polygon([(2, 2), (2, 40), (14, 30), (34, 30)], fill=(255, 0, 200, 255), outline=(255, 255, 0, 255)))
spin = [chunk(b'icon', cur(lambda d: d.pieslice([6, 6, 42, 42], k * 90, k * 90 + 200, fill=(0, 160, 255, 255)), (24, 24))) for k in range(4)]
ani = b'ACON' + chunk(b'anih', struct.pack('<9I', 36, 4, 4, 0, 0, 0, 0, 8, 1)) + chunk(b'LIST', b'fram' + b''.join(spin))
with zipfile.ZipFile('mypointers.zip', 'w') as z:
    z.writestr('pack/first.cur', arrow); z.writestr('pack/second.ani', chunk(b'RIFF', ani)); z.writestr('pack/install.inf', '[Strings]\r\npointer = "first.cur"\r\nbusy = "second.ani"\r\n')
# Mouse effects in the usual form: a script (never run) beside its pictures. Slow pictures, so that a screenshot catches them.
script = r"""TRAIL_ON := true ; comment
TRAIL_ONLY_ARROW := true
TRAIL_SPACING := 14
FX := A_ScriptDir "\fx\"
STAR := Seq("star", 3)
DUST := Seq("dust", 3)
BOOM := Seq("boom", 4)
~LButton:: Click3(BOOM, 900)
~RButton:: Click3(BOOM, 900)
        k := Mod(nTrail, 2)
        frames := (k = 0) ? STAR : DUST
        vy := (frames = STAR) ? -Random(10, 20) / 10 : Random(4, 14) / 10
        PlayFx(frames, 990, x + 8 + Random(-5, 5), y + 12 + Random(-5, 5), Random(-14, 14) / 10, vy, false)
"""
import io
def png(color, side):
    im = Image.new('RGBA', (side, side)); ImageDraw.Draw(im).ellipse([2, 2, side - 3, side - 3], fill=color); out = io.BytesIO(); im.save(out, 'PNG'); return out.getvalue()
with zipfile.ZipFile('mypointers.zip', 'a') as z:
    z.writestr('pack/Effects/MyEffects.ahk', script.replace('\n', '\r\n'))
    for name, count, side, color in (('star', 3, 30, (255, 220, 0, 230)), ('dust', 3, 24, (0, 255, 160, 230)), ('boom', 4, 150, (255, 80, 0, 160))):
        for k in range(count): z.writestr(f'pack/Effects/fx/{name}{k + 1:02}.png', png(color, side))
Image.radial_gradient('L').resize((1600, 1000)).convert('RGB').point(lambda v: min(255, v + 40)).save('mywall.png')
for f in ('mypointers.zip', 'mywall.png'):
    sh('push', f, '/sdcard/Download/' + f); sh('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file:///sdcard/Download/' + f)
def choose_file(name):
    time.sleep(4); shot('75-picker-' + name)
    # Shown as "name, size, time" in tiles and as the bare name in lists.
    look = lambda: find(name + ', ', exact=False) or find(name)
    if not look(): tap('Show roots'); time.sleep(2); tap('Downloads'); time.sleep(4)
    b = look()
    if not b: shot('FAILED'); raise SystemExit(name + ' is not in the picker: ' + str([n[:2] for n in nodes()]))
    for attempt in range(5):
        print('picker', name, b, sh('shell', 'dumpsys activity activities | grep -i ResumedActivity', check=False).decode().split()[-2:])
        x, y = (b[0] + b[2]) // 2, b[1] + (b[3] - b[1]) * (2 if attempt % 2 else 3) // 4
        sh('shell', 'input', 'tap', str(x), str(y)); time.sleep(4)
        if not find('Show roots'): return
        # This list only takes a finger: "input tap" does not say what touched. The emulator's own touch screen does.
        print(sh('emu', 'event', 'mouse', str(x), str(y), '0', '1', check=False).decode().strip()); time.sleep(.1); sh('emu', 'event', 'mouse', str(x), str(y), '0', '0', check=False); time.sleep(4)
        if not find('Show roots'): return
        if attempt >= 1:
            sh('shell', 'input', 'keyevent', *['DPAD_DOWN'] * 6, 'ENTER'); time.sleep(4)
        if not find('Show roots'): return
        b = look() or b; shot(f'78-picker-{attempt}')
scroll_to('My pointers')
tap('My pointers'); choose_file('mypointers.zip'); wait('My pointers', 40); time.sleep(3); shot('77-own-pointers'); no_crash('own pointers')
pointers = sh('shell', f'ls /data/data/{PKG}/files/pointers').decode().split(); print('pointers', pointers)
if pointers != ['0.pointer', '3.pointer']: raise SystemExit('The own pointers were not taken')
effects = sh('shell', f'ls /data/data/{PKG}/files/pointer-effects').decode().split(); print('effects', effects)
if len(effects) != 11: raise SystemExit('The mouse effects were not taken')
scroll_to('Trail behind the pointer'); time.sleep(1); b = wait('Move your finger here, then tap'); middle = (b[1] + b[3]) // 2
sh('shell', 'input', 'swipe', str(b[0] + 80), str(middle - 30), str(b[2] - 200), str(middle + 30), '700'); sh('shell', 'input', 'tap', str(b[2] - 140), str(middle)); shot('79-effects-pad'); no_crash('mouse effects')
sh('shell', 'am', 'force-stop', PKG)
def overlay(tag):
    path = sh('shell', f'ls /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode().strip()
    q = path.replace(' ', '\\ ')
    sh('shell', f'am start -n {PKG}/com.winlator.XServerDisplayActivity --ei container_id 1 --es shortcut_path {q} --ez ui_test true')
    time.sleep(8); no_crash('overlay'); shot(f'{tag}-overlay')

overlay('30')
tap('Quick menu'); wait('Trainer'); shot('31-quick-top'); no_crash('quick menu')
tap('45'); time.sleep(1)
def panel_to(text):
    for _ in range(24):
        b = find(text)
        if b and b[3] - b[1] > 20: return b
        # Slowly, so that nothing flies past.
        sh('shell', 'input', 'swipe', '300', '750', '300', '480', '900'); time.sleep(.6)
    shot('FAILED'); raise SystemExit(text + ' not in quick menu')
tap('Close'); time.sleep(1); shot('37-gyro-button')
# Mouse effects and macros in the running game.
W, H = Image.open('shots/37-gyro-button.png').size
sh('shell', 'input', 'swipe', str(int(W * .42)), str(int(H * .55)), str(int(W * .62)), str(int(H * .8)), '600'); shot('79a-effects-trail'); sh('shell', 'input', 'tap', str(W // 2), str(int(H * .7))); shot('79b-effects-game'); no_crash('effects in the game')
tap('Quick menu'); time.sleep(1); panel_to('Strong'); tap('Strong'); tap('Close'); time.sleep(2)
sh('shell', 'input', 'swipe', str(int(W * .42)), str(int(H * .55)), str(int(W * .62)), str(int(H * .8)), '600'); shot('79c-sharp-trail'); sh('shell', 'input', 'tap', str(W // 2), str(int(H * .7))); shot('79d-sharp-click')
tap('Quick menu'); time.sleep(1); panel_to('New macro'); tap('New macro'); wait('What it does'); shot('82-macro-dialog')
tap('Combo'); tap('X'); tap('Y'); time.sleep(1); shot('83-macro-combo'); tap('Save'); time.sleep(1); shot('84-macro-list'); no_crash('macro dialog')
panel_to('Record a combo by hand'); tap('Record a combo by hand'); time.sleep(2); shot('85-macro-recording')
# The new button plays X and Y, and the recorder hears both.
sh('shell', 'input', 'tap', str(int(W * .32)), str(int(H * .26))); time.sleep(1.5); sh('shell', 'input', 'tap', str(W // 2), '42'); wait('Recorded: 2 presses', exact=False); shot('86-macro-recorded'); tap('Save'); time.sleep(1)
tap('Quick menu'); time.sleep(1); panel_to('Move macro buttons'); tap('Move macro buttons'); time.sleep(1)
sh('shell', 'input', 'swipe', str(int(W * .32)), str(int(H * .26)), str(int(W * .5)), str(int(H * .5)), '600'); time.sleep(1); shot('87-macro-moving'); tap('Quick menu'); time.sleep(1); shot('88-macro-moved'); no_crash('macros')
entry = sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode(); print(entry)
macros = __import__('json').loads(entry.split('macros=')[1].split('\n')[0]); print('macros', macros)
if len(macros) != 2 or macros[0]['keys'] != 'GAMEPAD_BUTTON_X GAMEPAD_BUTTON_Y' or not macros[1]['steps'].startswith('GAMEPAD_BUTTON_X,100,0 GAMEPAD_BUTTON_X,0,') or abs(macros[0]['x'] - .5) > .04: raise SystemExit('Macros were not saved as made')
print('QUICK PASSED')
print(sh('shell', 'logcat -d -s ShadowDeck', check=False).decode()[-5000:])
