export WINEPREFIX=$HOME/dt WINEDEBUG=-all DISPLAY=:7 WINEDLLOVERRIDES='mscoree,mshtml=' LC_ALL=C.UTF-8
D=$WINEPREFIX/drive_c; Xvfb :7 -screen 0 1152x720x24 -ac >/dev/null 2>&1 & sleep 2
timeout 120 wine wineboot -i >/dev/null 2>&1; wineserver -w; mkdir -p $D/ShadowDeck; bash tools/desk/build.sh $D/ShadowDeck/desk.exe; x86_64-w64-mingw32-gcc -O1 -static -s -mwindows ci/lab/pad.c -lgdi32 -o $D/pad.exe
python3 -c "
from PIL import Image
Image.new('RGB',(1152,720),(200,30,30)).save('$D/wall.bmp')"
cat > /tmp/dbg.c <<'C'
#include <windows.h>
#include <stdio.h>
int main(void){ int p[2]={15,2}; COLORREF c[2]={RGB(1,2,3),RGB(4,5,6)}; FILE*f=fopen("C:\\dbg.txt","a");
 int r=SetSysColors(2,p,c); fprintf(f,"set %d err %lu now %lx\n",r,GetLastError(),GetSysColor(15)); HWND w=GetForegroundWindow(); char t[90]="";GetWindowTextA(w,t,90); fprintf(f,"front %p %s\n",w,t);
 int a,b; WCHAR x[]=L"12 13"; fprintf(f,"scan %d\n",swscanf(x,L"%d %d",&a,&b)); fclose(f); return 0;}
C
x86_64-w64-mingw32-gcc -static /tmp/dbg.c -o $D/dbg.exe
i() { wine explorer /desktop=game,1152x720 "$@" & }
i 'C:\ShadowDeck\desk.exe' /start; sleep 5; i 'C:\pad.exe'; sleep 5; xdotool mousemove 250 145 click 1; sleep 1; xdotool type abc; sleep 2; printf 'C:\\wall.bmp\n15 238 234 251\n2 116 48 234\n1 10 20 30\n' > $D/ShadowDeck/look.txt; i 'C:\ShadowDeck\desk.exe' /look; sleep 4; i 'C:\pad.exe' new; sleep 3; xxd $D/ShadowDeck/look.txt | head -3 >> $D/pad.txt
printf 'xyz' > $D/ShadowDeck/clip.in; i 'C:\ShadowDeck\desk.exe' /paste; sleep 4; i 'C:\ShadowDeck\desk.exe' /copy; sleep 4
echo RESULT1; cat $D/pad.txt; cat $D/ShadowDeck/clip.out; ls -la $D/ShadowDeck; xwininfo -root -tree | head -30; import -window root /tmp/x.png; python3 -c "
import base64;print('PICTURE');print(base64.b64encode(open('/tmp/x.png','rb').read()).decode());print('ENDPICTURE')"
grep -A6 'Control Panel..Colors' $WINEPREFIX/user.reg | head -9; echo RESULT2
