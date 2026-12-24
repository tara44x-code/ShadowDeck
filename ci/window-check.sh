#!/bin/bash
# A trainer window must not leave a full screen game minimised, and its keys must reach the game's code.
set -uo pipefail
[ -n "${PREFIX:-}" ] || source ci/wine-smoke.sh
set +e
for f in fullscreen:i686 trainer:i686; do ${f#*:}-w64-mingw32-gcc -O1 -static -s ci/lab/${f%:*}.c -o "$PREFIX/drive_c/${f%:*}.exe" || exit 1; done
mkdir -p "$PREFIX/drive_c/ShadowDeck" "$PREFIX/drive_c/ترينر"; cp "$PREFIX/drive_c/trainer.exe" "$PREFIX/drive_c/ترينر/"
bash tools/sdsync/build.sh "$PREFIX/drive_c/ShadowDeck/sdsync.exe" || exit 1
Xvfb :0 -screen 0 1152x720x24 -ac -extension MIT-SHM >/tmp/xvfb.txt 2>&1 & sleep 2
for f in $(find "$ROOT" -name 'libxcb.so*' -type f); do strings $f | grep -i 'x11-unix'; done
ls -la "$ROOT/tmp" /tmp/.X11-unix
ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"
export DISPLAY=${LAB_DISPLAY:-:0} WINEDEBUG=err+all,fixme-all,+seh
W="$ROOT/opt/wine/bin/wine"
printf '%s' 'C:\ترينر\trainer.exe' > "$PREFIX/drive_c/ShadowDeck/trainer.txt"
rm -f "$PREFIX/drive_c/ShadowDeck/sdsync.exe.log"
# The app starts everything on the game's own desktop too.
inside() { run "$W" explorer /desktop=nogui,1152x720 "$@"; }
( inside 'C:\fullscreen.exe' & sleep 14
  inside 'C:\ShadowDeck\sdsync.exe' fullscreen.exe & sleep 16
  for i in 1 2 3 4; do xdotool keydown 1; sleep 0.15; xdotool keyup 1; sleep 4; done
  echo "--- switch"; inside 'C:\ShadowDeck\sdsync.exe' /front trainer.exe & sleep 7
  inside 'C:\ShadowDeck\sdsync.exe' /front fullscreen.exe &
  xdotool search --onlyvisible --name . getwindowname %@
  wait ) 2>&1 | tr -d '\r' | tee /tmp/window.txt
cat "$PREFIX"/drive_c/{fullscreen,trainer}.txt | tr -d '\r' | tee -a /tmp/window.txt
cat "$PREFIX/drive_c/ShadowDeck/sdsync.exe.log"; cat /tmp/xvfb.txt | head -5
grep -q 'trainer: in front' /tmp/window.txt && grep -q 'game: end, IN FRONT' /tmp/window.txt && [ "$(grep -c 'game: cheat ON' /tmp/window.txt)" = 2 ] && [ "$(grep -c 'game: cheat OFF' /tmp/window.txt)" = 2 ] || { echo "Trainer window test failed"; exit 1; }
echo "Trainer window test passed"
