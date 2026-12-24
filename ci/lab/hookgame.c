/* A game whose hot code runs through several pages; what a trainer changes sits in the middle of it. */
#include <windows.h>
#include <stdio.h>
#define N 6
#define STR2(x) #x
#define STR(x) STR2(x)
/* int f(int *hp): long body, one "sub [hp], 1" (5 bytes with padding) in the middle */
#ifdef _WIN64
#define ENTER "push %rsi\nmov %rcx, %rsi\nxor %eax, %eax\n"
#define HIT ".byte 0x83,0x2e,0x01,0x90,0x90,0x90\n"
#define LEAVE "pop %rsi\nret\n"
#define SYM(n) "hook" #n
#define HSYM(n) "hit" #n
#else
#define ENTER "push %esi\nmov 8(%esp), %esi\nxor %eax, %eax\n"
#define HIT ".byte 0x83,0x2e,0x01,0x90,0x90,0x90\n"
#define LEAVE "pop %esi\nret\n"
#define SYM(n) "_hook" #n
#define HSYM(n) "_hit" #n
#endif
#define HOOK(n, before, after) __asm__(".text\n.balign 4096\n.globl " SYM(n) "\n.globl " HSYM(n) "\n" SYM(n) ":\n" ENTER ".rept " #before "\nadd $1, %eax\n.endr\n" HSYM(n) ":\n" HIT ".rept " #after "\nadd $1, %eax\n.endr\n" LEAVE); int hook##n(volatile int *hp); extern unsigned char hit##n[];
HOOK(0, 10, 10) HOOK(1, 1500, 20) HOOK(2, 20, 1500) HOOK(3, 1364, 1364) HOOK(4, 3000, 3000) HOOK(5, 300, 300)
struct shared { volatile LONG ready, quit, beat; void *address[N]; volatile int value[N]; };
static struct shared *s;
static int (*volatile f[N])(volatile int *) = { hook0, hook1, hook2, hook3, hook4, hook5 };
static DWORD WINAPI worker(void *x) { volatile int hp; while (!s->quit) for (int i = 0; i < N; i++) { hp = 1000; for (int k = 0; k < 50; k++) f[i](&hp); } return 0; }
int main(int argc, char **argv) {
    unsigned char *a[N] = { hit0, hit1, hit2, hit3, hit4, hit5 };
    HANDLE m = CreateFileMappingA(INVALID_HANDLE_VALUE, 0, PAGE_READWRITE, 0, 4096, "sdhook");
    s = MapViewOfFile(m, FILE_MAP_ALL_ACCESS, 0, 0, 0);
    DWORD old;
    if (argc > 1) VirtualProtect((void*)((ULONG_PTR)hook0 & ~4095), 65536, PAGE_EXECUTE_READWRITE, &old); /* unpacked games look like this */
    for (int i = 0; i < N; i++) s->address[i] = a[i];
    for (int i = 0; i < 3; i++) CreateThread(0, 0, worker, 0, 0, 0);
    DWORD end = GetTickCount() + 170000;
    while (!s->quit && (int)(GetTickCount() - end) < 0) {
        for (int i = 0; i < N; i++) { volatile int hp = 1000; for (int k = 0; k < 50; k++) f[i](&hp); s->value[i] = hp; }
        s->beat++; s->ready = GetCurrentProcessId(); Sleep(1);
    }
    return 0;
}
