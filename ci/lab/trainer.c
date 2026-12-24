/* Does what trainers do to another process, then checks whether the running code noticed. */
#include <windows.h>
#include <stdio.h>
#define N 10
struct shared { volatile LONG ready, quit, beat; void *addr[N]; volatile int value[N]; volatile int data; };
struct shared *s; HANDLE p; int ptr;
static int wait_for(volatile int *v, int want, int ms) { for (int t = 0; t < ms; t += 20) { if (*v == want) return t; Sleep(20); } return -1; }
static void alive(void) { LONG b = s->beat; Sleep(300); if (s->beat == b) { printf("  GAME STOPPED\n"); fflush(stdout); ExitProcess(2); } }
static const char *say(int t) { static char b[40]; if (t < 0) return "NOT SEEN"; sprintf(b, "seen after %d ms", t); return b; }
/* mov eax, imm32; ret */
static void code(unsigned char *c, int v) { c[0] = 0xb8; memcpy(c + 1, &v, 4); c[5] = 0xc3; }
int main(void) {
    HANDLE m = 0; for (int i = 0; i < 100 && !m; i++) { m = OpenFileMappingA(FILE_MAP_ALL_ACCESS, 0, "sdlab"); if (!m) Sleep(200); }
    s = MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0); while (!s->ready) Sleep(50); Sleep(1500);
    p = OpenProcess(PROCESS_ALL_ACCESS, 0, s->ready); printf("OpenProcess %s\n", p ? "ok" : "FAILED");
    SIZE_T n = 0; unsigned char c[16], b[16]; DWORD old; int v = 77; BOOL ok;
    ok = WriteProcessMemory(p, *(void **)((char*)s + 2048), &v, 4, &n); printf("data write      ok=%d %s\n", ok, say(wait_for(&s->data, 77, 1500)));
    code(c, 2001); ok = WriteProcessMemory(p, s->addr[1], c, 6, &n); ReadProcessMemory(p, s->addr[1], b, 6, &n);
    printf("code write only ok=%d bytes=%s %s\n", ok, memcmp(b, c, 6) ? "UNCHANGED" : "changed", say(wait_for(&s->value[1], 2001, 1500))); alive();
    FlushInstructionCache(p, s->addr[1], 6); printf("  + flush       %s\n", say(wait_for(&s->value[1], 2001, 1000)));
    ok = VirtualProtectEx(p, s->addr[1], 6, PAGE_EXECUTE_READWRITE, &old); printf("  + protect rwx ok=%d %s\n", ok, say(wait_for(&s->value[1], 2001, 1000)));
    ok = VirtualProtectEx(p, s->addr[1], 6, PAGE_EXECUTE_READ, &old); printf("  + protect rx  ok=%d %s\n", ok, say(wait_for(&s->value[1], 2001, 1000)));
    ok = VirtualProtectEx(p, s->addr[1], 6, PAGE_READWRITE, &old) && VirtualProtectEx(p, s->addr[1], 6, PAGE_EXECUTE_READ, &old); printf("  + rw then rx  ok=%d %s\n", ok, say(wait_for(&s->value[1], 2001, 1000))); alive();
    code(c, 2002); VirtualProtectEx(p, s->addr[2], 6, PAGE_EXECUTE_READWRITE, &old); ok = WriteProcessMemory(p, s->addr[2], c, 6, &n); VirtualProtectEx(p, s->addr[2], 6, old, &old);
    printf("rwx+write+back  ok=%d %s\n", ok, say(wait_for(&s->value[2], 2002, 1500))); alive();
    code(c, 2003); VirtualProtectEx(p, s->addr[3], 6, PAGE_EXECUTE_READWRITE, &old); Sleep(500); ok = WriteProcessMemory(p, s->addr[3], c, 6, &n);
    printf("rwx,wait,write  ok=%d %s\n", ok, say(wait_for(&s->value[3], 2003, 1500))); alive();
    { /* the change is undone when the player switches the cheat off */
      code(c, 2013); ok = WriteProcessMemory(p, s->addr[3], c, 6, &n); printf("second write    ok=%d %s\n", ok, say(wait_for(&s->value[3], 2013, 1500))); alive(); }
    { unsigned char *cave = VirtualAllocEx(p, 0, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE); code(c, 2004); WriteProcessMemory(p, cave, c, 6, &n);
#ifdef _WIN64
      unsigned char j[12] = {0x48,0xb8}; memcpy(j + 2, &cave, 8); j[10] = 0xff; j[11] = 0xe0; int len = 12;
#else
      unsigned char j[5] = {0xe9}; int rel = cave - ((unsigned char*)s->addr[4] + 5); memcpy(j + 1, &rel, 4); int len = 5;
#endif
      ok = WriteProcessMemory(p, s->addr[4], j, len, &n); printf("jump to cave    ok=%d %s\n", ok, say(wait_for(&s->value[4], 2004, 1500))); alive(); }
    { /* whole-code-section refresh, as a helper program could do after every hotkey */
      code(c, 2005); WriteProcessMemory(p, s->addr[5], c, 6, &n); int before = wait_for(&s->value[5], 2005, 800); LARGE_INTEGER a, z, f; QueryPerformanceFrequency(&f); QueryPerformanceCounter(&a);
      char *lo = (char*)s->addr[0], *hi = (char*)s->addr[9] + 4096; ok = VirtualProtectEx(p, lo, hi - lo, PAGE_EXECUTE_READWRITE, &old); BOOL ok2 = VirtualProtectEx(p, lo, hi - lo, PAGE_EXECUTE_READ, &old); QueryPerformanceCounter(&z);
      printf("section refresh before=%d ok=%d%d %.1fms %s\n", before, ok, ok2, (z.QuadPart - a.QuadPart) * 1e3 / f.QuadPart, say(wait_for(&s->value[5], 2005, 1500))); alive(); }
    LONG t = s->beat; Sleep(2000); printf("speed %ld loops/2s\n", s->beat - t); s->quit = 1; return 0;
}
