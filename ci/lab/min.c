#include <windows.h>
#include <stdio.h>
int main(int c, char **v) {
  char d[64]=""; GetUserObjectInformationA(GetThreadDesktop(GetCurrentThreadId()), UOI_NAME, d, 64, 0);
  HWND h=CreateWindowA("EDIT","MiniTest",WS_OVERLAPPEDWINDOW|WS_VISIBLE,100,100,400,300,0,0,0,0);
  RECT r; MSG m; FILE*f=fopen("C:\\min.txt","a");
  Sleep(1500); ShowWindow(h,SW_MINIMIZE); for(int i=0;i<20;i++){while(PeekMessageA(&m,0,0,0,PM_REMOVE))DispatchMessageA(&m);Sleep(100);}
  GetWindowRect(h,&r); RECT w; SystemParametersInfoA(SPI_GETWORKAREA,0,&w,0);
  fprintf(f,"%s %s: iconic %d arrange %d rect %ld,%ld,%ld,%ld work %ld,%ld,%ld,%ld tray %p\n",v[1],d,IsIconic(h),GetSystemMetrics(SM_ARRANGE),r.left,r.top,r.right,r.bottom,w.left,w.top,w.right,w.bottom,FindWindowA("Shell_TrayWnd",0));
  fclose(f); for(int i=0;i<100;i++){while(PeekMessageA(&m,0,0,0,PM_REMOVE))DispatchMessageA(&m);Sleep(100);} return 0; }
