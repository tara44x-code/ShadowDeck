/* Stand-in for a trainer: own window, listens for key 1 everywhere, patches the game's code. */
#include <windows.h>
#include <tlhelp32.h>
#include <stdio.h>
#include <string.h>
static DWORD find(const char *n) { PROCESSENTRY32 e = { sizeof e }; HANDLE s = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0); DWORD p = 0; for (BOOL k = Process32First(s, &e); k; k = Process32Next(s, &e)) if (!lstrcmpiA(e.szExeFile, n)) p = e.th32ProcessID; return p; }
int main(int argc, char **argv) {
    freopen("C:\\trainer.txt", "w", stdout);
    HWND w = CreateWindowExA(0, "STATIC", "Lab Trainer", WS_OVERLAPPEDWINDOW, 100, 100, 400, 300, 0, 0, 0, 0);
    ShowWindow(w, SW_SHOW); SetForegroundWindow(w);
    printf("trainer: window up\n"); fflush(stdout);
    HANDLE m = OpenFileMappingA(FILE_MAP_ALL_ACCESS, 0, "sdgame"); char *at = m ? *(char**)MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0) : 0;
    HANDLE g = OpenProcess(PROCESS_ALL_ACCESS, 0, find("fullscreen.exe")); unsigned char code[4096]; int offset = -1, on = 0, down = 0; int from = 1111, to = 2222;
    ReadProcessMemory(g, at, code, 256, 0); for (int i = 0; i < 252; i++) if (!memcmp(code + i, &from, 4)) { offset = i; break; }
    printf("trainer: found at %d\n", offset); fflush(stdout);
    DWORD end = GetTickCount() + 55000; MSG msg;
    while (GetTickCount() < end) {
        while (PeekMessageA(&msg, 0, 0, 0, PM_REMOVE)) DispatchMessageA(&msg);
        int now = GetAsyncKeyState('1') < 0;
        if (now && !down) { on = !on; WriteProcessMemory(g, at + offset, on ? &to : &from, 4, 0); printf("trainer: key 1, %s\n", on ? "on" : "off"); fflush(stdout); }
        down = now; Sleep(20);
        static HWND was; HWND top = GetForegroundWindow(); if (top != was) { char title[64] = "-"; GetWindowTextA(top, title, 64); printf("trainer: %s%s\n", top == w ? "in front" : "behind ", top == w ? "" : title); fflush(stdout); was = top; }
    }
    return 0;
}
