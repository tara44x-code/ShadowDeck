#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; C="$PREFIX/drive_c"
cp /tmp/lab/*.exe "$C/"
export WINEDEBUG=-all
lab() { # name, exe suffix, env...
  local name="$1" x="$2"; shift 2
  echo "=== $name / $x-bit / $*"
  ( export "$@" LAB=1; run "$W" "C:\\game$x.exe" & sleep 1; run "$W" "C:\\trainer$x.exe"; wait ) 2>&1 | tr -d '\r'
}
P="BOX64_DYNAREC_SAFEFLAGS=1 BOX64_DYNAREC_FASTNAN=1 BOX64_DYNAREC_FASTROUND=1 BOX64_DYNAREC_X87DOUBLE=0 BOX64_DYNAREC_BIGBLOCK=3 BOX64_DYNAREC_STRONGMEM=0 BOX64_DYNAREC_FORWARD=512 BOX64_DYNAREC_CALLRET=1 BOX64_DYNAREC_WAIT=1 BOX64_DYNAREC_NATIVEFLAGS=1"
sync() { # name, bits, rounds, env...
  local name="$1" x="$2" n="$3"; shift 3
  echo "=== sync $name / $x-bit"
  ( export "$@" LAB=1; run "$W" "C:\\game$x.exe" & sleep 1; run "$W" 'C:\sdsync.exe' "game$x.exe" > /tmp/sync.txt 2>&1 & run "$W" "C:\\patch$x.exe" $n; wait ) 2>&1 | tr -d '\r' | grep -v 'working directory'
  grep -c refreshed /tmp/sync.txt; tr -d '\r' < /tmp/sync.txt | grep -v 'working directory' | head -3
}
for x in 64 32; do sync default $x 60 LAB=1; sync performance $x 60 $P; done
echo "=== mono"
V=$(ls /tmp/lab/*.msi); cp "$V" "$C/mono.msi"; run "$W" msiexec /i 'C:\mono.msi' /qn; ls "$C/windows/mono/mono-2.0" | head
for i in 1 2 3; do echo "- performance $i"; ( export $P; run "$W" 'C:\hello.exe' 2>&1 | tail -12 ); done
for i in 1 2 3; do echo "- safe $i"; ( export BOX64_DYNAREC_BIGBLOCK=0 BOX64_DYNAREC_STRONGMEM=1 BOX64_DYNAREC_SAFEFLAGS=2 BOX64_DYNAREC_CALLRET=0; run "$W" 'C:\hello.exe' 2>&1 | tail -12 ); done
true
