#!/bin/bash
# Needs gcc-mingw-w64-x86-64. The result is packed into the APK by CI.
set -e
OUT="${1:-app/src/main/assets/desk.exe}"
x86_64-w64-mingw32-gcc -O2 -Wall -static -s -mwindows "$(dirname "$0")/desk.c" -lshell32 -o "$OUT"
