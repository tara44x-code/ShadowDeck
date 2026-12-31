#!/bin/bash
# Which desktop paints the wallpaper, has no bar of its own, and stays open?
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=err+all,fixme-all
Xvfb :0 -screen 0 1152x720x24 >/dev/null 2>&1 & sleep 2
rm -rf "$ROOT/tmp/.X11-unix"; ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"
export DISPLAY=:0
python3 - "$PREFIX" <<'PY'
import sys
from PIL import Image, ImageDraw
p=sys.argv[1]; im=Image.new('RGB',(1152,720),(20,60,160)); d=ImageDraw.Draw(im)
for i in range(0,1152,96): d.line((i,0,i,720),fill=(255,200,0),width=4)
im.save(p+'/drive_c/wall.bmp')
PY
run "$W" reg add 'HKCU\Control Panel\Desktop' /v Wallpaper /d 'C:\wall.bmp' /f
x86_64-w64-mingw32-gcc -O1 -static ci/lab/min.c -o "$PREFIX/drive_c/min.exe" -lgdi32 || exit 1
try() { run "$W" explorer "/desktop=$2,1152x720" 'C:\min.exe' $1 >/tmp/out.$1 2>&1 & sleep 25; tail -8 /tmp/out.$1; ps ax -o pid,args | grep -i "min.exe\|explorer" | head; echo "== tree $1"; xwininfo -root -tree | grep -i 'mini\|explorer' | cut -c1-140; for w in $(xdotool search --name MiniTest); do xwininfo -id $w | grep -i 'Map State\|Absolute\|Width\|Height' | tr '\n' ' '; echo; done; run "$ROOT/opt/wine/bin/wineserver" -k; sleep 2; }
try shell shell; try deck deck
run "$W" reg add 'HKCU\Control Panel\Desktop\WindowMetrics' /v MinArrange /d 8 /f >/dev/null 2>&1
try deckreg deck
echo MINRESULT; tr -d '\r' < "$PREFIX/drive_c/min.txt"
grep -a -A12 'WindowMetrics' "$PREFIX/user.reg" | head -30
