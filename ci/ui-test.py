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
print(sh('install', '-g', 'Old.apk', timeout=400).decode())
sh('shell', 'appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow')
# Shared runners often hit GitHub's hourly limit for anonymous requests, and a fresh emulator is slow, so both get retries.
import urllib.request, urllib.error
def anonymous_api():
    try: return urllib.request.urlopen('https://api.github.com/repos/tara44x-code/ShadowDeck/releases', timeout=20).status
    except urllib.error.HTTPError as e: return e.code
    except Exception as e: return str(e)
answers = []
for attempt in range(8):
    answers.append(anonymous_api()); print('GitHub answers this runner with', answers[-1])
    sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity')
    end = time.time() + 60
    while time.time() < end and not find('Version', exact=False): time.sleep(2)
    if find('Version', exact=False): break
    # An answer that comes late still opens the dialog. Closing the app then would lose it: Old.apk asks once a day.
    end = time.time() + 60
    while time.time() < end and not find('Version', exact=False): time.sleep(3)
    if find('Version', exact=False): break
    shot('00-no-offer'); print('emulator network:', sh('shell', 'ping -c 1 -W 5 api.github.com 2>&1 | head -2; getprop net.dns1; date', check=False).decode().strip())
    # The emulator now and then comes up without a working network.
    for state in ('disable', 'enable'): sh('shell', f'svc wifi {state}; svc data {state}', check=False); time.sleep(6)
    sh('shell', 'pm', 'clear', PKG); sh('shell', 'appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow')
    # Clearing takes the permissions too, and Android's question would lie over the offer.
    for right in ('READ', 'WRITE'): sh('shell', 'pm', 'grant', PKG, f'android.permission.{right}_EXTERNAL_STORAGE')
# Only a runner that GitHub kept refusing may go on without the offer: the app shares its address and its limit.
refused = sum(x in (403, 429) for x in answers) >= 4 and not find('Version', exact=False)
if refused: print('SKIPPED: update offer, GitHub refused this runner', len(answers), 'times')
else:
    wait('Version', 5, exact=False); shot('00a-update-offer')
    for attempt in range(4):
        tap('Update'); time.sleep(4)
        if not find('Later'): break
    shot('00b-update-download')
    end = time.time() + 400
    while time.time() < end:
        texts = [n[0] for n in nodes()]
        if any('install an update' in t or 'want to install' in t for t in texts): break
        time.sleep(3)
    else: shot('FAILED'); raise SystemExit('Installer did not open: ' + str(texts))
    print('installer:', [t for t in texts if t]); shot('00c-update-installer'); no_crash('updater')
    sh('shell', 'input', 'keyevent', 'BACK'); sh('shell', 'am', 'force-stop', PKG)
sh('shell', 'am', 'force-stop', PKG)
# Installing the new build over the old one must keep working, like it will for users.
print(sh('install', '-r', '-g', 'ShadowDeck.apk', timeout=400).decode())
# The old signing key is public. Once this version is installed, nothing signed with that key alone may replace it.
forged = subprocess.run(['adb', 'install', '-r', 'forged/ShadowDeck.apk'], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=400).stdout.decode(); print('forged update:', forged.strip()[-300:])
if 'Success' in forged or 'UPDATE_INCOMPATIBLE' not in forged: raise SystemExit('A forged update was not refused')
print(sh('install', '-r', 'ShadowDeck.apk', timeout=400).decode())
print(sh('shell', f'dumpsys package {PKG} | grep versionName').decode())
sh('logcat', '-c')
sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity')
time.sleep(5); shot('01-first-run'); no_crash('start')
for _ in range(80):
    if sh('shell', f'ls /data/data/{PKG}/files/rootfs/.winlator/.rfs_version', check=False).strip(): break
    time.sleep(3)
else: shot('FAILED'); raise SystemExit('System files were not installed')
time.sleep(2); shot('02-empty-library')
for i in range(4): time.sleep(2); shot(f'02{"bcde"[i]}-empty-library')
no_crash('scene')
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
for _ in range(20):
    c = sh('shell', f'ls -la /data/data/{PKG}/files/covers', check=False).decode()
    if '.jpg' in c: break
    time.sleep(2)
print(c); shot('06-cover-auto')
print(sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode())
print(sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.container', check=False).decode())

# First tap chooses, second tap would start; each effect must show on the chosen cover.
def card():
    b = wait('Play Darksiders II Deathinitive Edition'); sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(1)
def in_game(): return 'XServerDisplayActivity' in sh('shell', 'dumpsys activity activities | grep -i ResumedActivity', check=False).decode()
card(); wait('Tap again to play')
if in_game(): raise SystemExit('One tap started the game')
time.sleep(5); shot('60-chosen-smoke'); no_crash('cover effect')

tap('Settings'); wait('Performance mode'); shot('07-settings-top')
tap('Maximum'); shot('08-mode-max')
scroll_to('Touch controls'); shot('09-settings-controls')
scroll_to('Search online'); shot('10-settings-cover')
tap('Search online')
wait('Tap the right game:', 40); time.sleep(3); shot('11-cover-search')
b = nodes(); print([n[0] for n in b if 'Darksiders' in n[0]])
hit = [n for n in b if n[0].startswith('Darksiders')]
x = hit[-1][2]; sh('shell', 'input', 'tap', str((x[0] + x[2]) // 2), str((x[1] + x[3]) // 2))
wait('Games: 1', 40); time.sleep(3); shot('12-cover-chosen'); no_crash('cover')
if '.jpg' not in sh('shell', f'ls /data/data/{PKG}/files/covers').decode(): raise SystemExit('Cover was not saved')

tap('Settings'); wait('Performance mode'); scroll_to('DirectX 12'); scroll_to('This game knows DirectX: 9, 11')
extra = lambda: sh('shell', f'grep -h "^directx=" /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop', check=False).decode().strip()
tap('DirectX 12'); assert extra() == '', 'a version the game lacks was accepted: ' + extra()
tap('DirectX 11'); assert extra() == 'directx=11', 'DirectX choice not saved: ' + extra()
shot('dx-choice'); no_crash('directx')
scroll_to('Move and resize buttons for this game')
tap('Move and resize buttons for this game'); time.sleep(4); shot('13-controls-editor'); no_crash('controls editor')
sh('shell', 'input', 'keyevent', 'BACK'); wait('Games: 1')
tap('Settings'); wait('Performance mode'); tap('Balanced')
scroll_to('While aiming'); shot('13b-gyro-trainer'); tap('While aiming'); time.sleep(1); shot('13c-gyro')
scroll_to('Choose trainer'); tap('Choose trainer'); wait('Choose the trainer\'s .exe file'); tap('Darksiders II Deathinitive Edition'); tap('trainer.exe'); wait('Performance mode'); scroll_to('Start with the game'); shot('13d-trainer')
scroll_to('Advanced settings'); tap('Advanced settings'); time.sleep(3)
shot('14-advanced'); no_crash('advanced'); tap('OK'); wait('Games: 1')
entry = sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode()
for need in ('gyroMode=1', 'trainerPath=D:\\Darksiders II Deathinitive Edition\\trainer.exe'):
    if need not in entry: raise SystemExit(need + ' missing:\n' + entry)
if 'screenSize=1152x720' not in entry or 'framerate=40' not in entry: raise SystemExit('Advanced dialog lost settings:\n' + entry)
print(sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode())

def menu(item):
    sh('shell', 'input', 'tap', '40', '80' ); time.sleep(1.5)
    if not find(item): sh('shell', 'input', 'swipe', '2', '500', '700', '500', '250'); time.sleep(1.5)
    tap(item)
sh('shell', 'input', 'swipe', '2', '500', '700', '500', '250'); time.sleep(1.5); shot('15-menu')
tap('Game runtimes'); wait('NVIDIA PhysX'); shot('16-runtimes'); no_crash('runtimes')
menu('Appearance'); wait('Green smoke')
for name in ('Violet smoke', 'Fire', 'Sand', 'Stones', 'Lava', 'Lightning', 'Water', 'Ice'): tap(name); time.sleep(8); shot('61-appearance-' + name.lower().replace(' ', '-')); no_crash(name)
scroll_to('Still'); tap('Still'); time.sleep(1); tap('Moving')
scroll_to('Neon'); tap('Neon'); time.sleep(1); tap('PC black'); time.sleep(1); tap('Neon'); scroll_to('A picture from the gallery'); shot('62-pointer-wallpaper')
tap('Windows wallpaper 2'); wait('A picture from the gallery'); shot('63-wallpaper-chosen'); no_crash('appearance')
if 'wallpaper-5' not in sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.container').decode(): raise SystemExit('Wallpaper was not stored')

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
# A stray folder in place of the link must not stop games later on.
if not sh('shell', f'ls -d /data/data/{PKG}/files/rootfs/home/xuser', check=False).strip(): sh('shell', f'cd /data/data/{PKG}/files/rootfs/home && mkdir -p xuser/.config && touch xuser/.config/x && chown -R $(stat -c %u:%g xuser-1) xuser && restorecon -R xuser'); print('stray folder made')
scroll_to('A picture from the gallery'); tap('A picture from the gallery'); choose_file('mywall.png'); wait('A picture from the gallery', 40); time.sleep(2); shot('76-own-wallpaper'); no_crash('own wallpaper')
if not sh('shell', f'ls /data/data/{PKG}/files/user-wallpaper.png', check=False).strip() or 'wallpaper-5' in sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.container').decode(): raise SystemExit('The own wallpaper was not taken')
tap('Windows wallpaper 3'); time.sleep(1)
for _ in range(6):
    if find('My pointers'): break
    sh('shell', 'input', 'swipe', '800', '400', '800', '700', '300'); time.sleep(1)
tap('My pointers'); choose_file('mypointers.zip'); wait('My pointers', 40); time.sleep(3); shot('77-own-pointers'); no_crash('own pointers')
pointers = sh('shell', f'ls /data/data/{PKG}/files/pointers').decode().split(); print('pointers', pointers)
if pointers != ['0.pointer', '3.pointer']: raise SystemExit('The own pointers were not taken')
effects = sh('shell', f'ls /data/data/{PKG}/files/pointer-effects').decode().split(); print('effects', effects)
if len(effects) != 11: raise SystemExit('The mouse effects were not taken')
scroll_to('Trail behind the pointer'); time.sleep(1); b = wait('Move your finger here, then tap'); middle = (b[1] + b[3]) // 2
sh('shell', 'input', 'swipe', str(b[0] + 80), str(middle - 30), str(b[2] - 200), str(middle + 30), '700'); sh('shell', 'input', 'tap', str(b[2] - 140), str(middle)); shot('79-effects-pad'); no_crash('mouse effects')
sh('shell', 'input', 'keyevent', 'BACK'); wait('Games: 1'); card(); wait('Tap again to play'); time.sleep(5); shot('64-chosen-ice')

# Saves: back up, lose one, change one, restore; Windows' own files stay out.
user = f'/data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser'
sh('shell', f'mkdir -p "{user}/Documents/My Games/Test" {user}/AppData/Local/Temp && echo level7 > "{user}/Documents/My Games/Test/slot 1.sav" && echo old > {user}/AppData/Roaming/two.sav && echo junk > {user}/AppData/Local/Temp/junk.dat && chown -R $(stat -c %u:%g {user}) {user} && restorecon -R {user}')
menu('Save backup'); wait('Back up now'); shot('65-saves-empty'); tap('Back up now'); wait('Restore', 60); shot('66-saves'); no_crash('backup')
zips = sh('shell', 'ls /sdcard/Download/ShadowDeck/Saves').decode().split(); print(zips)
sh('pull', '/sdcard/Download/ShadowDeck/Saves/' + zips[0], 'saves.zip')
import zipfile; names = zipfile.ZipFile('saves.zip').namelist(); print(names)
if '1/users/xuser/Documents/My Games/Test/slot 1.sav' not in names or any('junk' in n for n in names): raise SystemExit('Wrong files in the backup')
sh('shell', f'rm "{user}/Documents/My Games/Test/slot 1.sav"; echo changed > {user}/AppData/Roaming/two.sav')
tap('Restore'); wait('OK'); shot('67-restore-ask'); tap('OK'); time.sleep(6); no_crash('restore')
back = sh('shell', f'cat "{user}/Documents/My Games/Test/slot 1.sav" {user}/AppData/Roaming/two.sav; ls -ln {user}/AppData/Roaming/two.sav; ls /sdcard/Download/ShadowDeck/Saves').decode(); print(back)
if not back.startswith('level7\nold\n') or 'before-restore' not in back: raise SystemExit('Restore failed')
shot('68-saves-after')
menu('About'); wait('Mohanad Sat Link'); time.sleep(5); shot('69-about'); no_crash('about')
tap('Open ShadowDeck on GitHub'); time.sleep(4)
if 'github.com' not in sh('shell', 'dumpsys activity activities | grep -i "dat=https"', check=False).decode() + sh('logcat', '-d', '-s', 'ActivityTaskManager', check=False).decode(): raise SystemExit('The picture opens nothing')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
menu('About'); wait('Mohanad Sat Link'); scroll_to('Open source licences'); shot('69b-about-end'); tap('Open source licences'); time.sleep(1); shot('69c-licences'); no_crash('licences'); tap('Close')
for i, item in enumerate(['Input Controls', 'Containers', 'Settings']):
    menu(item); time.sleep(2)
    if item == 'Input Controls':
        for skin in ('Shadow plasma', 'Ice', 'Fire', 'Fire and ice'): tap(skin); time.sleep(3); shot('skin-' + skin.lower().replace(' ', '-'))
    shot(f'{17 + i}-{item.lower().replace(" ", "-")}'); no_crash(item)
sh('shell', 'input', 'keyevent', 'BACK'); wait('Games: 1')

# Restart: the cover and settings must survive.
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity')
wait('Games: 1'); time.sleep(2); shot('20-after-restart')

def overlay(tag, more=''):
    path = sh('shell', f'ls /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode().strip()
    q = path.replace(' ', '\\ ')
    sh('shell', f'am start -n {PKG}/com.winlator.XServerDisplayActivity --ei container_id 1 --es shortcut_path {q} --ez ui_test true{more}')
    time.sleep(8); no_crash('overlay'); shot(f'{tag}-overlay')

def panel_to(text):
    for _ in range(24):
        b = find(text)
        if b and b[3] - b[1] > 20: return b
        # Slowly, so that nothing flies past.
        sh('shell', 'input', 'swipe', '300', '750', '300', '480', '900'); time.sleep(.6)
    shot('FAILED'); raise SystemExit(text + ' not in quick menu')
DESK = f'/data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop'
def value(key): return sh('shell', f'grep -h "^{key}=" {DESK}', check=False).decode().strip()
# The round button leaves when a gamepad is used, and a finger brings it back.
sh('shell', 'am', 'force-stop', PKG); overlay('hdr0-none'); time.sleep(5); assert find('Quick menu'), 'the button is missing at the start'
pad = lambda: (sh('shell', 'input', 'gamepad', 'keyevent', '96'), time.sleep(1))
pad(); shot('pad1-hidden'); assert not find('Quick menu'), 'the gamepad did not hide the button'
sh('shell', 'input', 'tap', '800', '300'); time.sleep(1); shot('pad2-back'); assert find('Quick menu'), 'the finger did not bring it back'
sh('shell', 'input', 'tap', '800', '300'); pad(); assert find('Quick menu'), 'it must stay for a moment after a touch'; time.sleep(4); pad(); assert not find('Quick menu'), 'not hidden again'
sh('shell', 'input', 'tap', '800', '300'); time.sleep(1); tap('Quick menu'); wait('Measure for one minute'); pad(); time.sleep(4); pad(); assert find('Measure for one minute'), 'the open panel went away'
# No HDR here: the reason instead of a switch.
panel_to('HDR'); wait('HDR needs Android 15 or newer.'); shot('hdr1-none')
# The change of the surface, as if there were such a screen. The pictures have to survive it.
from PIL import Image, ImageChops
def screen(name): shot(name); return Image.open(f'shots/{name}.png').convert('RGB')
def hdr_log(): return sh('shell', 'logcat -d -s ShadowDeck', check=False).decode().count('HDR: on')
sh('shell', 'am', 'force-stop', PKG); sh('logcat', '-c'); overlay('hdr2', ' --ez hdr_test true'); before = screen('hdr3-before'); assert hdr_log() == 0, 'on without being asked'
def switch(label):
    tap('Quick menu'); wait('Measure for one minute'); panel_to('HDR'); sh('shell', 'input', 'swipe', '300', '600', '300', '450', '700'); time.sleep(1)
    b = [n for n in nodes() if n[0] == label][-1][2] if label == 'On' else None
    if b: sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    else:
        y = [n[2] for n in nodes() if n[0] == 'On'][-1]; off = [n[2] for n in nodes() if n[0] == 'Off' and abs(n[2][1] - y[1]) < 10][0]
        sh('shell', 'input', 'tap', str((off[0] + off[2]) // 2), str((off[1] + off[3]) // 2))
    time.sleep(3); shot('hdr-panel-' + label.lower()); print(sh('shell', 'logcat -d -s ShadowDeck', check=False).decode()[-800:])
    no_crash('hdr ' + label); tap('Quick menu'); time.sleep(2)
def same(a, b, what):
    d = ImageChops.difference(a.crop((0, 30, 1600, 1000)), b.crop((0, 30, 1600, 1000))).convert('L').point(lambda p: 255 if p > 40 else 0); n = d.histogram()[255]; print(what, 'differs in', n, 'pixels'); return n
switch('On'); assert value('hdr') == 'hdr=1' and hdr_log() == 1, (value('hdr'), hdr_log()); on = screen('hdr4-on')
switch('Off'); assert value('hdr') == ''; off = screen('hdr5-off'); same(before, on, 'on'); same(before, off, 'off')
switch('On'); assert hdr_log() == 2
# Leaving and coming back gives a new surface again, and the choice holds for the next start.
sh('shell', 'input', 'keyevent', 'HOME'); time.sleep(3); sh('shell', f'am start -n {PKG}/com.winlator.XServerDisplayActivity', check=False); time.sleep(5); no_crash('hdr after home'); shot('hdr6-after-home')
sh('shell', 'am', 'force-stop', PKG); sh('logcat', '-c'); overlay('hdr7-next-start', ' --ez hdr_test true'); assert hdr_log() == 1, 'not on at the next start'
sh('shell', 'am', 'force-stop', PKG); sh('shell', f"sed -i '/^hdr=/d' {DESK}")
sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1'); time.sleep(2)

overlay('30')
tap('Quick menu'); wait('Measure for one minute'); shot('31-quick-top'); no_crash('quick menu')
tap('45'); time.sleep(1)
panel_to('Strong'); tap('Strong'); shot('32-quick-sharpen'); no_crash('sharpen')
panel_to('Shadow plasma'); tap('Shadow plasma'); tap('Quick menu'); time.sleep(3); shot('skin-game-shadow'); no_crash('skins')
tap('Quick menu'); time.sleep(1); panel_to('Fire and ice'); tap('Fire and ice'); tap('Quick menu'); time.sleep(3); shot('skin-game-mix'); no_crash('skins')
tap('Quick menu'); time.sleep(1); panel_to('Trainer keys'); shot('33-quick-trainer'); tap('Trainer keys'); time.sleep(1); tap('F1'); tap('N5'); shot('34-trainer-pad'); no_crash('trainer pad')
tap('Quick menu'); time.sleep(1); panel_to('With a button'); tap('With a button'); shot('35-quick-gyro'); panel_to('Calibrate'); tap('Calibrate'); time.sleep(6); shot('36-gyro-calibrated'); no_crash('gyro')
# The trainer keys have a close button of the same name, and the menu's own one has scrolled away.
tap('Close'); time.sleep(1)
if find('Calibrate'): tap('Quick menu'); time.sleep(1)
shot('37-gyro-button')
# Mouse effects and macros in the running game.
W, H = Image.open('shots/37-gyro-button.png').size
sh('shell', 'input', 'swipe', str(int(W * .42)), str(int(H * .55)), str(int(W * .62)), str(int(H * .8)), '600'); shot('79a-effects-trail'); sh('shell', 'input', 'tap', str(W // 2), str(int(H * .7))); shot('79b-effects-game'); no_crash('effects in the game')
tap('Quick menu'); time.sleep(1); panel_to('New macro'); tap('New macro'); wait('Works while your finger is on it', exact=False); shot('82-macro-dialog')
tap('Combo'); tap('X'); tap('Y'); time.sleep(1); shot('83-macro-combo'); tap('Save'); time.sleep(1); shot('84-macro-list'); no_crash('macro dialog')
panel_to('Record a combo by hand'); tap('Record a combo by hand'); time.sleep(2); shot('85-macro-recording')
# The new button plays X and Y, and the recorder hears both.
sh('shell', 'input', 'tap', str(int(W * .32)), str(int(H * .26))); time.sleep(1.5); sh('shell', 'input', 'tap', str(W // 2), '42'); wait('Recorded: 2 presses', exact=False); shot('86-macro-recorded'); tap('Save'); time.sleep(1)
tap('Quick menu'); time.sleep(1); panel_to('Move macro buttons'); tap('Move macro buttons'); time.sleep(1)
sh('shell', 'input', 'swipe', str(int(W * .32)), str(int(H * .26)), str(int(W * .5)), str(int(H * .5)), '600'); time.sleep(1); shot('87-macro-moving'); tap('Quick menu'); time.sleep(1); shot('88-macro-moved'); no_crash('macros')
entry = sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode(); print(entry)
macros = __import__('json').loads(entry.split('macros=')[1].split('\n')[0]); print('macros', macros)
if len(macros) != 2 or macros[0]['keys'] != 'GAMEPAD_BUTTON_X GAMEPAD_BUTTON_Y' or not macros[1]['steps'].startswith('GAMEPAD_BUTTON_X,100,0 GAMEPAD_BUTTON_X,0,') or abs(macros[0]['x'] - .5) > .04: raise SystemExit('Macros were not saved as made')
for need in ('framerate=45', 'sharpen=2', 'gyroMode=3'):
    if need not in entry: raise SystemExit(need + ' was not saved')
# Five places filled by hand: nothing without a save, a picture, replacing after a question, and back after the app was closed.
AUTO = '/sdcard/Download/ShadowDeck/Saves/Auto/Darksiders II Deathinitive Edition'
def save(text):
    sh('shell', f'echo {text} > "{user}/Documents/My Games/Test/slot 1.sav"'); sh('shell', f'chown $(stat -c %u:%g {user}) "{user}/Documents/My Games/Test/slot 1.sav"')
def held(n):
    if sh('shell', f'ls "{AUTO}/slot-{n}.zip"', check=False).decode().strip()[-4:] != '.zip': return None
    sh('pull', f'{AUTO}/slot-{n}.zip', 'kept.zip'); z = zipfile.ZipFile('kept.zip'); print(n, z.namelist())
    picture = Image.open(io.BytesIO(z.read('picture.jpg'))); print('picture', picture.size); picture.convert('RGB').save('shots/90-kept-picture.png')
    return z.read('users/xuser/Documents/My Games/Test/slot 1.sav').decode()
def leave(tag, text):
    sh('shell', 'input', 'keyevent', 'BACK'); time.sleep(1.5)
    for _ in range(4):
        if find('Exit'): break
        sh('shell', 'input', 'swipe', '200', '700', '200', '300', '400'); time.sleep(1)
    tap('Exit'); wait('Save to a place'); wait(text, exact=False); time.sleep(1); shot(tag)
save('first-save'); time.sleep(1)
leave('91-leave', 'less than a minute ago'); tap('Place 1'); time.sleep(4); shot('91b-place-filled'); no_crash('save to a place')
if held(1) != 'first-save\n': raise SystemExit('Place 1 does not hold the save')
save('second-save'); time.sleep(1)
tap('Place 2'); time.sleep(4)
if held(2) != 'second-save\n' or held(1) != 'first-save\n': raise SystemExit('Place 2 is wrong')
save('third-save'); time.sleep(1)
tap('Place 2'); wait('Replace it', exact=False); shot('91c-replace'); tap('OK'); time.sleep(4)
if held(2) != 'third-save\n': raise SystemExit('Place 2 was not replaced')
print('files', sh('shell', f'ls "{AUTO}"').decode().split())
tap('Freeze the game', exact=False); time.sleep(4); wait('Games: 1'); shot('92-frozen-library'); no_crash('freeze')
if in_game(): raise SystemExit('The game did not leave the screen')
service = sh('shell', f'dumpsys activity services {PKG} | grep -i isForeground', check=False).decode(); print(service)
if 'isForeground=true' not in service: raise SystemExit('Nothing keeps the frozen game alive')
pid = sh('shell', 'pidof', PKG).decode().strip()
tap('Settings'); wait('is frozen', exact=False); shot('93-frozen-blocks'); tap('Close')
menu('Game runtimes'); wait('is frozen', exact=False); tap('Close'); time.sleep(1)
def play_card():
    for _ in range(3):
        if find('Go on where I left', exact=False) or find('Start the game'): return
        if find('Play Darksiders II Deathinitive Edition'): card()
    shot('FAILED'); raise SystemExit('No question at the start')
play_card(); time.sleep(1); shot('94-play-dialog'); no_crash('play dialog'); tap('Go on where I left', exact=False); time.sleep(4); shot('95-thawed'); no_crash('resume')
if not in_game() or sh('shell', 'pidof', PKG).decode().strip() != pid: raise SystemExit('The frozen game did not come back')
# Freeze again and close the app: the moment is lost, the places are not.
leave('96-leave-again', 'ago'); tap('Freeze the game', exact=False); time.sleep(4); wait('Games: 1')
sh('shell', 'input', 'keyevent', 'BACK'); time.sleep(3)
if in_game(): raise SystemExit('Back brought the frozen game up')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
play_card(); time.sleep(1); wait('The frozen moment is gone', exact=False); shot('97-lost')
opened = lambda: 'XServerDisplayActivity' in sh('logcat', '-d', '-s', 'ActivityTaskManager:I', check=False).decode()
if find('Place 3'): tap('Place 3'); time.sleep(1); shot('98-empty-place'); no_crash('empty place')
tap('Place 1'); wait('OK'); shot('99-restore-question'); sh('logcat', '-c'); tap('OK'); time.sleep(6)
back = sh('shell', f'cat "{user}/Documents/My Games/Test/slot 1.sav"').decode(); print('restored', back)
# The emulator cannot run the game itself, so it leaves again at once: what counts is that it was opened.
if back != 'first-save\n' or not opened(): raise SystemExit('The earlier save was not restored or the game not started')
no_crash('restored save')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
# Frozen once more: starting anew has to close it, start the app again and open the game by itself.
overlay('9a'); leave('9a-leave', 'it has not saved'); tap('Place 3'); wait('has not saved since', exact=False); shot('9a2-old-warning'); tap('OK'); time.sleep(4); shot('9a3-filled')
if held(3) != 'first-save\n': raise SystemExit('Place 3 is wrong')
tap('Freeze the game', exact=False); time.sleep(4); wait('Games: 1'); pid = sh('shell', 'pidof', PKG).decode().strip()
play_card(); sh('logcat', '-c'); tap('Close it and start again'); time.sleep(10); shot('9b-started-anew'); no_crash('start anew')
if not opened() or sh('shell', 'pidof', PKG, check=False).decode().strip() == pid: raise SystemExit('The game was not started anew')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
# Switched off in the settings: no question at the start, no places in the game, and nothing deleted.
menu('Settings'); wait('Save places'); time.sleep(1); shot('9e-settings'); tap('Save places'); time.sleep(1); menu('Library'); wait('Games: 1')
for _ in range(2):
    sh('logcat', '-c'); tap('Play Darksiders II Deathinitive Edition'); time.sleep(2)
time.sleep(4); shot('9f-started-at-once'); no_crash('places off')
if not opened() or find('Your five places'): raise SystemExit('The question still came')
sh('shell', 'am', 'force-stop', PKG); overlay('9g'); sh('shell', 'input', 'keyevent', 'BACK'); time.sleep(1.5)
for _ in range(4):
    if find('Exit'): break
    sh('shell', 'input', 'swipe', '200', '700', '200', '300', '400'); time.sleep(1)
tap('Exit'); wait('Freeze the game', exact=False); shot('9h-leave-without-places')
if find('Save to a place'): raise SystemExit('The places are still offered')
if held(1) != 'first-save\n': raise SystemExit('Switching off lost a place')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
menu('Settings'); wait('Save places'); tap('Save places'); time.sleep(1); menu('Library'); wait('Games: 1')
tap('Settings'); wait('Performance mode'); scroll_to('Question at the start'); shot('9c-start-settings'); scroll_to('Automatic'); shot('9d-compat'); tap('Start at once') if find('Start at once') else (sh('shell', 'input', 'swipe', '800', '400', '800', '620', '400'), time.sleep(1), tap('Start at once'))
tap('Close'); time.sleep(1)
tap('Settings'); wait('Performance mode'); scroll_to('Move and resize buttons for this game'); tap('Move and resize buttons for this game'); time.sleep(5); shot('skin-editor'); no_crash('editor with skin')
sh('shell', 'input', 'keyevent', 'BACK'); wait('Games: 1')
sh('shell', 'input', 'swipe', '2', '500', '700', '500', '250'); time.sleep(1.5)
tap('Check for updates'); time.sleep(6); shot('38-update'); no_crash('updater')
print('updater says:', [n[0] for n in nodes() if 'latest' in n[0] or 'ready' in n[0] or 'GitHub' in n[0]])
sh('shell', 'am', 'force-stop', PKG)


# Frame generation. The real Lossless.dll is never part of a test: this one is made here and only has the same outline.
sys.path.insert(0, 'ci/framegen'); import stubs
good = stubs.library({n: b'DXBC' + bytes(60) for n in stubs.SHAPES})
wrong = {'text.dll': b'This is a text with another name.\n' * 40, 'other.dll': stubs.library({1: b'picture' * 9}), 'older.dll': stubs.library({n: b'DXBC' + bytes(60) for n in stubs.SHAPES if n < 300}), 'cut.dll': good[:900]}
for name, data in {'Lossless.dll': good, **wrong}.items():
    open(name, 'wb').write(data); sh('push', name, '/sdcard/Download/' + name); sh('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file:///sdcard/Download/' + name)
FG = f'/data/data/{PKG}/files/framegen'; PREFS = f'/data/data/{PKG}/shared_prefs/{PKG}_preferences.xml'
def start(): sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('Games: 1')
def change(path, old, new): sh('shell', f"sed -i 's#{old}#{new}#' {path}")
def page(): tap('Settings'); wait('Performance mode'); scroll_to('Frame generation'); sh('shell', 'input', 'swipe', '800', '600', '800', '450', '500'); time.sleep(1)
def held_file(): return sh('shell', f'ls {FG}; md5sum {FG}/Lossless.dll', check=False).decode().split()
start(); page(); wait('This device is not supported', exact=False); shot('fg1-no-gpu'); tap('2x'); assert value('frameGen') == '', 'switched on without support'; tap('Close')
menu('Settings'); scroll_to('Choose Lossless.dll'); wait('No file chosen'); shot('fg2-settings')
for name, why in (('text.dll', 'This is not a valid DLL file.'), ('other.dll', 'This is a DLL file, but not Lossless.dll.'), ('older.dll', 'without a frame generation model'), ('cut.dll', 'This is')):
    scroll_to('Choose Lossless.dll'); tap('Choose Lossless.dll'); choose_file(name); wait(why, 30, exact=False); shot('fg3-' + name); tap('OK'); time.sleep(1); wait('No file chosen')
    left = held_file(); print(name, 'left behind:', left); assert not any('ossless' in x for x in left), 'a refused file was kept'
tap('Choose Lossless.dll'); choose_file('Lossless.dll'); wait('Lossless.dll is ready', 30, exact=False); time.sleep(4); shot('fg4-ready'); no_crash('right file')
import hashlib; md5 = hashlib.md5(good).hexdigest(); assert md5 in held_file(), 'the copy differs: ' + str(held_file())
tap('Replace the file'); choose_file('other.dll'); wait('not Lossless.dll', 30, exact=False); tap('OK'); wait('Lossless.dll is ready', exact=False); assert md5 in held_file(), 'a refused file replaced the good one'
tap('Replace the file'); choose_file('Lossless.dll'); wait('Lossless.dll is ready', 30, exact=False); assert md5 in held_file() and not any('.new' in x for x in held_file())
# The emulator has no Adreno, so the app is told that it has. What the real chip does has to be seen on a real one.
sh('shell', 'am', 'force-stop', PKG); kept = sh('shell', f'grep gpu_renderer {PREFS}').decode().strip(); print('renderer', kept)
change(PREFS, '<string name="gpu_renderer">.*</string>', '<string name="gpu_renderer">Adreno (TM) 830</string>'); driver = value('graphicsDriver')
sh('shell', f"sed -i '/^graphicsDriver=/d; s/^frameGen=.*//; s/^hudMode=/graphicsDriver=vortek,gladio\\nhudMode=/' {DESK}"); print('driver', driver, '->', value('graphicsDriver'))
start(); page(); wait('Only works with the Turnip', exact=False); shot('fg5-no-driver'); tap('Close')
sh('shell', 'am', 'force-stop', PKG); change(DESK, '^graphicsDriver=.*', 'graphicsDriver=turnip,gladio'); start(); page()
if find('Only works with', exact=False): raise SystemExit('Turnip was not recognised')
shot('fg6-possible'); assert value('frameGen') == '', 'it must be off by default'
LOG = '"/sdcard/Download/ShadowDeck/Logs/Darksiders II Deathinitive Edition.framegen.txt"'
tap('Close'); overlay('fg7-off'); tap('Quick menu'); wait('Measure for one minute'); assert not find('Frame generation 2x', exact=False), 'something is there although it is off'; assert value('frameGenTrial') == ''
start(); page(); tap('2x'); time.sleep(1); assert value('frameGen') == 'frameGen=2', 'not saved: ' + value('frameGen'); shot('fg8-on'); tap('Close')
overlay('fg9-on'); tap('Quick menu'); wait('Frame generation 2x is waiting for the game'); shot('fg10-waiting'); no_crash('engine waiting')
# Leaving a game with it switched on must end cleanly.
tap('Quick menu'); time.sleep(1); sh('shell', 'input', 'keyevent', 'BACK'); time.sleep(1.5)
for _ in range(4):
    if find('Exit'): break
    sh('shell', 'input', 'swipe', '200', '700', '200', '300', '400'); time.sleep(1)
tap('Exit'); tap('Close the game'); wait('Games: 1', 60); no_crash('leaving')
# The tablet or the app goes down right after the start: off for this game at the next one, with the reason.
sh('shell', 'am', 'force-stop', PKG); sh('shell', f"sed -i 's/^frameGen=2/frameGen=2\\nframeGenTrial=1/' {DESK}"); assert value('frameGenTrial') == 'frameGenTrial=1'
overlay('fg15-after-crash'); assert value('frameGen') == '' and 'within the first minute' in value('frameGenNote'), value('frameGenNote'); no_crash('after a crash')
log = sh('shell', 'cat ' + LOG, check=False).decode(); print(log); assert 'within the first minute' in log, 'the reason is not in the log'
start(); page(); wait('within the first minute', exact=False); shot('fg16-switched-off'); tap('2x'); time.sleep(1); assert value('frameGen') == 'frameGen=2' and value('frameGenNote') == ''; tap('Close')
# Deleting the file switches it off everywhere.
menu('Settings'); scroll_to('Delete the file'); tap('Delete the file'); wait('OK'); shot('fg17-delete'); tap('OK'); wait('No file chosen'); print('deleted:', held_file()); assert not any('ossless' in x for x in held_file()), 'not deleted'
menu('Library'); wait('Games: 1'); page(); wait('Choose Lossless.dll in the app settings first', exact=False); shot('fg18-no-file'); tap('Close')
overlay('fg19-no-file'); log = sh('shell', 'cat ' + LOG).decode(); print(log); assert 'Choose Lossless.dll in the app settings first' in log.splitlines()[-1], 'the reason is not in the log'; no_crash('no file')
sh('shell', 'am', 'force-stop', PKG); sh('shell', f"sed -i '/^frameGen/d; /^graphicsDriver=/d' {DESK}")
if driver: sh('shell', f"sed -i 's/^hudMode=/{driver}\\nhudMode=/' {DESK}")
change(PREFS, '<string name="gpu_renderer">.*</string>', kept)

sh('shell', 'setprop', 'persist.sys.locale', 'ar-IQ'); sh('shell', 'stop'); time.sleep(2); sh('shell', 'start')
for _ in range(60):
    if sh('shell', 'getprop', 'sys.boot_completed', check=False).strip() == b'1' and b'mCurrentFocus' in sh('shell', 'dumpsys', 'window', check=False): break
    time.sleep(2)
time.sleep(25)
sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity')
wait('إضافة لعبة', 90); time.sleep(2); shot('21-arabic-library'); no_crash('arabic')
tap('الإعدادات'); wait('وضع الأداء'); shot('22-arabic-settings'); scroll_to('توليد الفريمات'); sh('shell', 'input', 'swipe', '800', '600', '800', '450', '500'); time.sleep(1); shot('fg20-arabic')
scroll_to('الجايروسكوب'); shot('23-arabic-settings-2'); scroll_to('الترينر'); shot('23b-arabic-trainer')
tap('إغلاق'); time.sleep(1)
for _ in range(4):
    # A slow device sometimes misses the swipe from the edge.
    sh('shell', 'input', 'swipe', '2', '500', '700', '500', '250'); time.sleep(1.5)
    if find('حول التطبيق'): break
shot('24-arabic-menu'); no_crash('arabic menu')
time.sleep(1.5); shot('24b-arabic-menu')
tap('حول التطبيق'); wait('مهند سات لنك'); time.sleep(5); shot('70-arabic-about'); scroll_to('تراخيص البرامج مفتوحة المصدر'); shot('70b-arabic-about')
menu('المكتبة'); wait('إضافة لعبة'); sh('shell', 'wm', 'size', '1504x2400'); sh('shell', 'wm', 'density', '320'); time.sleep(8); shot('80-portrait-library'); time.sleep(6); shot('80b-portrait-library')
tap('الألعاب: ', exact=False); wait('حسب الاسم'); shot('81-sort'); tap('آخر لعبة لعبتها أولًا'); no_crash('sort')
sh('shell', 'wm', 'size', 'reset'); sh('shell', 'wm', 'density', '240'); time.sleep(8)
menu('المظهر'); time.sleep(4); shot('71-arabic-appearance'); menu('نسخ حفظ الألعاب'); time.sleep(2); shot('72-arabic-saves'); no_crash('arabic pages')
menu('الإعدادات'); scroll_to('اختيار Lossless.dll'); shot('fg21-arabic'); menu('حزم الألعاب'); time.sleep(2); shot('25-arabic-runtimes'); no_crash('arabic runtimes')
sh('shell', 'input', 'keyevent', 'BACK'); time.sleep(2)

sh('shell', 'am', 'force-stop', PKG); time.sleep(1); overlay('26a'); tap('القائمة السريعة'); wait('قياس دقيقة واحدة'); shot('26b-arabic-quick'); no_crash('arabic quick')
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('إضافة لعبة')

# Launch: ARM Linux binaries cannot run under this x86 emulator, so only the Android side is checked here.
b = find('تشغيل', exact=False)
sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
# A shader library replaced by Wine's own copy has to be put back before the game starts.
library = f'/data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/windows/syswow64/d3dcompiler_43.dll'
sh('shell', f'cp /data/data/{PKG}/files/rootfs/opt/wine/lib/wine/i386-windows/d3dcompiler_43.dll {library}'); size = lambda: int(sh('shell', f'stat -c %s {library}').decode())
print('shader library, damaged:', size()); damaged = size()
wait('اضغط مرة ثانية للتشغيل'); time.sleep(4); shot('73-arabic-chosen'); sh('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
time.sleep(12); shot('26-launch'); no_crash('launch')
if 'exePath' not in sh('shell', f'cat /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop/*.desktop').decode(): raise SystemExit('Game entry damaged by launch')
time.sleep(15); shot('27-later'); no_crash('launch, later')
print(sh('shell', 'logcat -d -s ShadowDeck', check=False).decode()[-600:]); print('shader library, after the start:', size())
if size() == damaged or size() != 2106216: raise SystemExit('The shader library was not repaired')
# Tomb Raider starts with DirectX 9 unless the player says otherwise.
sh('shell', 'am', 'force-stop', PKG); sh('shell', 'am', 'start', '-n', PKG + '/com.winlator.MainActivity'); wait('إضافة لعبة')
tap('إضافة لعبة'); tap('Tomb Raider GOTY'); tap('TombRaider.exe'); time.sleep(2)
b = [n for n in nodes() if n[0] in ('موافق', 'OK', 'حسنًا', 'حسناً')]; print('confirm:', b)
x = b[-1][2]; sh('shell', 'input', 'tap', str((x[0] + x[2]) // 2), str((x[1] + x[3]) // 2)); time.sleep(15); shot('40-two-games'); no_crash('second game')
desktop = f'/data/data/{PKG}/files/rootfs/home/xuser-1/.wine/drive_c/users/xuser/Desktop'
path = [l for l in sh('shell', f'ls {desktop}/*.desktop').decode().splitlines() if 'Tomb' in l][0].strip()
sh('shell', f'am start -n {PKG}/com.winlator.XServerDisplayActivity --ei container_id 1 --es shortcut_path ' + path.replace(' ', '\\ ')); time.sleep(14); no_crash('tomb raider')
link = sh('shell', f'readlink /data/data/{PKG}/files/rootfs/home/xuser', check=False).decode().strip()
if link != 'xuser-1': raise SystemExit('The user folder is not linked: ' + link)
sh('pull', f'/data/data/{PKG}/files/rootfs/home/xuser-1/.cache/wallpaper.bmp', 'wallpaper.bmp')
from PIL import Image
w = Image.open('wallpaper.bmp').convert('RGB'); print('wallpaper', w.size, w.resize((1, 1)).getpixel((0, 0))); w.save('shots/74-wallpaper.png')
if max(w.resize((1, 1)).getpixel((0, 0))) < 8: raise SystemExit('The wallpaper is black')
reg = sh('shell', f'grep -A4 -i "Tomb Raider" /data/data/{PKG}/files/rootfs/home/xuser-1/.wine/user.reg', check=False).decode(); print(reg)
if '"RenderAPI"=dword:00000009' not in reg: raise SystemExit('Tomb Raider was not set to DirectX 9')

# An environment that version 1.10.2 has marked gets its old look back, and the desktop opens as in 1.9.2.
import json
home = f'/data/data/{PKG}/files/rootfs/home/xuser-1'
config = sh('shell', f'ls {home}/.container').decode().strip()
sh('shell', 'am', 'force-stop', PKG); sh('pull', config, 'container.json'); data = json.load(open('container.json'))
data['desktopTheme'] = 'VIOLET,IMAGE,#2b2468,wallpaper-8'; data.setdefault('extraData', {})['deckLook'] = '1'; json.dump(data, open('container.json', 'w'))
owner = sh('shell', f'stat -c %u:%g {config}').decode().strip(); sh('push', 'container.json', config); sh('shell', f'chown {owner} {config}; chmod 600 {config}; mkdir -p {home}/.wine/drive_c/ShadowDeck; touch {home}/.wine/drive_c/ShadowDeck/desk.exe; chown -R {owner} {home}/.wine/drive_c/ShadowDeck')
sh('shell', f'am start -n {PKG}/com.winlator.MainActivity'); time.sleep(8); no_crash('library after 1.10.2'); shot('99a-library-after')
sh('shell', 'am', 'force-stop', PKG); sh('shell', f'am start -n {PKG}/com.winlator.XServerDisplayActivity --ei container_id 1 --ez ui_test true'); time.sleep(10); no_crash('classic desktop'); shot('99b-classic')
sh('pull', config, 'container.json'); data = json.load(open('container.json')); print('theme now:', data['desktopTheme'], data['extraData'])
if not data['desktopTheme'].startswith('LIGHT,IMAGE,#0277bd') or 'deckLook' in data['extraData']: raise SystemExit('The former look was not taken out')
if sh('shell', f'ls {home}/.wine/drive_c/ShadowDeck/desk.exe', check=False).strip().endswith(b'desk.exe') : raise SystemExit('The former helper is still there')
if find('ابدأ'): raise SystemExit('The new bar is still there')
print('UI test passed')
