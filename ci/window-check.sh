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
echo "Trainer window test passed"
