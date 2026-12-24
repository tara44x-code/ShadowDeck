/* Stand-in for a game: hot functions, each on its own page, called all the time. */
#include <windows.h>
#include <stdio.h>
#define N 10
#define HOT(i) __attribute__((noinline,noclone,aligned(4096),section(".text"))) int hot##i(volatile int *hp) { *hp -= 1; return 1000 + i; }
HOT(0) HOT(1) HOT(2) HOT(3) HOT(4) HOT(5) HOT(6) HOT(7) HOT(8) HOT(9)
typedef int (*fn)(volatile int *);
struct shared { volatile LONG ready, quit, beat; void *addr[N]; volatile int value[N]; volatile int data; } ;
struct shared *s;
static fn table[N];
static DWORD WINAPI worker(void *x) { volatile int hp = 0; for (;;) { for (int k = 0; k < 20000; k++) for (int i = 0; i < N; i++) table[i](&hp); if (s->quit) return 0; } }
int main(void) {
    HANDLE m = CreateFileMappingA(INVALID_HANDLE_VALUE, 0, PAGE_READWRITE, 0, 4096, "sdlab");
    s = MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0);
    fn f[N] = {hot0,hot1,hot2,hot3,hot4,hot5,hot6,hot7,hot8,hot9};
    for (int i = 0; i < N; i++) table[i] = f[i];
    static volatile int priv = 5; volatile int hp = 0;
    for (int i = 0; i < N; i++) s->addr[i] = (void*)f[i];
    s->data = (int)(INT_PTR)0;
    s->addr[0] = (void*)f[0];
    *(void * volatile *)((char*)s + 2048) = (void*)&priv;
    for (int i = 0; i < 3; i++) CreateThread(0, 0, worker, 0, 0, 0);
    DWORD end = GetTickCount() + 150000;
    for (;;) {
        for (int k = 0; k < 2000; k++) for (int i = 0; i < N; i++) s->value[i] = f[i](&hp);
        s->data = priv; s->beat++; s->ready = GetCurrentProcessId();
        if (s->quit || (int)(GetTickCount() - end) > 0) return 0;
        Sleep(1);
    }
}
