#!/bin/bash
# A trainer's code patches must reach a game that Box64 has already translated.
set -uo pipefail
source ci/wine-smoke.sh
set +e
mkdir -p /tmp/lab
for x in 64 32; do a=$([ $x = 64 ] && echo x86_64 || echo i686); for f in game patch; do $a-w64-mingw32-gcc -O1 -static ci/lab/$f.c -o "$PREFIX/drive_c/$f$x.exe" || exit 1; done; done
bash tools/sdsync/build.sh "$PREFIX/drive_c/sdsync.exe" || exit 1
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
# Once with the name quoted literally, once through the shell the way the app starts it.
for x in 64 32; do
  if [ $x = 64 ]; then start="run $W C:\\sdsync.exe"; else start="run $W start C:\\sdsync.exe"; fi
  rm -f "$PREFIX/drive_c/sdsync.exe.log"
  ( run "$W" "C:\\game$x.exe" & sleep 1; $start "$([ $x = 64 ] && echo "\"game64.exe\"" || echo game32.exe)" & run "$W" "C:\\patch$x.exe" 40; wait ) 2>&1 | tr -d '\r' | tee /tmp/check.txt
  head -4 "$PREFIX/drive_c/sdsync.exe.log"
  grep -q 'RESULT 40 of 40' /tmp/check.txt || { echo "$x-bit trainer patches were lost"; exit 1; }
done
# Like the common trainers: a jump from the middle of the code into the trainer's own memory, rewritten in place.
export BOX64_DYNAREC_BIGBLOCK=3 BOX64_DYNAREC_FASTNAN=1 BOX64_DYNAREC_FASTROUND=1 BOX64_DYNAREC_FORWARD=512 BOX64_DYNAREC_SAFEFLAGS=1 BOX64_DYNAREC_STRONGMEM=0 BOX64_DYNAREC_WAIT=1 BOX64_DYNAREC_WEAKBARRIER=2 BOX64_DYNAREC_X87DOUBLE=0 BOX64_DYNAREC_CALLRET=1
for x in 32 64; do
  a=$([ $x = 64 ] && echo x86_64 || echo i686)
  for f in hookgame hooktrainer; do $a-w64-mingw32-gcc -O1 -static ci/lab/$f.c -o "$PREFIX/drive_c/$f$x.exe" || exit 1; done
  rm -f "$PREFIX/drive_c/sdsync.exe.log"
  ( run "$W" "C:\\hookgame$x.exe" $([ $x = 32 ] && echo rwx) & sleep 1; run "$W" start 'C:\sdsync.exe' hookgame$x.exe & run "$W" "C:\\hooktrainer$x.exe" 24; wait ) 2>&1 | tr -d '\r' | tee /tmp/check.txt
  head -3 "$PREFIX/drive_c/sdsync.exe.log"
  grep -q 'RESULT 24 of 24' /tmp/check.txt || { echo "$x-bit trainer hooks were lost"; exit 1; }
  grep -q 'written by the game' "$PREFIX/drive_c/sdsync.exe.log" || { echo "The game did not write its code back"; exit 1; }
done
echo "Trainer patches reach translated code"

# Trainers that load a library into the game use their own address of LoadLibrary. In Android's smaller address space
# Wine cannot give a library the same address everywhere, unless its range is moved (AddressFix).
gcc -O1 -mno-outline-atomics -shared -fPIC -nostdlib ci/lab/lowspace.c -o /tmp/lowspace.so || exit 1
javac -d /tmp/fix app/src/main/java/com/winlator/deck/AddressFix.java || exit 1
SERVER="$ROOT/opt/wine/bin/wineserver"; cp "$SERVER" /tmp/server.org
low() { env LD_LIBRARY_PATH="$ROOT/usr/lib" PATH="$ROOT/opt/wine/bin:$ROOT/usr/local/bin:$ROOT/usr/bin:/usr/bin:/bin" LD_PRELOAD=/tmp/lowspace.so timeout 180 "$ROOT/usr/local/bin/box64" "$@"; }
for x in 64 32; do
  a=$([ $x = 64 ] && echo x86_64 || echo i686)
  for f in loadgame loadtrainer; do $a-w64-mingw32-gcc -O1 -static ci/lab/$f.c -o "$PREFIX/drive_c/$f$x.exe" || exit 1; done
done
load() {
  low "$ROOT/opt/wine/bin/wineserver" -k; sleep 2
  $1-w64-mingw32-gcc -shared -O1 -static ci/lab/loadprobe.c -o "$PREFIX/drive_c/loadprobe.dll" || exit 1
  ( low "$W" cmd /c "C:\\loadgame$2.exe" & sleep 2; low "$W" cmd /c "C:\\loadtrainer$2.exe"; wait ) 2>&1 | tr -d '\r' | tee /tmp/load.txt
}
echo "--- before"; load x86_64 64; 
grep -q 'LOAD ok, game alive' /tmp/load.txt && { echo "The test no longer imitates Android"; exit 1; }
low "$ROOT/opt/wine/bin/wineserver" -k; sleep 2
java -cp /tmp/fix com.winlator.deck.AddressFix "$SERVER" on || { echo "wineserver was not changed"; exit 1; }
echo "--- after"; load x86_64 64; grep -q 'LOAD ok, game alive' /tmp/load.txt || { echo "The library did not get into the game"; exit 1; }
echo "--- 32-bit"; load i686 32; grep -q 'LOAD ok, game alive' /tmp/load.txt || { echo "32-bit: the library did not get into the game"; exit 1; }
low "$ROOT/opt/wine/bin/wineserver" -k; sleep 2
java -cp /tmp/fix com.winlator.deck.AddressFix "$SERVER" off && cmp "$SERVER" /tmp/server.org || { echo "wineserver did not come back"; exit 1; }

# Choosing an older DirectX hides the newer libraries.
x86_64-w64-mingw32-gcc -O1 -static ci/lab/dxload.c -o "$PREFIX/drive_c/dxload.exe" || exit 1
unset BOX64_DYNAREC_CALLRET
run "$W" 'C:\dxload.exe' | tr -d '\r' | tee /tmp/dx1.txt
WINEDLLOVERRIDES='d3d10,d3d10_1,d3d10core,d3d11,d3d12,d3d12core=d' run "$W" 'C:\dxload.exe' | tr -d '\r' | tee /tmp/dx2.txt
grep -q '9+ 11+ 12+' /tmp/dx1.txt && grep -q '9+ 11- 12-' /tmp/dx2.txt || { echo "DirectX choice has no effect"; exit 1; }
