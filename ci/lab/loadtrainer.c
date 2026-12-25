/* Loads a library into the game the way trainers do: with its own address of LoadLibraryW. */
#include <windows.h>
#include <tlhelp32.h>
#include <stdio.h>
int main(int argc, char **argv) {
    HANDLE ready = 0, loaded, quit; DWORD pid = 0, code = 0; static const WCHAR file[] = L"C:\\loadprobe.dll";
    for (int i = 0; i < 200 && !ready; i++) { ready = OpenEventA(SYNCHRONIZE, 0, "sdready"); if (!ready) Sleep(200); }
    WaitForSingleObject(ready, 60000); loaded = OpenEventA(SYNCHRONIZE, 0, "sdloaded"); quit = OpenEventA(EVENT_MODIFY_STATE, 0, "sdquit");
    PROCESSENTRY32 e = { sizeof(e) }; HANDLE s = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    for (BOOL ok = Process32First(s, &e); ok; ok = Process32Next(s, &e)) if (!lstrcmpiA(e.szExeFile, "loadgame64.exe") || !lstrcmpiA(e.szExeFile, "loadgame32.exe")) pid = e.th32ProcessID;
    HANDLE p = OpenProcess(PROCESS_ALL_ACCESS, 0, pid); void *load = (void*)GetProcAddress(GetModuleHandleA("kernel32"), "LoadLibraryW");
    printf("trainer: kernel32 at %p\n", GetModuleHandleA("kernel32")); fflush(stdout);
    void *place = VirtualAllocEx(p, 0, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE); WriteProcessMemory(p, place, file, sizeof(file), 0);
    HANDLE t = CreateRemoteThread(p, 0, 0, (LPTHREAD_START_ROUTINE)load, place, 0, 0);
    BOOL done = WaitForSingleObject(loaded, 15000) == WAIT_OBJECT_0; Sleep(500);
    BOOL alive = GetExitCodeProcess(p, &code) && code == STILL_ACTIVE;
    printf("LOAD %s, game %s\n", done ? "ok" : "failed", alive ? "alive" : "gone"); (void)t;
    SetEvent(quit); return !(done && alive);
}
