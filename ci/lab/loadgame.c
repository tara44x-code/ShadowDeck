/* A big game that other programs load libraries into. */
#include <windows.h>
#include <stdio.h>
static volatile char big[0x3600000];
int main(void) {
    HANDLE loaded = CreateEventA(0, 1, 0, "sdloaded"), quit = CreateEventA(0, 1, 0, "sdquit"), ready = CreateEventA(0, 1, 0, "sdready");
    big[12345] = 1; LoadLibraryA("dxgi.dll"); LoadLibraryA("d3d11.dll");
    printf("game: kernel32 at %p, kernelbase %p, dxgi %p\n", GetModuleHandleA("kernel32"), GetModuleHandleA("kernelbase"), GetModuleHandleA("dxgi")); fflush(stdout);
    SetEvent(ready);
    for (int i = 0; i < 300 && WaitForSingleObject(quit, 200) != WAIT_OBJECT_0; i++) big[i * 4096]++;
    printf("game: still here, library %s\n", GetModuleHandleA("loadprobe.dll") ? "loaded" : "missing");
    (void)loaded; return 0;
}
