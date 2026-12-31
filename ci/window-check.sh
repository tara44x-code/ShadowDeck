#!/bin/bash
# A trainer window must not leave a full screen game minimised, and its keys must reach the game's code.
# Runs on ordinary Wine: the bundled one only draws on the app's own display server.
set -uo pipefail
export WINEPREFIX=$HOME/windowtest WINEDEBUG=-all DISPLAY=:7 WINEDLLOVERRIDES='mscoree,mshtml='
D=$WINEPREFIX/drive_c
Xvfb :7 -screen 0 1152x720x24 -ac >/dev/null 2>&1 & sleep 2
which wine wineboot wineserver; wine --version; WINEDEBUG=err+all timeout 120 wine wineboot -i 2>&1 | tail -5; wineserver -w; ls $WINEPREFIX
for f in fullscreen trainer; do x86_64-w64-mingw32-gcc -O1 -static -s ci/lab/$f.c -o "$D/$f.exe" || exit 1; done
mkdir -p "$D/ShadowDeck" "$D/ترينر"; mv "$D/trainer.exe" "$D/ترينر/"
bash tools/sdsync/build.sh "$D/ShadowDeck/sdsync.exe" || exit 1
export LC_ALL=C.UTF-8
printf '%s' 'C:\ترينر\trainer.exe' > "$D/ShadowDeck/trainer.txt"
inside() { wine explorer /desktop=game,1152x720 "$@" & }
inside 'C:\fullscreen.exe'; sleep 6
inside 'C:\ShadowDeck\sdsync.exe' '"fullscreen.exe"'; sleep 14
for i in 1 2 3 4; do xdotool keydown 1; sleep 0.15; xdotool keyup 1; sleep 2; done
echo "game: SWITCH TO TRAINER" >> "$D/marks.txt"
inside 'C:\ShadowDeck\sdsync.exe' /front trainer.exe; sleep 6; cp "$D/trainer.txt" /tmp/t1.txt
inside 'C:\ShadowDeck\sdsync.exe' /front fullscreen.exe
for i in $(seq 40); do grep -q 'game: end' "$D/fullscreen.txt" && break; sleep 2; done
tr -d '\r' < "$D/fullscreen.txt" | tee /tmp/g.txt; tr -d '\r' < "$D/trainer.txt" | tee /tmp/t.txt; tr -d '\r' < "$D/ShadowDeck/sdsync.exe.log" | tee /tmp/s.txt
fail() { echo "Trainer window test failed: $*"; exit 1; }
[ "$(grep -c 'game: cheat ON' /tmp/g.txt)" = 2 ] && [ "$(grep -c 'game: cheat OFF' /tmp/g.txt)" = 2 ] || fail "keys"
grep -q '^game brought back\|^game stayed' /tmp/s.txt || fail "the game did not come back"
tr -d '\r' < /tmp/t1.txt | grep '^trainer: \(in front\|behind\)' | tail -1 | grep -q 'in front' || fail "switching to the trainer"
grep -q 'game: end, IN FRONT' /tmp/g.txt || fail "switching to the game"
# A trainer that ends at once has to be reported as such.
wineserver -k; wineserver -w; rm -f "$D/ShadowDeck/sdsync.exe.log"
printf 'C:\\ShadowDeck\\quit.exe\nC:\\' > "$D/ShadowDeck/trainer.txt"
echo 'int main(void){return 7;}' > /tmp/quit.c; x86_64-w64-mingw32-gcc -static /tmp/quit.c -o "$D/ShadowDeck/quit.exe"
inside 'C:\fullscreen.exe'; sleep 6; inside 'C:\ShadowDeck\sdsync.exe' '"fullscreen.exe"'; sleep 14
tr -d '\r' < "$D/ShadowDeck/sdsync.exe.log" | grep 'closed by itself, code 7' || { cat "$D/ShadowDeck/sdsync.exe.log"; fail "a trainer that quits is not noticed"; }
wineserver -k

# The desktop's helper: start a setup from an Arabic folder, copy and paste Arabic, new colours, close a window.
wineserver -w; bash tools/desk/build.sh "$D/ShadowDeck/desk.exe" || exit 1
python3 -c "import struct; open('$D/wall.bmp','wb').write(b'BM'+struct.pack('<IIIIiiHHIIiiII',54+1152*720*3,0,54,40,1152,720,1,24,0,4,0,0,0,0)+bytes((30,30,200))*1152*720)"
x86_64-w64-mingw32-gcc -O1 -static -s -mwindows ci/lab/pad.c -lgdi32 -o "$D/pad.exe" || exit 1
mkdir -p "$D/ألعاب"; echo '#include <windows.h>
int main(int c,char**v){WCHAR d[260];GetCurrentDirectoryW(260,d);HANDLE f=CreateFileW(L"here.txt",GENERIC_WRITE,0,0,CREATE_ALWAYS,0,0);CloseHandle(f);Sleep(3000);return c>1?5:4;}' > /tmp/setup.c
x86_64-w64-mingw32-gcc -static /tmp/setup.c -o "$D/ألعاب/setup.exe"
inside 'C:\ShadowDeck\desk.exe' /start; sleep 5; inside 'C:\pad.exe'; sleep 5
printf 'C:\\ألعاب\\setup.exe\n\n' > "$D/ShadowDeck/run.txt"; rm -f "$D/ShadowDeck/run.done"
inside 'C:\ShadowDeck\desk.exe' /run; sleep 2; [ -f "$D/ShadowDeck/run.done" ] && fail "the setup was not waited for"; sleep 5
[ "$(cat "$D/ShadowDeck/run.done")" = 4 ] && [ -f "$D/ألعاب/here.txt" ] || fail "setup: $(cat "$D/ShadowDeck/run.done")"
printf 'C:\\missing.exe\n\n' > "$D/ShadowDeck/run.txt"; inside 'C:\ShadowDeck\desk.exe' /run; sleep 3; [ "$(cat "$D/ShadowDeck/run.done")" = failed ] || fail "a missing setup"
xdotool mousemove 250 145 click 1; sleep 1; printf 'سلام Hello' > "$D/ShadowDeck/clip.in"; inside 'C:\ShadowDeck\desk.exe' /paste; sleep 3
inside 'C:\ShadowDeck\desk.exe' /copy; sleep 3; echo "copied: $(cat "$D/ShadowDeck/clip.out")"
printf 'C:\\wall.bmp\n15 238 234 251\n2 116 48 234\n1 10 20 30\n' > "$D/ShadowDeck/look.txt"; inside 'C:\ShadowDeck\desk.exe' /look; sleep 3; inside 'C:\pad.exe' new; sleep 3
at() { import -window root -crop 1x1+$1+$2 -depth 8 rgb:- | xxd -p -u; }; paper=$(at 900 500); frame=$(at 300 250); echo "wallpaper $paper, window $frame"
tr -d '\r' < "$D/pad.txt"; handle=$(grep -o 'window 0x[0-9a-fA-F]*' "$D/pad.txt" | head -1 | cut -d' ' -f2)
inside 'C:\ShadowDeck\desk.exe' /close $handle; sleep 4; tr -d '\r' < "$D/pad.txt" > /tmp/pad.txt; cat /tmp/pad.txt
grep -q 'text سلام Hello' /tmp/pad.txt || fail "paste"
[ "$(cat "$D/ShadowDeck/clip.out")" = 'سلام Hello' ] || fail "copy"
grep -q 'new colours 238 234 251, 116 48 234' /tmp/pad.txt || fail "colours"
grep -q 'minimised -' /tmp/pad.txt || fail "a minimised window stays on the screen"
grep -q 'wallpaper 11' /tmp/pad.txt || fail "wallpaper"
[ "$paper" = 'C81E1E' ] || fail "the wallpaper was not drawn: $paper"
[ "$frame" != 'C81E1E' ] || fail "the wallpaper was drawn over a window"
grep -q '^closed' /tmp/pad.txt || fail "close"
wineserver -k; echo "Desktop helper test passed"
echo "Trainer window test passed"
