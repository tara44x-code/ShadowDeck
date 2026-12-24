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
 * It also starts the trainer (its path is in trainer.txt next to this program) once the code has been noted down, and
 * puts the game back in front: a full screen game minimises itself when the trainer's window takes the focus.
 *
 * Usage: sdsync.exe game.exe            watch the game and start the trainer
 *        sdsync.exe /front program.exe  bring that program's main window to the front
 *        sdsync.exe /window handle      bring one window to the front
 */
#include <windows.h>
#include <shellapi.h>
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
#define MAX_HOT 64
#define LOG_LINES 400

struct region { char *base; SIZE_T size; unsigned char *copy; unsigned char *count; };
static struct region regions[MAX_REGIONS];
static int regionCount;
static unsigned char buffer[PAGE * 256];
static HANDLE memory = INVALID_HANDLE_VALUE;
static WCHAR trainerName[MAX_PATH];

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

static void ownPath(WCHAR *path, const WCHAR *name) {
    GetModuleFileNameW(NULL, path, MAX_PATH);
    WCHAR *slash = wcsrchr(path, '\\');
    lstrcpyW(slash ? slash + 1 : path, name);
}

struct search { DWORD pid; HWND window; LONG area; };

static BOOL CALLBACK pickWindow(HWND window, LPARAM param) {
    struct search *search = (struct search*)param;
    WINDOWPLACEMENT place = { sizeof(place) };
    DWORD pid;
    GetWindowThreadProcessId(window, &pid);
    /* Not IsWindowVisible: the app hides the desktop itself, which makes every window on it count as invisible. */
    if (pid != search->pid || !(GetWindowLongW(window, GWL_STYLE) & WS_VISIBLE) || !GetWindowPlacement(window, &place)) return TRUE;
    RECT *rect = &place.rcNormalPosition;
    LONG area = (rect->right - rect->left) * (rect->bottom - rect->top);
    if (area > search->area) { search->area = area; search->window = window; }
    return TRUE;
}

/* Minimised windows count: that is exactly the case that needs help. */
static HWND mainWindow(DWORD pid) {
    struct search search = { pid, NULL, 0 };
    if (pid) EnumWindows(pickWindow, (LPARAM)&search);
    return search.window;
}

static BOOL isInFront(HWND window) {
    return !IsIconic(window) && GetForegroundWindow() == window;
}

static BOOL bringToFront(HWND window) {
    for (int i = 0; i < 12 && IsWindow(window); i++) {
        if (isInFront(window)) {
            /* Games may minimise themselves once more while they set the display up again. */
            Sleep(400);
            if (isInFront(window)) return TRUE;
        }
        /* Never waits for the game: it may be busy loading. */
        if (IsIconic(window)) ShowWindowAsync(window, SW_RESTORE);
        SetForegroundWindow(window);
        Sleep(300);
    }
    return FALSE;
}

static BOOL startTrainer(void) {
    static char text[MAX_PATH * 3 + 1];
    WCHAR file[MAX_PATH], path[MAX_PATH], folder[MAX_PATH];
    DWORD size = 0;
    ownPath(file, L"trainer.txt");
    HANDLE handle = CreateFileW(file, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE, NULL, OPEN_EXISTING, 0, NULL);
    if (handle == INVALID_HANDLE_VALUE) return FALSE;
    ReadFile(handle, text, sizeof(text) - 1, &size, NULL);
    CloseHandle(handle);
    text[size] = 0;
    if (!size || !MultiByteToWideChar(CP_UTF8, 0, text, -1, path, MAX_PATH)) return FALSE;
    lstrcpyW(folder, path);
    WCHAR *slash = wcsrchr(folder, '\\');
    if (!slash) return FALSE;
    lstrcpyW(trainerName, slash + 1);
    slash[slash == folder + 2 ? 1 : 0] = 0;
    INT_PTR result = (INT_PTR)ShellExecuteW(NULL, NULL, path, NULL, folder, SW_SHOWNOACTIVATE);
    if (result > 32) report("trainer started");
    else report("error trainer did not start, code %d", (int)result);
    return result > 32;
}

/* The trainer's window appears once; after that whoever switches windows does so on purpose. */
static DWORD WINAPI returnToGame(void *param) {
    DWORD game = (DWORD)(ULONG_PTR)param;
    char name[MAX_PATH];
    WideCharToMultiByte(CP_ACP, 0, trainerName, -1, name, sizeof(name), NULL, NULL);
    for (int i = 0; i < 120; i++) {
        HWND window = mainWindow(findProcess(name));
        if (window) {
            Sleep(2500);
            HWND front = mainWindow(game);
            if (!front) return 0;
            BOOL lost = !isInFront(front), done = bringToFront(front);
            report("game %s", !done ? "could not be brought back" : lost ? "brought back to the front" : "stayed in front");
            return 0;
        }
        Sleep(250);
    }
    report("error trainer showed no window");
    return 0;
}

static BOOL isCode(DWORD protect) {
    return (protect & (PAGE_EXECUTE | PAGE_EXECUTE_READ | PAGE_EXECUTE_READWRITE | PAGE_EXECUTE_WRITECOPY)) && !(protect & (PAGE_GUARD | PAGE_NOACCESS));
}

static BOOL readGame(HANDLE process, char *address, void *target, SIZE_T size) {
    if (memory == INVALID_HANDLE_VALUE) return ReadProcessMemory(process, address, target, size, NULL);
    OVERLAPPED at = { 0 };
    DWORD done = 0;
    at.Offset = (DWORD)(ULONG_PTR)address;
    at.OffsetHigh = (DWORD)((ULONG_PTR)address >> 32);
    return ReadFile(memory, target, (DWORD)size, &done, &at) && done == size;
}

/*
 * Every ReadProcessMemory call goes through Wine's server and stops the game for a moment, which takes seconds for a
 * big game. Linux offers the same memory as a file that is read directly. Only the game's own process matches the copy.
 */
static void openMemory(HANDLE process) {
    WIN32_FIND_DATAW found;
    WCHAR path[MAX_PATH];
    if (!regionCount) return;
    HANDLE search = FindFirstFileW(L"\\\\?\\unix\\proc\\*", &found);
    if (search == INVALID_HANDLE_VALUE) return;
    do {
        if (found.cFileName[0] < '1' || found.cFileName[0] > '9') continue;
        wsprintfW(path, L"\\\\?\\unix\\proc\\%s\\mem", found.cFileName);
        memory = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE, NULL, OPEN_EXISTING, 0, NULL);
        if (memory == INVALID_HANDLE_VALUE) continue;
        BOOL same = TRUE;
        for (int i = 0; i < regionCount && same; i++) {
            SIZE_T size = min(regions[i].size, sizeof(buffer));
            same = readGame(process, regions[i].base, buffer, size) && !memcmp(buffer, regions[i].copy, size);
        }
        if (same) break;
        CloseHandle(memory);
        memory = INVALID_HANDLE_VALUE;
    } while (FindNextFileW(search, &found));
    FindClose(search);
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

static char *changed[1024];
static int changedCount;

static void checkPage(struct region *r, SIZE_T offset, const unsigned char *now) {
    if (!memcmp(now, r->copy + offset, PAGE)) return;
    memcpy(r->copy + offset, now, PAGE);
    unsigned char *seen = &r->count[offset / PAGE];
    if (*seen >= MAX_REFRESH || changedCount == 1024) return;
    (*seen)++;
    changed[changedCount++] = r->base + offset;
}

static struct { struct region *region; SIZE_T offset; } hot[MAX_HOT];
static int hotCount;

static void remember(char *page) {
    for (int i = 0; i < hotCount; i++) if (hot[i].region->base + hot[i].offset == page) return;
    for (int i = 0; i < regionCount && hotCount < MAX_HOT; i++) {
        struct region *r = &regions[i];
        if (page < r->base || page >= r->base + r->size) continue;
        hot[hotCount].region = r;
        hot[hotCount++].offset = page - r->base;
        return;
    }
}

static void applyChanges(HANDLE process, DWORD pid) {
    static HANDLE threads[MAX_THREADS];
    if (!changedCount) return;
    int paused = pauseThreads(pid, threads);
    for (int i = 0; i < changedCount; i++) refresh(process, changed[i]);
    for (int i = 0; i < paused; i++) { ResumeThread(threads[i]); CloseHandle(threads[i]); }
    report("refreshed %d page(s), first %p, %d threads", changedCount, changed[0], paused);
    for (int i = 0; i < changedCount; i++) remember(changed[i]);
    changedCount = 0;
}

int main(int argc, char **argv) {
    DWORD pid = 0;
    if (argc < 2) return 1;
    if (argc > 2 && !lstrcmpiA(argv[1], "/window")) return !bringToFront((HWND)(ULONG_PTR)strtoull(argv[2], NULL, 0));
    BOOL front = argc > 2 && !lstrcmpiA(argv[1], "/front");
    char *name = argv[front ? 2 : 1];
    /* Some launchers pass the quotes on as part of the name. */
    size_t length = strlen(name);
    if (length > 2 && name[0] == '"' && name[length - 1] == '"') { name[length - 1] = 0; name++; }
    if (front) {
        HWND window = mainWindow(findProcess(name));
        return !window || !bringToFront(window);
    }

    HANDLE single = CreateMutexA(NULL, TRUE, "ShadowDeckTrainerSync");
    if (GetLastError() == ERROR_ALREADY_EXISTS) {
        /* Already watching: only the trainer is wanted again. */
        if (startTrainer()) returnToGame((void*)(ULONG_PTR)findProcess(name));
        return 0;
    }
    for (int i = 0; i < 30 && !(pid = findProcess(name)); i++) Sleep(500);
    HANDLE process = pid ? OpenProcess(PROCESS_ALL_ACCESS, FALSE, pid) : NULL;
    if (!process) {
        report("error game %s not found", name);
        startTrainer();
        return 2;
    }
    collect(process);
    openMemory(process);
    SIZE_T total = 0;
    for (int i = 0; i < regionCount; i++) total += regions[i].size;
    report("watching %d region(s), %u KB of %s, %s", regionCount, (unsigned)(total / 1024), name, memory != INVALID_HANDLE_VALUE ? "direct" : "through the server");
    if (startTrainer()) CloseHandle(CreateThread(NULL, 0, returnToGame, (void*)(ULONG_PTR)pid, 0, NULL));

    DWORD minute = GetTickCount(), next = minute, slowest = 0;
    while (WaitForSingleObject(process, INTERVAL) == WAIT_TIMEOUT) {
        DWORD start = GetTickCount();
        if (start - minute > 60000) {
            minute = start;
            for (int i = 0; i < regionCount; i++) memset(regions[i].count, 0, regions[i].size / PAGE);
        }
        /* Cheats are switched on and off in the same places, so those get an answer at once. */
        for (int i = 0; i < hotCount; i++)
            if (readGame(process, hot[i].region->base + hot[i].offset, buffer, PAGE)) checkPage(hot[i].region, hot[i].offset, buffer);
        applyChanges(process, pid);
        if ((LONG)(start - next) < 0) continue;

        for (int i = 0; i < regionCount; i++) {
            struct region *r = &regions[i];
            for (SIZE_T offset = 0; offset < r->size; offset += sizeof(buffer)) {
                SIZE_T part = min(sizeof(buffer), r->size - offset);
                if (!readGame(process, r->base + offset, buffer, part) || !memcmp(buffer, r->copy + offset, part)) continue;
                for (SIZE_T p = 0; p < part; p += PAGE) checkPage(r, offset + p, buffer + p);
            }
        }
        DWORD spent = GetTickCount() - start;
        /* About a twentieth of one core, or a fifth when reading is slow: an answer within 20 seconds still matters. */
        next = GetTickCount() + min(spent * (memory != INVALID_HANDLE_VALUE ? 19 : 4), 15000);
        if (!slowest || spent > slowest * 2) { slowest = max(spent, 1); report("scan takes %u ms", (unsigned)spent); }
        applyChanges(process, pid);
    }
    ReleaseMutex(single);
    return 0;
}
