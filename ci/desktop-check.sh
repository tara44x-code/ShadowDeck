#!/bin/bash
# Which desktop paints the wallpaper, has no bar of its own, and stays open?
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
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
mkdir -p /tmp/desk; free=()
for name in shell nogui deck; do
  run "$W" explorer "/desktop=$name,1152x720" 'C:\windows\notepad.exe' > /tmp/desk/$name.txt 2>&1 &
  sleep 25; import -window root /tmp/desk/$name-1.png
  xwininfo -root -tree > /tmp/desk/$name-tree.txt 2>&1
  id=$(xdotool search --name 'Notepad' | tail -1); xdotool windowactivate $id 2>/dev/null; xdotool key --window $id alt+F4 2>/dev/null; sleep 6; import -window root /tmp/desk/$name-2.png
  ps ax | grep -c '[e]xplorer'
  run "$ROOT/opt/wine/bin/wineserver" -k; sleep 3
done
for f in /tmp/desk/*-tree.txt; do echo "== $f"; grep '0x' $f | cut -c1-150 | head -20; done
convert /tmp/desk/shell-1.png /tmp/desk/shell-2.png +append /tmp/a.png; convert /tmp/desk/nogui-1.png /tmp/desk/nogui-2.png +append /tmp/b.png; convert /tmp/desk/deck-1.png /tmp/desk/deck-2.png +append /tmp/c.png
convert /tmp/a.png /tmp/b.png /tmp/c.png -append -resize 1200x -quality 60 /tmp/desk.jpg
echo "PICTURE"; base64 -w 200 /tmp/desk.jpg; echo "ENDPICTURE"
