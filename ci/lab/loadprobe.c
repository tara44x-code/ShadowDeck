#include <windows.h>
BOOL WINAPI DllMain(HINSTANCE self, DWORD reason, void *reserved) {
    if (reason == DLL_PROCESS_ATTACH) { HANDLE e = OpenEventA(EVENT_MODIFY_STATE, 0, "sdloaded"); if (e) SetEvent(e); }
    return TRUE;
}
