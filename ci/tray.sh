#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
Xvfb :0 -screen 0 1152x720x24 >/dev/null 2>&1 & sleep 2
rm -rf "$ROOT/tmp/.X11-unix"; ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"; export DISPLAY=:0
D="$PREFIX/drive_c"; mkdir -p "$D/ShadowDeck"; bash tools/desk/build.sh "$D/ShadowDeck/desk.exe"; x86_64-w64-mingw32-gcc -static ci/lab/tray.c -o "$D/tray.exe"
try() { echo "TRAY $1 $2" >> "$D/tray.txt"; run "$W" explorer "/desktop=$2,1152x720" 'C:\windows\winhandler.exe' /dir 'C:\' '"tray.exe"' >/dev/null 2>&1 & sleep 22; echo "X $1"; xwininfo -root -tree | grep -i explorer | cut -c1-120; for w in $(xwininfo -root -tree | grep -i explorer | awk '{print $1}'); do xwininfo -id $w | grep 'Map State\|Width\|Height' | tr '\n' ' '; echo; done; run "$ROOT/opt/wine/bin/wineserver" -k; sleep 3; }
try before deck; try classic shell
run "$W" reg add 'HKCU\Software\Wine\Explorer\Desktops\deck' /v EnableShell /t REG_DWORD /d 0 /f >/dev/null 2>&1
run "$W" reg add 'HKCU\Software\Wine\Explorer\Desktops\deck' /v ShowSystray /t REG_DWORD /d 0 /f >/dev/null 2>&1; run "$ROOT/opt/wine/bin/wineserver" -k; sleep 2
try after deck; try classic2 shell
echo TRAYOUT; tr -d '\r' < "$D/tray.txt"; grep -A4 'Desktops' "$PREFIX/user.reg"; echo TRAYEND
