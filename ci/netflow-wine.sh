#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
C="$PREFIX/drive_c"; W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
cp /tmp/lab/m.msi "$C/mono.msi"; run "$W" msiexec /i 'C:\mono.msi' /qn; ls "$C/windows/mono/mono-2.0" | head -3
cp /tmp/lab/bad.exe /tmp/lab/good.exe "$C/"
echo "=== wine-mono, scrambled"; run "$W" 'C:\bad.exe' 2>&1 | head -5
echo "=== wine-mono, straightened"; run "$W" 'C:\good.exe' 2>&1 | tr -d '\r' | tee /tmp/w.txt | head -8; cmp /tmp/w.txt /tmp/lab/want.txt && echo SAME
