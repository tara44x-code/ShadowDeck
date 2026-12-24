/*
 * ShadowDeck trainer sync.
 *
 * Box64 translates game code once and re-reads it only when the game itself writes to it. A trainer writes from
 * another process, so its code patches land in memory but the old translation keeps running. This helper watches
 * the game's code for such patches and makes Box64 drop the translation of exactly the pages that changed: it takes
 * the execute right away for an instant and gives it back, with the game paused in between.
 *
 * It only refreshes code that something else has already changed. It never changes any code or data itself.
 *
 * Usage: sdsync.exe game.exe
 */
#include <windows.h>
#include <tlhelp32.h>
#include <psapi.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define PAGE 4096
#define MAX_REGIONS 256
#define MAX_THREADS 512
#define MAX_REFRESH 30 /* per minute: a page that changes more often is the game's own doing */
#define INTERVAL 250
#define LOG_LINES 400

struct region { char *base; SIZE_T size; unsigned char *copy; unsigned char *count; };
static struct region regions[MAX_REGIONS];
static int regionCount;
static unsigned char buffer[PAGE * 64];

/* Read by the app to show whether patches arrive, and copied into the game's error log. */
static void report(const char *format, ...) {
    static int lines;
    char line[256], path[MAX_PATH];
    va_list args;
    if (lines++ >= LOG_LINES) return;
    va_start(args, format);
    vsnprintf(line, sizeof(line), format, args);
    va_end(args);
    printf("sdsync: %s\n", line);
    fflush(stdout);
    GetModuleFileNameA(NULL, path, sizeof(path) - 4);
    lstrcatA(path, ".log");
    FILE *file = fopen(path, lines == 1 ? "w" : "a");
    if (file) { fprintf(file, "%s\n", line); fclose(file); }
}

static DWORD findProcess(const char *name) {
    HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    PROCESSENTRY32 entry = { sizeof(entry) };
    DWORD pid = 0;
    if (snapshot == INVALID_HANDLE_VALUE) return 0;
    for (BOOL ok = Process32First(snapshot, &entry); ok; ok = Process32Next(snapshot, &entry))
        if (!lstrcmpiA(entry.szExeFile, name)) pid = entry.th32ProcessID;
    CloseHandle(snapshot);
    return pid;
}

static BOOL isCode(DWORD protect) {
    return (protect & (PAGE_EXECUTE | PAGE_EXECUTE_READ | PAGE_EXECUTE_READWRITE | PAGE_EXECUTE_WRITECOPY)) && !(protect & (PAGE_GUARD | PAGE_NOACCESS));
}

/* The game's program and its own libraries, not Windows itself. */
static void collect(HANDLE process) {
    MEMORY_BASIC_INFORMATION info;
    char path[MAX_PATH];
    void *checked = NULL;
    BOOL own = FALSE;
    for (char *address = NULL; VirtualQueryEx(process, address, &info, sizeof(info)); address = (char*)info.BaseAddress + info.RegionSize) {
        if ((char*)info.BaseAddress + info.RegionSize <= address && address) break;
        if (info.State != MEM_COMMIT || info.Type != MEM_IMAGE || !isCode(info.Protect)) continue;
        if (info.AllocationBase != checked) {
            checked = info.AllocationBase;
            path[0] = 0;
            GetMappedFileNameA(process, checked, path, sizeof(path));
            CharLowerA(path);
            own = path[0] && !strstr(path, "\\windows\\");
        }
        if (!own || regionCount == MAX_REGIONS) continue;
        struct region *r = &regions[regionCount];
        r->base = info.BaseAddress;
        r->size = info.RegionSize;
        r->copy = VirtualAlloc(NULL, r->size, MEM_COMMIT, PAGE_READWRITE);
        r->count = calloc(r->size / PAGE, 1);
        if (r->copy && r->count && ReadProcessMemory(process, r->base, r->copy, r->size, NULL)) regionCount++;
    }
}

static int pauseThreads(DWORD pid, HANDLE *threads) {
    HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPTHREAD, 0);
    THREADENTRY32 entry = { sizeof(entry) };
    int count = 0;
    if (snapshot == INVALID_HANDLE_VALUE) return 0;
    for (BOOL ok = Thread32First(snapshot, &entry); ok && count < MAX_THREADS; ok = Thread32Next(snapshot, &entry)) {
        if (entry.th32OwnerProcessID != pid) continue;
        HANDLE thread = OpenThread(THREAD_SUSPEND_RESUME | THREAD_GET_CONTEXT, FALSE, entry.th32ThreadID);
        if (!thread) continue;
        if (SuspendThread(thread) == (DWORD)-1) { CloseHandle(thread); continue; }
        /* Suspension is asynchronous; reading the context waits until the thread has really stopped. */
        CONTEXT context;
        context.ContextFlags = CONTEXT_CONTROL;
        GetThreadContext(thread, &context);
        threads[count++] = thread;
    }
    CloseHandle(snapshot);
    return count;
}

static void refresh(HANDLE process, char *page) {
    MEMORY_BASIC_INFORMATION info;
    DWORD old, ignored;
    if (!VirtualQueryEx(process, page, &info, sizeof(info)) || !isCode(info.Protect)) return;
    if (VirtualProtectEx(process, page, PAGE, PAGE_READWRITE, &old)) VirtualProtectEx(process, page, PAGE, old, &ignored);
}

int main(int argc, char **argv) {
    static HANDLE threads[MAX_THREADS];
    static char *changed[1024];
    DWORD pid = 0;
    if (argc < 2) return 1;
    /* Some launchers pass the quotes on as part of the name. */
    char *name = argv[1];
    size_t length = strlen(name);
    if (length > 2 && name[0] == '"' && name[length - 1] == '"') { name[length - 1] = 0; argv[1] = name + 1; }

    HANDLE single = CreateMutexA(NULL, TRUE, "ShadowDeckTrainerSync");
    if (GetLastError() == ERROR_ALREADY_EXISTS) return 0;
    for (int i = 0; i < 60 && !(pid = findProcess(argv[1])); i++) Sleep(500);
    HANDLE process = pid ? OpenProcess(PROCESS_ALL_ACCESS, FALSE, pid) : NULL;
    if (!process) { report("error game %s not found", argv[1]); return 2; }
    collect(process);
    SIZE_T total = 0;
    for (int i = 0; i < regionCount; i++) total += regions[i].size;
    report("watching %d region(s), %u KB of %s", regionCount, (unsigned)(total / 1024), argv[1]);
    DWORD interval = INTERVAL, minute = GetTickCount(), slowest = 0;

    while (WaitForSingleObject(process, interval) == WAIT_TIMEOUT) {
        int count = 0;
        DWORD start = GetTickCount();
        if (start - minute > 60000) {
            minute = start;
            for (int i = 0; i < regionCount; i++) memset(regions[i].count, 0, regions[i].size / PAGE);
        }
        for (int i = 0; i < regionCount; i++) {
            struct region *r = &regions[i];
            for (SIZE_T offset = 0; offset < r->size; offset += sizeof(buffer)) {
                SIZE_T part = min(sizeof(buffer), r->size - offset);
                if (!ReadProcessMemory(process, r->base + offset, buffer, part, NULL)) continue;
                if (!memcmp(buffer, r->copy + offset, part)) continue;
                for (SIZE_T p = 0; p < part; p += PAGE) {
                    if (!memcmp(buffer + p, r->copy + offset + p, PAGE)) continue;
                    memcpy(r->copy + offset + p, buffer + p, PAGE);
                    unsigned char *seen = &r->count[(offset + p) / PAGE];
                    if (*seen < MAX_REFRESH && count < 1024) { (*seen)++; changed[count++] = r->base + offset + p; }
                }
            }
        }
        /* Never spend more than about a twentieth of one core on looking. */
        DWORD spent = GetTickCount() - start;
        interval = max(INTERVAL, min(spent * 20, 3000));
        if (spent > slowest + 20) { slowest = spent; report("scan takes %u ms", (unsigned)spent); }
        if (!count) continue;

        int paused = pauseThreads(pid, threads);
        for (int i = 0; i < count; i++) refresh(process, changed[i]);
        for (int i = 0; i < paused; i++) { ResumeThread(threads[i]); CloseHandle(threads[i]); }
        report("refreshed %d page(s), first %p, %d threads", count, changed[0], paused);
    }
    ReleaseMutex(single);
    return 0;
}
