/* The Windows side of ShadowDeck's own desktop. Everything it is told lies in files next to it, in UTF-8,
 * because the bridge that starts it only carries short, plain command lines.
 *   desk.exe /start        keeps an empty desktop open, and therefore never ends
 *   desk.exe /run          starts what run.txt says (program, then arguments) and writes run.done when it has ended
 *   desk.exe /look         look.txt: wallpaper, or nothing, then one line per colour: index r g b
 *   desk.exe /copy         Ctrl+C in the program in front, then its text into clip.out
 *   desk.exe /paste        clip.in into the clipboard, then Ctrl+V
 *   desk.exe /close 0x1    asks one window to close
 */
#include <windows.h>
#include <shellapi.h>
#include <stdio.h>
#include <stdlib.h>

#define FOLDER L"C:\\ShadowDeck\\"

static WCHAR *readFile(const WCHAR *path) {
    HANDLE file = CreateFileW(path, GENERIC_READ, FILE_SHARE_READ, NULL, OPEN_EXISTING, 0, NULL);
    if (file == INVALID_HANDLE_VALUE) return NULL;
    DWORD size = GetFileSize(file, NULL), read = 0;
    char *bytes = calloc(1, size + 1);
    ReadFile(file, bytes, size, &read, NULL);
    CloseHandle(file);
    int length = MultiByteToWideChar(CP_UTF8, 0, bytes, read, NULL, 0);
    WCHAR *text = calloc(length + 1, sizeof(WCHAR));
    MultiByteToWideChar(CP_UTF8, 0, bytes, read, text, length);
    free(bytes);
    return text;
}

/* Under another name first, so that a reader never sees half of it. */
static void writeFile(const WCHAR *path, const char *bytes, DWORD size) {
    WCHAR temp[MAX_PATH];
    DWORD written;
    lstrcpynW(temp, path, MAX_PATH - 4);
    lstrcatW(temp, L".tm");
    HANDLE file = CreateFileW(temp, GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, 0, NULL);
    if (file == INVALID_HANDLE_VALUE) return;
    WriteFile(file, bytes, size, &written, NULL);
    CloseHandle(file);
    MoveFileExW(temp, path, MOVEFILE_REPLACE_EXISTING);
}

static WCHAR *line(WCHAR **rest) {
    WCHAR *start = *rest, *end = start;
    while (*end && *end != '\n') end++;
    *rest = *end ? end + 1 : end;
    *end = 0;
    if (end > start && end[-1] == '\r') end[-1] = 0;
    return start;
}

static int run(void) {
    WCHAR *text = readFile(FOLDER L"run.txt"), folder[2048];
    if (!text) return 1;
    WCHAR *program = line(&text), *arguments = line(&text), *extension = wcsrchr(program, '.');
    lstrcpynW(folder, program, 2048);
    WCHAR *slash = wcsrchr(folder, '\\');
    if (slash) slash[slash == folder + 2] = 0;

    WCHAR package[2048];
    SHELLEXECUTEINFOW info = {sizeof(info)};
    info.fMask = SEE_MASK_NOCLOSEPROCESS | SEE_MASK_FLAG_NO_UI;
    info.lpFile = program;
    info.lpParameters = arguments;
    info.lpDirectory = slash ? folder : NULL;
    info.nShow = SW_SHOWNORMAL;
    if (extension && !lstrcmpiW(extension, L".msi")) {
        _snwprintf(package, 2048, L"/i \"%ls\"", program);
        info.lpFile = L"msiexec.exe";
        info.lpParameters = package;
    }
    char answer[32] = "failed";
    if (ShellExecuteExW(&info)) {
        DWORD code = 0;
        if (info.hProcess) {
            WaitForSingleObject(info.hProcess, INFINITE);
            GetExitCodeProcess(info.hProcess, &code);
        }
        snprintf(answer, sizeof(answer), "%lu", code);
    }
    writeFile(FOLDER L"run.done", answer, strlen(answer));
    return 0;
}

static BOOL CALLBACK repaint(HWND window, LPARAM unused) {
    if (IsWindowVisible(window) && !IsIconic(window)) RedrawWindow(window, NULL, NULL, RDW_INVALIDATE | RDW_ERASE | RDW_FRAME | RDW_ALLCHILDREN);
    return TRUE;
}

static int look(void) {
    WCHAR *text = readFile(FOLDER L"look.txt");
    if (!text) return 1;
    WCHAR *wallpaper = line(&text);
    int places[40], count = 0;
    COLORREF colors[40];
    while (*text && count < 40) {
        int r, g, b;
        if (swscanf(line(&text), L"%d %d %d %d", &places[count], &r, &g, &b) == 4) colors[count++] = RGB(r, g, b);
    }
    if (count) SetSysColors(count, places, colors);
    SystemParametersInfoW(SPI_SETDESKWALLPAPER, 0, wallpaper, SPIF_UPDATEINIFILE | SPIF_SENDCHANGE);
    /* The new picture is painted over whatever is open. */
    Sleep(400);
    EnumWindows(repaint, 0);
    return 0;
}

static void press(BYTE key) {
    /* Whatever is still held down by touch buttons would change the meaning. */
    keybd_event(VK_CONTROL, 0x1d, 0, 0);
    keybd_event(key, MapVirtualKeyA(key, 0), 0, 0);
    Sleep(40);
    keybd_event(key, MapVirtualKeyA(key, 0), KEYEVENTF_KEYUP, 0);
    keybd_event(VK_CONTROL, 0x1d, KEYEVENTF_KEYUP, 0);
}

static BOOL openClipboard(HWND owner) {
    for (int i = 0; i < 20; i++) {
        if (OpenClipboard(owner)) return TRUE;
        Sleep(50);
    }
    return FALSE;
}

static int copy(void) {
    DWORD before = GetClipboardSequenceNumber();
    press('C');
    for (int i = 0; i < 20 && GetClipboardSequenceNumber() == before; i++) Sleep(50);
    Sleep(100);
    char *bytes = NULL;
    int size = 0;
    if (GetClipboardSequenceNumber() != before && openClipboard(NULL)) {
        HANDLE data = GetClipboardData(CF_UNICODETEXT);
        WCHAR *text = data ? GlobalLock(data) : NULL;
        if (text) {
            size = WideCharToMultiByte(CP_UTF8, 0, text, -1, NULL, 0, NULL, NULL);
            bytes = malloc(size);
            WideCharToMultiByte(CP_UTF8, 0, text, -1, bytes, size, NULL, NULL);
            GlobalUnlock(data);
        }
        else if (CountClipboardFormats() > 0) {
            /* Files or a picture. */
            bytes = strdup("\1");
            size = 2;
        }
        CloseClipboard();
    }
    writeFile(FOLDER L"clip.out", bytes ? bytes : "", bytes ? size - 1 : 0);
    return 0;
}

static int paste(void) {
    WCHAR *text = readFile(FOLDER L"clip.in");
    if (text && *text) {
        /* The clipboard needs an owner, or it stays empty. The window is never shown. */
        HWND owner = CreateWindowW(L"STATIC", L"", 0, 0, 0, 0, 0, HWND_MESSAGE, NULL, NULL, NULL);
        SIZE_T size = (lstrlenW(text) + 1) * sizeof(WCHAR);
        HGLOBAL data = GlobalAlloc(GMEM_MOVEABLE, size);
        memcpy(GlobalLock(data), text, size);
        GlobalUnlock(data);
        if (openClipboard(owner)) {
            EmptyClipboard();
            SetClipboardData(CF_UNICODETEXT, data);
            CloseClipboard();
        }
        DestroyWindow(owner);
    }
    press('V');
    return 0;
}

int main(int argc, char **argv) {
    const char *task = argc > 1 ? argv[1] : "";
    if (!lstrcmpiA(task, "/run")) return run();
    if (!lstrcmpiA(task, "/look")) return look();
    if (!lstrcmpiA(task, "/copy")) return copy();
    if (!lstrcmpiA(task, "/paste")) return paste();
    if (!lstrcmpiA(task, "/close") && argc > 2) return !PostMessageW((HWND)(ULONG_PTR)strtoull(argv[2], NULL, 0), WM_SYSCOMMAND, SC_CLOSE, 0);
    if (!lstrcmpiA(task, "/start")) {
        /* Windows closes a desktop, and the session with it, a second after its last program has ended. This is the
         * program that does not end: it sleeps, takes no processor time, and goes when the session does. */
        GetDesktopWindow();
        writeFile(FOLDER L"start.done", "1", 1);
        Sleep(INFINITE);
    }
    return 0;
}
