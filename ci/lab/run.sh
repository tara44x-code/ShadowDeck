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
for x in 64 32; do
  lab interpreter $x BOX64_DYNAREC=0
  lab default $x LAB=1
  lab performance $x $P
  lab callret0 $x $P BOX64_DYNAREC_CALLRET=0
  lab dirty2 $x $P BOX64_DYNAREC_DIRTY=2
done
echo "=== mono"; ls "$C/windows/mono" "$ROOT/opt/wine/share/wine/mono" 2>&1 | head
