/* Stand-in for a full screen Direct3D 9 game: 44 MB of code, and it minimises itself when it loses the focus. */
#include <windows.h>
#include <stdio.h>
__asm__(".section .text\n.balign 4096\n.fill 44000000,1,0xcc\n");
__attribute__((noinline,noclone,aligned(4096),section(".text"))) int damage(volatile int *hp) { *hp -= 1; return 1111; }
static int (*volatile hit)(volatile int *) = damage;
static LONG CALLBACK crash(EXCEPTION_POINTERS *e) { printf("game: exception %lx at %p, %p %p esp %lx\n", e->ExceptionRecord->ExceptionCode, e->ExceptionRecord->ExceptionAddress, (void*)e->ExceptionRecord->ExceptionInformation[0], (void*)e->ExceptionRecord->ExceptionInformation[1], e->ContextRecord->Esp); fflush(stdout); return EXCEPTION_CONTINUE_SEARCH; }
static LRESULT CALLBACK proc(HWND w, UINT m, WPARAM a, LPARAM b) {
    if (m == WM_ACTIVATEAPP) { printf("game: %s\n", a ? "active" : "lost focus"); fflush(stdout); if (!a) ShowWindow(w, SW_MINIMIZE); }
    return DefWindowProcA(w, m, a, b);
}
static DWORD WINAPI play(void *x) {
    volatile int hp = 0; int last = 1111;
    for (;;) { int now = 0; for (int i = 0; i < 100000; i++) now = hit(&hp); if (now != last) { printf("game: cheat %s\n", now == 2222 ? "ON" : "OFF"); fflush(stdout); last = now; } }
}
int main(void) {
    freopen("C:\\fullscreen.txt", "w", stdout);
    WNDCLASSA c = { 0, proc, 0, 0, GetModuleHandleA(0), 0, LoadCursor(0, IDC_ARROW), 0, 0, "LabGame" };
    AddVectoredExceptionHandler(1, crash); printf("proc %p\n", proc);
    RegisterClassA(&c);
    printf("address %p\n", damage);
    HWND w = CreateWindowExA(0, "LabGame", "Lab Game", WS_POPUP | WS_VISIBLE, 0, 0, 1152, 720, 0, 0, c.hInstance, 0);
    printf("game: window %p error %lu\n", w, GetLastError());
    SetForegroundWindow(w);
    HANDLE m = CreateFileMappingA(INVALID_HANDLE_VALUE, 0, PAGE_READWRITE, 0, 4096, "sdgame");
    *(ULONG_PTR*)MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0) = (ULONG_PTR)damage;
    CreateThread(0, 0, play, 0, 0, 0);
    DWORD end = GetTickCount() + 60000; MSG msg;
    while (GetTickCount() < end) { while (PeekMessageA(&msg, 0, 0, 0, PM_REMOVE)) DispatchMessageA(&msg); Sleep(10); }
    printf("game: end, %s\n", IsIconic(w) ? "MINIMISED" : GetForegroundWindow() == w ? "IN FRONT" : "BEHIND"); fflush(stdout);
    ExitProcess(0);
}
