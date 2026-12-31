#!/bin/bash
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
Xvfb :0 -screen 0 1152x720x24 >/dev/null 2>&1 & sleep 2
rm -rf "$ROOT/tmp/.X11-unix"; ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"; export DISPLAY=:0
D="$PREFIX/drive_c"; mkdir -p "$D/ShadowDeck"; bash tools/desk/build.sh "$D/ShadowDeck/desk.exe"; x86_64-w64-mingw32-gcc -static -mwindows ci/lab/list.c -o "$D/ShadowDeck/list.exe"
run "$ROOT/opt/wine/bin/wineserver" -k; sleep 3
python3 - "$PREFIX/system.reg" <<'P'
import re,sys
s=open(sys.argv[1],encoding='latin1').read(); n=0
for x in "BITS Eventlog HTTP LanmanServer NDIS PlugPlay RpcSs scardsvr Schedule Spooler StiSvc TermService Winmgmt wuauserv winebth".split():
    s,k=re.subn(r'(\[System\\\\\w+\\\\Services\\\\'+x+r'\][^\[]*?"Start"=dword:)\w+',r'\g<1>00000004',s,flags=re.I); n+=k
open(sys.argv[1],'w',encoding='latin1').write(s); print('disabled',n)
P
for mode in list.exe desk.exe; do
 echo "ALIVE $mode"; run "$W" explorer /desktop=deck,1152x720 'C:\windows\winhandler.exe' /dir 'C:\ShadowDeck' "\"$mode\"" /start >/tmp/h.txt 2>&1 &
 for i in $(seq 1 18); do sleep 5; echo "$((i*5))s $(ps ax -o args | grep -v grep | grep -o '^[a-zA-Z0-9]*\.exe' | sort | tr '\n' ' ')"; done
 run "$ROOT/opt/wine/bin/wineserver" -k; sleep 4
done
cat "$D/list.txt"; echo ALIVEEND
