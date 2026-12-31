/* A text field that selects what it holds, and writes down what happens to it. */
#include <windows.h>
#include <stdio.h>
static HWND edit;
static void note(const char *text) { FILE *f = fopen("C:\\pad.txt", "a"); fputs(text, f); fclose(f); }
static LRESULT CALLBACK proc(HWND w, UINT m, WPARAM a, LPARAM b) {
    char line[1024], text[600];
    if (m == WM_SETFOCUS) SetFocus(edit);
    if (m == WM_COMMAND && HIWORD(a) == EN_CHANGE) {
        WCHAR wide[300]; GetWindowTextW(edit, wide, 300); WideCharToMultiByte(CP_UTF8, 0, wide, -1, text, 600, 0, 0);
        snprintf(line, 1024, "text %s\n", text); note(line); SendMessageW(edit, EM_SETSEL, 0, -1);
    }
    if (m == WM_SYSCOLORCHANGE) {
        COLORREF f = GetSysColor(COLOR_BTNFACE), t = GetSysColor(COLOR_ACTIVECAPTION);
        sprintf(line, "colours %d %d %d, %d %d %d\n", GetRValue(f), GetGValue(f), GetBValue(f), GetRValue(t), GetGValue(t), GetBValue(t)); note(line);
    }
    if (m == WM_DESTROY) { note("closed\n"); PostQuitMessage(0); }
    return DefWindowProcW(w, m, a, b);
}
int main(int count, char **arguments) {
    char line[100];
    if (count > 1) {
        COLORREF f = GetSysColor(COLOR_BTNFACE), t = GetSysColor(COLOR_ACTIVECAPTION); WCHAR paper[260] = L""; SystemParametersInfoW(SPI_GETDESKWALLPAPER, 260, paper, 0);
        sprintf(line, "new colours %d %d %d, %d %d %d, wallpaper %d\n", GetRValue(f), GetGValue(f), GetBValue(f), GetRValue(t), GetGValue(t), GetBValue(t), lstrlenW(paper)); note(line); return 0;
    } MSG m; WNDCLASSW c = {0}; c.lpfnWndProc = proc; c.lpszClassName = L"Pad"; c.hbrBackground = (HBRUSH)(COLOR_BTNFACE + 1); RegisterClassW(&c);
    HWND w = CreateWindowW(L"Pad", L"Pad", WS_OVERLAPPEDWINDOW | WS_VISIBLE, 100, 100, 500, 300, 0, 0, 0, 0);
    edit = CreateWindowW(L"EDIT", L"", WS_CHILD | WS_VISIBLE | WS_BORDER, 10, 10, 400, 30, w, 0, 0, 0);
    SetForegroundWindow(w); SetFocus(edit); sprintf(line, "window 0x%llx\n", (unsigned long long)(ULONG_PTR)w); note(line);
    /* Minimised without a bar: it has to leave the screen. */
    ShowWindow(w, SW_MINIMIZE); RECT r; GetWindowRect(w, &r); sprintf(line, "minimised %ld,%ld %ldx%ld\n", r.left, r.top, r.right - r.left, r.bottom - r.top); note(line); ShowWindow(w, SW_RESTORE); SetForegroundWindow(w); SetFocus(edit);
    while (GetMessageW(&m, 0, 0, 0) > 0) { TranslateMessage(&m); DispatchMessageW(&m); }
    return 0;
}
