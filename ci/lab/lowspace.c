/* Preloaded into Box64, makes its memory look like on Android: addresses end at 0x8000000000, and memory without a
 * wish comes from right below that. Box64 asks the kernel through syscall(), libraries through mmap().
 * gcc -shared -fPIC -nostdlib */
#define LIMIT 0x8000000000ul
#define NR_MMAP 222
#define FIXED 0x10
#define NOREPLACE 0x100000
#define EXPORT __attribute__((visibility("default")))
extern int *__errno_location(void);
static unsigned long next = 0x7ff0000000ul;

static long call(long nr, long a, long b, long c, long d, long e, long f) {
    register long x8 __asm__("x8") = nr, x0 __asm__("x0") = a, x1 __asm__("x1") = b, x2 __asm__("x2") = c, x3 __asm__("x3") = d, x4 __asm__("x4") = e, x5 __asm__("x5") = f;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x8), "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5) : "memory", "cc");
    return x0;
}

static long place(unsigned long wish, unsigned long size, long prot, long flags, long fd, long offset) {
    if (flags & (FIXED | NOREPLACE)) return wish >= LIMIT || wish + size > LIMIT ? -12 : call(NR_MMAP, wish, size, prot, flags, fd, offset);
    if (wish && wish + size < LIMIT) {
        long at = call(NR_MMAP, wish, size, prot, flags | NOREPLACE, fd, offset);
        if (at > 0) return at;
    }
    unsigned long room = (size + 0x1ffff) & ~0xfffful;
    for (int i = 0; i < 4096; i++) {
        long at = call(NR_MMAP, __atomic_sub_fetch(&next, room, __ATOMIC_SEQ_CST), size, prot, flags | NOREPLACE, fd, offset);
        if (at != -17) return at;
    }
    return -12;
}

static long result(long value) {
    if (value < 0 && value > -4096) { *__errno_location() = (int)-value; return -1; }
    return value;
}

EXPORT void *mmap(void *wish, unsigned long size, int prot, int flags, int fd, long offset) { return (void*)result(place((unsigned long)wish, size, prot, flags, fd, offset)); }
EXPORT void *mmap64(void *wish, unsigned long size, int prot, int flags, int fd, long offset) { return mmap(wish, size, prot, flags, fd, offset); }
EXPORT long syscall(long nr, long a, long b, long c, long d, long e, long f) {
    return result(nr == NR_MMAP ? place(a, b, c, (int)d, (int)e, f) : call(nr, a, b, c, d, e, f));
}
