#!/bin/bash
# An empty desktop has to stay open, with the few services the app leaves on: more of them hide the fault.
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
Xvfb :0 -screen 0 1152x720x24 >/dev/null 2>&1 & sleep 2
rm -rf "$ROOT/tmp/.X11-unix"; ln -sfn /tmp/.X11-unix "$ROOT/tmp/.X11-unix"; export DISPLAY=:0
D="$PREFIX/drive_c"; mkdir -p "$D/ShadowDeck" "$D/ألعاب"; bash tools/desk/build.sh "$D/ShadowDeck/desk.exe"
echo '#include <windows.h>
int main(int c,char**v){HANDLE f=CreateFileW(L"here.txt",GENERIC_WRITE,0,0,CREATE_ALWAYS,0,0);CloseHandle(f);Sleep(2000);return 4;}' > /tmp/setup.c; x86_64-w64-mingw32-gcc -static /tmp/setup.c -o "$D/ألعاب/setup.exe"
ls "$D/windows/winhandler.exe" "$D/windows/wfm.exe" "$ROOT/opt/apps/7-Zip/7zFM.exe" "$ROOT/opt/apps/GPUInfo.exe" "$D/windows/notepad.exe" "$D/windows/regedit.exe" "$D/windows/system32/"{cmd,winecfg}.exe
run "$ROOT/opt/wine/bin/wineserver" -k; sleep 3
python3 - "$PREFIX/system.reg" <<'P'
import re,sys
s=open(sys.argv[1],encoding='latin1').read(); n=0
for x in "BITS Eventlog HTTP LanmanServer NDIS PlugPlay RpcSs scardsvr Schedule Spooler StiSvc TermService Winmgmt wuauserv winebth".split():
    s,k=re.subn(r'(\[System\\\\\w+\\\\Services\\\\'+x+r'\][^\[]*?"Start"=dword:)\w+',r'\g<1>00000004',s,flags=re.I); n+=k
open(sys.argv[1],'w',encoding='latin1').write(s); print('services off:',n)
if n<10: raise SystemExit('The services were not found')
P
run "$W" explorer /desktop=deck,1152x720 'C:\windows\winhandler.exe' /dir 'C:\ShadowDeck' '"desk.exe"' /start > /tmp/h.txt 2>&1 &
sleep 60; echo HANDLER; pgrep -f '^explorer' >/dev/null || { echo "The empty desktop closed by itself"; exit 1; }; ls "$D/ShadowDeck"; ps ax -o args | grep -i 'winhandler\|desk.exe\|explorer' | grep -v grep | cut -c1-160
printf 'C:\\ألعاب\\setup.exe\n\n' > "$D/ShadowDeck/run.txt"
python3 - <<'P'
import socket,struct
b=lambda s: struct.pack('<i',len(s))+s
s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM); s.sendto((bytes([2])+b(b'C:\\ShadowDeck\\desk.exe')+b(b'/run')).ljust(256,b'\0'),('127.0.0.1',7946))
P
sleep 40; ls "$D/ألعاب"; echo "done: $(cat "$D/ShadowDeck/run.done")"; ps ax -o args | grep -i 'winhandler' | grep -v grep | cut -c1-160; [ "$(cat "$D/ShadowDeck/run.done")" = 4 ] && [ -f "$D/ألعاب/here.txt" ] && pgrep -f '^winhandler' >/dev/null && pgrep -f '^explorer' >/dev/null || { cat /tmp/h.txt | tail -5; echo "Desktop bridge test failed"; exit 1; }
echo "Desktop bridge test passed"; run "$ROOT/opt/wine/bin/wineserver" -k; exit 0
