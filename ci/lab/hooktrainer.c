/* Works like the common trainers: a jump out of the middle of the game's code into memory of its own, which is
 * rewritten in place when the cheat changes. */
#include <windows.h>
#include <stdio.h>
#include <string.h>
#define N 6
struct shared { volatile LONG ready, quit, beat; void *address[N]; volatile int value[N]; };
#ifdef _WIN64
#define LEN 6
#else
#define LEN 6
#endif
int main(int argc, char **argv) {
    int rounds = argc > 1 ? atoi(argv[1]) : 24, good = 0, worst = 0; HANDLE m = 0;
    for (int i = 0; i < 100 && !m; i++) { m = OpenFileMappingA(FILE_MAP_ALL_ACCESS, 0, "sdhook"); if (!m) Sleep(200); }
    struct shared *s = MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0); while (!s->ready) Sleep(50); Sleep(4000);
    HANDLE p = OpenProcess(PROCESS_ALL_ACCESS, 0, s->ready); unsigned char original[N][LEN]; char *cave[N] = { 0 };
    for (int i = 0; i < N; i++) {
        ReadProcessMemory(p, s->address[i], original[i], LEN, 0);
        for (char *at = (char*)(((ULONG_PTR)s->address[i] & ~0xffffull) + 0x100000 * (i + 1)); !cave[i]; at += 0x10000) cave[i] = VirtualAllocEx(p, at, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
    }
    for (int r = 0; r < rounds; r++) {
        int i = r % N, on = (r / N) % 2 == 0, want = on ? 5000 + r : 950;
        if (on) {
            unsigned char code[16] = { 0xc7, 0x06 }; int back = (int)((char*)s->address[i] + LEN - (cave[i] + 11)), out = (int)(cave[i] - ((char*)s->address[i] + 5));
            memcpy(code + 2, &want, 4); code[6] = 0xe9; memcpy(code + 7, &back, 4); /* mov [esi], value; jmp back */
            WriteProcessMemory(p, cave[i], code, 11, 0);
            unsigned char jump[LEN] = { 0xe9, 0, 0, 0, 0, 0x90 }; memcpy(jump + 1, &out, 4); WriteProcessMemory(p, s->address[i], jump, LEN, 0);
        } else WriteProcessMemory(p, s->address[i], original[i], LEN, 0);
        keybd_event(VK_NUMPAD1, 0, 0, 0); Sleep(150); keybd_event(VK_NUMPAD1, 0, KEYEVENTF_KEYUP, 0);
        int t = 150; while (t < 6000 && s->value[i] != want) { Sleep(10); t += 10; }
        if (t < 6000) good++; else printf("round %d place %d %s: want %d, game does %d\n", r, i, on ? "on" : "off", want, s->value[i]); if (t > worst) worst = t;
        LONG b = s->beat; Sleep(200); if (s->beat == b) { Sleep(3000); if (s->beat == b) { printf("GAME STOPPED in round %d\n", r); return 2; } }
    }
    printf("RESULT %d of %d hooks active, slowest %d ms\n", good, rounds, worst); s->quit = 1; return good == rounds ? 0 : 1;
}
