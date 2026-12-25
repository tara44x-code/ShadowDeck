#include <windows.h>
#include <stdio.h>
int main(void) { const char *v[] = { "9", "11", "12" }; for (int i = 0; i < 3; i++) { char n[16]; sprintf(n, "d3d%s.dll", v[i]); printf("%s%c ", v[i], LoadLibraryA(n) ? '+' : '-'); } printf("\n"); return 0; }
