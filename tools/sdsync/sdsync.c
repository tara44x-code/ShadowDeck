/*
 * ShadowDeck trainer sync.
 *
 * Box64 translates game code once and re-reads it only when the game itself writes to it. A trainer writes from
 * another process, so its code patches land in memory but the old translation keeps running. This helper watches
 * the game's code after every trainer key and makes Box64 drop the translation of exactly the pages that changed: it
 * takes the execute right away for an instant and gives it back, with the game paused in between, and then lets the
 * game itself write the same bytes once more. Watching after key presses, letting the game write and remembering the
 * places are ideas taken from CT.ENGINE (github.com/tara44x-code/CT.ENGINE).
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
#define TICK 100
#define WATCH_AFTER_KEY 20000 /* trainers search the game before they patch it, which is slow under Box64 */
#define MAX_HOT 64
#define LOG_LINES 600

struct region { char *base; SIZE_T size; unsigned char *copy; unsigned char *count; char *module; };
static struct region regions[MAX_REGIONS];
static int regionCount;
static unsigned char buffer[PAGE * 256];
static HANDLE memory = INVALID_HANDLE_VALUE;
static WCHAR trainerName[MAX_PATH];
static char *gameModule;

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

static HANDLE trainerProcess;

static BOOL startTrainer(void) {
    static char text[MAX_PATH * 6 + 2];
    static WCHAR path[MAX_PATH * 2];
    WCHAR file[MAX_PATH], folder[MAX_PATH];
    DWORD size = 0;
    ownPath(file, L"trainer.txt");
    HANDLE handle = CreateFileW(file, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE, NULL, OPEN_EXISTING, 0, NULL);
    if (handle == INVALID_HANDLE_VALUE) return FALSE;
    ReadFile(handle, text, sizeof(text) - 1, &size, NULL);
    CloseHandle(handle);
    text[size] = 0;
    if (!size || !MultiByteToWideChar(CP_UTF8, 0, text, -1, path, MAX_PATH * 2)) return FALSE;
    /* Second line: the folder to start in. */
    WCHAR *line = wcschr(path, '\n');
    if (line) *line = 0;
    lstrcpyW(folder, path);
    WCHAR *slash = wcsrchr(folder, '\\');
    if (!slash) return FALSE;
    lstrcpyW(trainerName, slash + 1);
    slash[slash == folder + 2 ? 1 : 0] = 0;
    SHELLEXECUTEINFOW info = { sizeof(info) };
    info.fMask = SEE_MASK_NOCLOSEPROCESS | SEE_MASK_FLAG_NO_UI;
    info.lpFile = path;
    info.lpDirectory = line ? line + 1 : folder;
    info.nShow = SW_SHOWNOACTIVATE;
    trainerProcess = NULL;
    if (ShellExecuteExW(&info)) {
        trainerProcess = info.hProcess;
        report("trainer started");
        return TRUE;
    }
    report("error trainer did not start, code %d", (int)GetLastError());
    return FALSE;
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
        /* Some unpack themselves and go on in another process, so a while passes before this counts. */
        if (i > 20 && trainerProcess && WaitForSingleObject(trainerProcess, 0) == WAIT_OBJECT_0 && !findProcess(name)) {
            DWORD code = 0;
            GetExitCodeProcess(trainerProcess, &code);
            report("error trainer closed by itself, code %x", (unsigned)code);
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
            size_t length = strlen(path);
            if (own && !gameModule && length > 4 && !strcmp(path + length - 4, ".exe")) gameModule = checked;
        }
        if (!own || regionCount == MAX_REGIONS) continue;
        struct region *r = &regions[regionCount];
        r->base = info.BaseAddress;
        r->module = info.AllocationBase;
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

static BOOL refresh(HANDLE process, char *page) {
    MEMORY_BASIC_INFORMATION info;
    DWORD old, ignored;
    if (!VirtualQueryEx(process, page, &info, sizeof(info)) || !isCode(info.Protect)) return FALSE;
    return VirtualProtectEx(process, page, PAGE, PAGE_READWRITE, &old) && VirtualProtectEx(process, page, PAGE, old, &ignored);
}

struct change { char *address; SIZE_T size; };
static struct change changes[512];
static int changeCount;

/* DWORD WINAPI touch(table): writes every byte of each range back over itself. From CT.ENGINE, tools/stubs. */
static const unsigned char TOUCH32[] = {
    0x56, 0x57, 0x8b, 0x4c, 0x24, 0x0c, 0x8b, 0x31, 0x8d, 0x79, 0x04,             /* esi = count, edi = entries */
    0x85, 0xf6, 0x74, 0x17, 0x8b, 0x17, 0x8b, 0x4f, 0x04,                         /* edx = address, ecx = size */
    0x85, 0xc9, 0x74, 0x08, 0x8a, 0x02, 0x88, 0x02, 0x42, 0x49, 0xeb, 0xf4,
    0x83, 0xc7, 0x08, 0x4e, 0xeb, 0xe5, 0x5f, 0x5e, 0x31, 0xc0, 0xc2, 0x04, 0x00 };
static const unsigned char TOUCH64[] = {
    0x4c, 0x8b, 0x01, 0x4c, 0x8d, 0x49, 0x08,                                     /* r8 = count, r9 = entries */
    0x4d, 0x85, 0xc0, 0x74, 0x21, 0x49, 0x8b, 0x11, 0x4d, 0x8b, 0x51, 0x08,       /* rdx = address, r10 = size */
    0x4d, 0x85, 0xd2, 0x74, 0x0c, 0x8a, 0x02, 0x88, 0x02, 0x48, 0xff, 0xc2, 0x49, 0xff, 0xca, 0xeb, 0xef,
    0x49, 0x83, 0xc1, 0x10, 0x49, 0xff, 0xc8, 0xeb, 0xda, 0x31, 0xc0, 0xc3 };

static BOOL touch(HANDLE process) {
    static unsigned char table[16 + 512 * 16];
    static DWORD old[512];
    BOOL narrow = FALSE, done = FALSE;
    DWORD ignored, code = 1;
    int width, used = 0;
    IsWow64Process(process, &narrow);
    width = narrow ? 4 : 8;
#define PUT(v) do { ULONG_PTR value = (ULONG_PTR)(v); memcpy(table + used, &value, width); used += width; } while (0)
    PUT(changeCount);
    for (int i = 0; i < changeCount; i++) { PUT(changes[i].address); PUT(changes[i].size); }
    char *place = VirtualAllocEx(process, NULL, 256 + used, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
    if (!place) return FALSE;
    if (WriteProcessMemory(process, place, narrow ? TOUCH32 : TOUCH64, narrow ? sizeof(TOUCH32) : sizeof(TOUCH64), NULL)
        && WriteProcessMemory(process, place + 256, table, used, NULL)) {
        for (int i = 0; i < changeCount; i++) if (!VirtualProtectEx(process, changes[i].address, changes[i].size, PAGE_EXECUTE_READWRITE, &old[i])) old[i] = 0;
        BOOL writable = TRUE;
        for (int i = 0; i < changeCount; i++) if (!old[i]) writable = FALSE;
        HANDLE thread = writable ? CreateRemoteThread(process, NULL, 0, (LPTHREAD_START_ROUTINE)place, place + 256, 0, NULL) : NULL;
        if (thread) {
            done = WaitForSingleObject(thread, 5000) == WAIT_OBJECT_0 && GetExitCodeThread(thread, &code) && !code;
            CloseHandle(thread);
        }
        /* Backwards, so that ranges on the same page end with the right that was there first. */
        for (int i = changeCount; i-- > 0;) if (old[i]) VirtualProtectEx(process, changes[i].address, changes[i].size, old[i], &ignored);
        if (thread && !done) return FALSE; /* still running: its memory has to stay */
    }
    VirtualFreeEx(process, place, 0, MEM_RELEASE);
    return done;
}

static struct { struct region *region; SIZE_T offset; } hot[MAX_HOT];
static int hotCount, methods = 3;
static WCHAR placesFile[MAX_PATH];

static struct region *regionOf(char *address) {
    for (int i = 0; i < regionCount; i++) if (address >= regions[i].base && address < regions[i].base + regions[i].size) return &regions[i];
    return NULL;
}

static BOOL remember(char *page) {
    struct region *r = regionOf(page);
    for (int i = 0; i < hotCount; i++) if (hot[i].region->base + hot[i].offset == page) return FALSE;
    if (!r || hotCount == MAX_HOT) return FALSE;
    hot[hotCount].region = r;
    hot[hotCount++].offset = (page - r->base) & ~(SIZE_T)(PAGE - 1);
    return TRUE;
}

/* Pages of the game's program that a trainer has patched before, so that the next time is answered at once. */
static void loadPlaces(const char *name) {
    char file[MAX_PATH], line[64];
    WCHAR wide[MAX_PATH];
    snprintf(file, sizeof(file), "places-%s.txt", name);
    MultiByteToWideChar(CP_ACP, 0, file, -1, wide, MAX_PATH);
    ownPath(placesFile, wide);
    FILE *in = _wfopen(placesFile, L"r");
    if (!in) return;
    while (fgets(line, sizeof(line), in)) remember(gameModule + (strtoull(line, NULL, 16) & ~(ULONGLONG)(PAGE - 1)));
    fclose(in);
}

static void savePlaces(void) {
    FILE *out = _wfopen(placesFile, L"w");
    if (!out) return;
    for (int i = 0; i < hotCount; i++) if (hot[i].region->module == gameModule) fprintf(out, "%llx\n", (ULONGLONG)(hot[i].region->base + hot[i].offset - gameModule));
    fclose(out);
}

/* The trainer's own code, outside the game's program. It can be rewritten whenever the cheat changes. */
static void followJump(HANDLE process, char *at, const unsigned char *code) {
    MEMORY_BASIC_INFORMATION info;
    char *target;
    if (code[0] == 0xe9 || code[0] == 0xe8) { int distance; memcpy(&distance, code + 1, 4); target = at + 5 + distance; }
    else if (code[0] == 0xff && code[1] == 0x25 && !code[2] && !code[3] && !code[4] && !code[5]) memcpy(&target, code + 6, sizeof(target));
    else return;
    if (!((ULONG_PTR)at >> 32)) target = (char*)((ULONG_PTR)target & 0xffffffff);
    if (regionOf(target) || regionCount == MAX_REGIONS) return;
    if (!VirtualQueryEx(process, target, &info, sizeof(info)) || info.State != MEM_COMMIT || info.Type != MEM_PRIVATE || !isCode(info.Protect)) return;
    struct region *r = &regions[regionCount];
    r->base = info.BaseAddress;
    r->module = NULL;
    r->size = min(info.RegionSize, 64 * PAGE);
    r->copy = VirtualAlloc(NULL, r->size, MEM_COMMIT, PAGE_READWRITE);
    r->count = calloc(r->size / PAGE, 1);
    if (!r->copy || !r->count || !readGame(process, r->base, r->copy, r->size)) return;
    regionCount++;
    remember((char*)((ULONG_PTR)target & ~(ULONG_PTR)(PAGE - 1)));
    report("trainer code at %p, %u KB", r->base, (unsigned)(r->size / 1024));
}

static char *changed[1024];
static int changedCount;

static void checkPage(struct region *r, SIZE_T offset, const unsigned char *now) {
    if (!memcmp(now, r->copy + offset, PAGE)) return;
    unsigned char *seen = &r->count[offset / PAGE];
    if (*seen >= MAX_REFRESH || changedCount == 1024) { memcpy(r->copy + offset, now, PAGE); return; }
    (*seen)++;
    changed[changedCount++] = r->base + offset;
}

static void addRange(char *address, SIZE_T size) {
    if (changeCount == 512) return;
    changes[changeCount].address = address;
    changes[changeCount++].size = size;
}

static void applyChanges(HANDLE process, DWORD pid, const char *key, DWORD sinceKey) {
    static HANDLE threads[MAX_THREADS];
    static unsigned char now[PAGE + 16];
    if (!changedCount) return;
    /* Let the trainer finish writing first. */
    Sleep(60);
    changeCount = 0;
    int shown = 0, before = regionCount;
    for (int i = 0; i < changedCount; i++) {
        struct region *r = regionOf(changed[i]);
        SIZE_T offset = changed[i] - r->base;
        if (!readGame(process, changed[i], now, PAGE)) continue;
        for (int from = 0; from < PAGE; from++) {
            if (now[from] == r->copy[offset + from]) continue;
            int to = from + 1, last = to;
            for (; to < PAGE && to - last < 8; to++) if (now[to] != r->copy[offset + to]) last = to + 1;
            addRange(changed[i] + from, last - from);
            if (shown++ < 4) {
                char text[80] = "";
                const unsigned char *was = r->copy + offset + from;
                int n = min(last - from, 6), at = 0;
                for (int b = 0; b < n; b++) at += sprintf(text + at, "%02X ", was[b]);
                at += sprintf(text + at, "->");
                for (int b = 0; b < n; b++) at += sprintf(text + at, " %02X", now[from + b]);
                report("changed %p, %d bytes: %s", changed[i] + from, last - from, text);
            }
            unsigned char jump[16] = { 0 };
            memcpy(jump, now + from, min(14, PAGE - from));
            followJump(process, changed[i] + from, jump);
            from = last;
        }
        memcpy(r->copy + offset, now, PAGE);
    }
    /* A cave found just now may have been translated half written. */
    for (int i = before; i < regionCount && changedCount < 1024; i++) {
        changed[changedCount++] = regions[i].base;
        addRange(regions[i].base, PAGE);
    }
    int paused = 0, good = 0;
    if (methods & 1) {
        paused = pauseThreads(pid, threads);
        for (int i = 0; i < changedCount; i++) good += refresh(process, changed[i]);
        for (int i = 0; i < paused; i++) { ResumeThread(threads[i]); CloseHandle(threads[i]); }
    }
    const char *inside = !(methods & 2) ? "off" : !changeCount ? "nothing left to write" : touch(process) ? "written by the game" : "the game did not write";
    report("refreshed %d page(s), %d ok, first %p, %d threads, %s, key %s %u ms ago", changedCount, good, changed[0], paused, inside, key, (unsigned)sinceKey);
    BOOL learned = FALSE;
    for (int i = 0; i < changedCount; i++) learned |= remember(changed[i]);
    if (learned) savePlaces();
    changedCount = 0;
}

static DWORD scan(HANDLE process) {
    static DWORD slowest;
    DWORD start = GetTickCount();
    for (int i = 0; i < regionCount; i++) {
        struct region *r = &regions[i];
        for (SIZE_T offset = 0; offset < r->size; offset += sizeof(buffer)) {
            SIZE_T part = min(sizeof(buffer), r->size - offset);
            if (!readGame(process, r->base + offset, buffer, part) || !memcmp(buffer, r->copy + offset, part)) continue;
            for (SIZE_T p = 0; p < part; p += PAGE) checkPage(r, offset + p, buffer + p);
        }
    }
    DWORD spent = GetTickCount() - start;
    if (!slowest || spent > slowest * 2) { slowest = max(spent, 1); report("scan takes %u ms", (unsigned)spent); }
    return spent;
}

/* Name of a trainer key that went down since the last call, or NULL. */
static const char *pressedKey(void) {
    static const struct { int first, last; const char *name; } sets[] = {
        { VK_NUMPAD0, VK_NUMPAD9, "Num" }, { VK_F1, VK_F9, "F" }, { VK_F10, VK_F12, "F1" }, { '0', '9', "" }, { VK_MULTIPLY, VK_MULTIPLY, "Num*" }, { VK_ADD, VK_ADD, "Num+" },
        { VK_SUBTRACT, VK_SUBTRACT, "Num-" }, { VK_DECIMAL, VK_DECIMAL, "Num." }, { VK_DIVIDE, VK_DIVIDE, "Num/" }, { VK_HOME, VK_HOME, "Home" }, { VK_END, VK_END, "End" },
        { VK_INSERT, VK_INSERT, "Insert" }, { VK_DELETE, VK_DELETE, "Delete" }, { VK_PRIOR, VK_PRIOR, "PgUp" }, { VK_NEXT, VK_NEXT, "PgDn" } };
    static BOOL down[256];
    static char name[16];
    const char *found = NULL;
    for (int i = 0; i < (int)(sizeof(sets) / sizeof(sets[0])); i++) for (int key = sets[i].first; key <= sets[i].last; key++) {
        BOOL now = GetAsyncKeyState(key) < 0;
        if (now && !down[key]) {
            if (sets[i].first == sets[i].last) lstrcpyA(name, sets[i].name);
            else snprintf(name, sizeof(name), "%s%d", sets[i].name, key - sets[i].first + (sets[i].first == VK_F1 ? 1 : 0));
            found = name;
        }
        down[key] = now;
    }
    return found;
}

static void watch(HANDLE process, DWORD pid) {
    /* When to read all of the code after a key, in milliseconds. In between only the known places are read. */
    static const DWORD plan[] = { 700, 1600, 3000, 5000, 8000, 12000, 18000 };
    const int steps = sizeof(plan) / sizeof(plan[0]);
    BOOL direct = memory != INVALID_HANDLE_VALUE;
    DWORD minute = GetTickCount(), pressed = 0, idle = minute, polled = 0;
    char key[16] = "-";
    int step = steps;
    BOOL answered = TRUE;
    DWORD pause = direct ? 1000 : 60000;
    while (WaitForSingleObject(process, TICK) == WAIT_TIMEOUT) {
        DWORD now = GetTickCount();
        if (now - minute > 60000) {
            minute = now;
            for (int i = 0; i < regionCount; i++) memset(regions[i].count, 0, regions[i].size / PAGE);
        }
        const char *down = pressedKey();
        if (down) {
            lstrcpynA(key, down, sizeof(key));
            pressed = now;
            step = 0;
            answered = FALSE;
        }
        BOOL active = pressed && now - pressed < WATCH_AFTER_KEY;
        /* Slow reads stop the game for a moment, so they are only spent when a key was pressed. */
        if (hotCount && (direct || active) && now - polled >= (direct ? 0 : 400)) {
            polled = now;
            for (int i = 0; i < hotCount; i++)
                if (readGame(process, hot[i].region->base + hot[i].offset, buffer, PAGE)) checkPage(hot[i].region, hot[i].offset, buffer);
        }
        if (!changedCount) {
            if (step < steps && now - pressed >= plan[step]) {
                scan(process);
                now = GetTickCount();
                while (step < steps && now - pressed >= plan[step]) step++;
                idle = now;
            }
            else if (step == steps && now - idle > pause) {
                /* Trainers with buttons of their own need no key. Three hundredths of a core at most. */
                DWORD spent = scan(process);
                if (direct) pause = min(max(spent * 30, 1000), 15000);
                idle = GetTickCount();
            }
        }
        if (changedCount) {
            applyChanges(process, pid, key, pressed ? GetTickCount() - pressed : 0);
            answered = TRUE;
        }
        else if (!answered && step == steps) {
            report("key %s: the game's code did not change", key);
            answered = TRUE;
        }
    }
}

int main(int argc, char **argv) {
    DWORD pid = 0;
    if (argc < 2) return 1;
    if (argc > 2 && !lstrcmpiA(argv[1], "/window")) return !bringToFront((HWND)(ULONG_PTR)strtoull(argv[2], NULL, 0));
    BOOL front = argc > 2 && !lstrcmpiA(argv[1], "/front");
    if (argc > 2 && !front) methods = atoi(argv[2]); /* tests: 1 = rights only, 2 = written by the game only */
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
    if (!pid) {
        report("error game %s not found", name);
        startTrainer();
        return 2;
    }
    for (int run = 0; pid && run < 5; run++) {
        HANDLE process = OpenProcess(PROCESS_ALL_ACCESS, FALSE, pid);
        if (!process) break;
        regionCount = hotCount = 0;
        gameModule = NULL;
        memory = INVALID_HANDLE_VALUE;
        collect(process);
        openMemory(process);
        SIZE_T total = 0;
        for (int i = 0; i < regionCount; i++) total += regions[i].size;
        loadPlaces(name);
        report("watching %d region(s), %u KB of %s, %s, %d known place(s)", regionCount, (unsigned)(total / 1024), name, memory != INVALID_HANDLE_VALUE ? "direct" : "through the server", hotCount);
        if (run) {
            /* It is still tied to the process that has gone. */
            char trainer[MAX_PATH];
            WideCharToMultiByte(CP_ACP, 0, trainerName, -1, trainer, sizeof(trainer), NULL, NULL);
            HANDLE old = trainer[0] ? OpenProcess(PROCESS_TERMINATE, FALSE, findProcess(trainer)) : NULL;
            if (old) { TerminateProcess(old, 0); CloseHandle(old); Sleep(500); }
        }
        if (startTrainer()) CloseHandle(CreateThread(NULL, 0, returnToGame, (void*)(ULONG_PTR)pid, 0, NULL));
        watch(process, pid);
        report("game has ended");
        CloseHandle(process);
        if (memory != INVALID_HANDLE_VALUE) CloseHandle(memory);
        /* Some games replace their own process shortly after they start. */
        pid = 0;
        for (int i = 0; i < 20 && !(pid = findProcess(name)); i++) Sleep(500);
        if (pid) report("game was replaced by a new process");
    }
    ReleaseMutex(single);
    return 0;
}
