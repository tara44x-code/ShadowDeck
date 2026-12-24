#!/bin/bash
# A trainer's code patches must reach a game that Box64 has already translated.
set -uo pipefail
source ci/wine-smoke.sh
set +e
mkdir -p /tmp/lab
for x in 64 32; do a=$([ $x = 64 ] && echo x86_64 || echo i686); for f in game patch; do $a-w64-mingw32-gcc -O1 -static ci/lab/$f.c -o "$PREFIX/drive_c/$f$x.exe" || exit 1; done; done
bash tools/sdsync/build.sh "$PREFIX/drive_c/sdsync.exe" || exit 1
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
for x in 64 32; do
  ( run "$W" "C:\\game$x.exe" & sleep 1; run "$W" 'C:\sdsync.exe' "\"game$x.exe\"" & run "$W" "C:\\patch$x.exe" 40; wait ) 2>&1 | tr -d '\r' | tee /tmp/check.txt
  grep -q 'RESULT 40 of 40' /tmp/check.txt || { echo "$x-bit trainer patches were lost"; exit 1; }
  cat "$PREFIX/drive_c/sdsync.exe.log" | head -4
done
echo "Trainer patches reach translated code"
