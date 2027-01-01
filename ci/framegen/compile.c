/* Compiles C:\stubs\N.hlsl into C:\stubs\N.dxbc with Microsoft's compiler, for stubs.py. */
#include <windows.h>
#include <d3dcompiler.h>
#include <stdio.h>
int main(void) {
    HMODULE dll = LoadLibraryA("d3dcompiler_47.dll");
    pD3DCompile compile = dll ? (pD3DCompile)(void *)GetProcAddress(dll, "D3DCompile") : NULL;
    if (!compile) return 2;
    int failed = 0, done = 0;
    for (int n = 255; n <= 302; n++) {
        char path[64]; static char text[65536];
        sprintf(path, "C:\\stubs\\%d.hlsl", n);
        FILE *f = fopen(path, "rb"); if (!f) continue;
        size_t size = fread(text, 1, sizeof(text), f); fclose(f);
        ID3DBlob *code = NULL, *errors = NULL;
        if (FAILED(compile(text, size, NULL, NULL, NULL, "main", "cs_5_0", D3DCOMPILE_OPTIMIZATION_LEVEL3, 0, &code, &errors))) {
            printf("%d: %s\n", n, errors ? (char *)errors->lpVtbl->GetBufferPointer(errors) : "?"); failed++; continue;
        }
        sprintf(path, "C:\\stubs\\%d.dxbc", n);
        f = fopen(path, "wb"); fwrite(code->lpVtbl->GetBufferPointer(code), 1, code->lpVtbl->GetBufferSize(code), f); fclose(f); done++;
    }
    printf("compiled %d failed %d\n", done, failed);
    return failed != 0;
}
