#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
D="$PREFIX/drive_c"
for x in 64 32; do a=$([ $x = 64 ] && echo x86_64 || echo i686); for f in hookgame hooktrainer; do $a-w64-mingw32-gcc -O1 -static ci/lab/$f.c -o "$D/$f$x.exe" || exit 1; done; done
bash tools/sdsync/build.sh "$D/sdsync.exe" || exit 1
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
perf() { export BOX64_DYNAREC_BIGBLOCK=3 BOX64_DYNAREC_FASTNAN=1 BOX64_DYNAREC_FASTROUND=1 BOX64_DYNAREC_FORWARD=512 BOX64_DYNAREC_SAFEFLAGS=1 BOX64_DYNAREC_STRONGMEM=0 BOX64_DYNAREC_WAIT=1 BOX64_DYNAREC_WEAKBARRIER=2 BOX64_DYNAREC_X87DOUBLE=0 BOX64_DYNAREC_CALLRET=1; }
perf
one() { # bits rwx method
  rm -f "$D/sdsync.exe.log"
  echo "=== $1-bit rwx=$2 method=$3 callret=$BOX64_DYNAREC_CALLRET"
  ( run "$W" "C:\\hookgame$1.exe" $([ $2 = 1 ] && echo rwx) & sleep 1; [ "$3" = 0 ] || run "$W" start 'C:\sdsync.exe' hookgame$1.exe $3 & run "$W" "C:\\hooktrainer$1.exe" ${ROUNDS:-24}; wait ) 2>&1 | tr -d '\r' | tail -9
  grep -c '^refreshed' "$D/sdsync.exe.log"; grep -v '^refreshed\|^changed' "$D/sdsync.exe.log" | head -6; grep '^refreshed\|^changed' "$D/sdsync.exe.log" | head -3; sleep 3
}
cp "$D/sdsync.exe" /tmp/new.exe
x86_64-w64-mingw32-gcc -O2 -static -s -mwindows ci/lab/old.c -lpsapi -lshell32 -o /tmp/old.exe
cp /tmp/old.exe "$D/sdsync.exe"; echo "##### version 1.3.0"; one 32 0 ""; one 32 0 ""
cp /tmp/new.exe "$D/sdsync.exe"; echo "##### new, second start knows the places"; one 32 0 3
echo "lab done"
