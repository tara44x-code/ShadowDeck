/* A plain trainer: only WriteProcessMemory. Everything it expects must come from sdsync. */
#include <windows.h>
#include <stdio.h>
#define N 10
struct shared { volatile LONG ready, quit, beat; void *addr[N]; volatile int value[N]; volatile int data; };
int main(int argc, char **argv) {
    int rounds = argc > 1 ? atoi(argv[1]) : 20, good = 0, worst = 0; HANDLE m = 0;
    for (int i = 0; i < 100 && !m; i++) { m = OpenFileMappingA(FILE_MAP_ALL_ACCESS, 0, "sdlab"); if (!m) Sleep(200); }
    struct shared *s = MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0); while (!s->ready) Sleep(50); Sleep(2500);
    HANDLE p = OpenProcess(PROCESS_ALL_ACCESS, 0, s->ready); unsigned char original[N][6], c[6] = {0xb8,0,0,0,0,0xc3};
    for (int i = 0; i < N; i++) ReadProcessMemory(p, s->addr[i], original[i], 6, 0);
    for (int r = 0; r < rounds; r++) {
        int i = r % N, on = (r / N) % 2 == 0, want = on ? 5000 + r : 1000 + i; memcpy(c + 1, &want, 4);
        WriteProcessMemory(p, s->addr[i], on ? c : original[i], 6, 0);
        int t = 0; while (t < 4000 && s->value[i] != want) { Sleep(10); t += 10; }
        if (t < 4000) good++; else printf("round %d not seen\n", r); if (t > worst) worst = t;
        LONG b = s->beat; Sleep(150); if (s->beat == b) { Sleep(2000); if (s->beat == b) { printf("GAME STOPPED in round %d\n", r); return 2; } }
    }
    printf("RESULT %d of %d patches active, slowest %d ms\n", good, rounds, worst); s->quit = 1; return good == rounds ? 0 : 1;
}
