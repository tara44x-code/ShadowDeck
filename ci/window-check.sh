#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
i686-w64-mingw32-gcc -O1 -static -s ci/lab/trainer.c -o "$PREFIX/drive_c/trainer.exe"
export WINEDEBUG=fixme-all,+seh,+loaddll,+event; W="$ROOT/opt/wine/bin/wine"
ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"
n=0
try() { n=$((n+1)); export DISPLAY=:$n; echo "=== $n: $*"; Xvfb :$n -screen 0 "$@" -ac >/tmp/x$n.txt 2>&1 & X=$!; sleep 1.5
  timeout 25 bash -c "$(declare -f run); run '$W' explorer /desktop=${DESK:-nogui},1152x720 'C:\\trainer.exe'" >/tmp/o$n.txt 2>&1
  tr -d '\r' < "$PREFIX/drive_c/trainer.txt" | head -8; grep -c handle_syscall_fault /tmp/o$n.txt; grep -B14 -m1 handle_syscall_fault /tmp/o$n.txt | cut -c1-170; rm "$PREFIX/drive_c/trainer.txt"
  run "$W" "$ROOT/none" >/dev/null 2>&1; pkill -9 -f wineserver; pkill -9 -f trainer.exe; pkill -9 -f explorer; kill $X; sleep 1; }
export ROOT PREFIX
try 1152x720x24 -extension MIT-SHM
try 1280x800x24 -extension MIT-SHM -extension Composite
try 1152x720x24 -extension MIT-SHM -extension RENDER
try 1152x720x24 -extension MIT-SHM -extension XInputExtension -extension GLX
try 1152x720x24 -extension MIT-SHM -extension XFIXES -extension RANDR
DESK=shell try 1152x720x24 -extension MIT-SHM
unset DESK
strings "$ROOT/opt/wine/lib/wine/x86_64-unix/winex11.so" | grep '^X[A-Z][a-zA-Z0-9]*$\|^xcb' | sort -u | tr '\n' ' '
