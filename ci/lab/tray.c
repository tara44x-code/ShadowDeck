#include <windows.h>
#include <stdio.h>
static void say(FILE*f,const char*n){HWND t=FindWindowA("Shell_TrayWnd",0);RECT r={0};GetWindowRect(t,&r);fprintf(f,"%s: tray %p visible %d rect %ld,%ld %ldx%ld\n",n,t,IsWindowVisible(t),r.left,r.top,r.right-r.left,r.bottom-r.top);fflush(f);}
int main(void){FILE*f=fopen("C:\\tray.txt","a");Sleep(3000);say(f,"start");HWND t=FindWindowA("Shell_TrayWnd",0);DWORD_PTR x;
SendMessageTimeoutA(t,WM_DISPLAYCHANGE,32,MAKELPARAM(1152,720),0,2000,&x);Sleep(800);say(f,"displaychange");
ShowWindow(t,SW_SHOW);Sleep(800);say(f,"shown from outside");
for(UINT m=0x200;m<0x206;m++)PostMessageA(t,m,0,MAKELPARAM(20,20));Sleep(1500);say(f,"mouse");fprintf(f,"--\n");fclose(f);return 0;}
