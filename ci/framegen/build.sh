#!/bin/bash
# Builds the engine with NDK 27 for the app, and for the emulator together with the test program and a stand-in library.
#   build.sh NDK OUT
set -euo pipefail
NDK=$1 OUT=$2 SRC=native/bloodframe; mkdir -p $OUT/app $OUT/test $OUT/stubs
for abi in arm64-v8a x86_64; do
  cmake -S $SRC -B $OUT/build-$abi -G Ninja -DBLOODFRAME=ON -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release > $OUT/cmake-$abi.log 2>&1 || { tail -30 $OUT/cmake-$abi.log; exit 1; }
  cmake --build $OUT/build-$abi --target bloodframe -j4 > $OUT/make-$abi.log 2>&1 || { grep -B2 -A8 'error' $OUT/make-$abi.log | head -60; exit 1; }
done
BIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
find $OUT/build-arm64-v8a -name libbloodframe.so -exec cp {} $OUT/app/ \; ; find $OUT/build-x86_64 -name libbloodframe.so -exec cp {} $OUT/test/ \;
$BIN/llvm-strip --strip-unneeded $OUT/app/libbloodframe.so
file $OUT/app/libbloodframe.so; $BIN/llvm-readelf -d $OUT/app/libbloodframe.so | grep NEEDED; $BIN/llvm-nm -D --defined-only $OUT/app/libbloodframe.so | awk '{print $3}' | tr '\n' ' '; echo
if $BIN/llvm-readelf -d $OUT/app/libbloodframe.so | grep -q 'libc++_shared'; then echo "Would clash with the app's own libc++"; exit 1; fi
[ "$($BIN/llvm-nm -D --defined-only $OUT/app/libbloodframe.so | awk '{print $3}' | grep -vc '^bb_lsfg')" = 0 ] || { echo "More than the interface is visible"; exit 1; }
{ echo "Frame generation: Bloodframe 2.1.0 (commit a025620), https://github.com/ducvd89/bloodframe, unchanged"; echo; cat $SRC/LICENSE.md
  for part in "dxbc, from DXVK:thirdparty/dxbc/LICENSE.md" "pe-parse, https://github.com/trailofbits/pe-parse:thirdparty/pe-parse/LICENSE" "volk, https://github.com/zeux/volk:thirdparty/volk/LICENSE.md"; do echo; echo "==== ${part%:*}"; echo; cat "$SRC/${part##*:}"; done
  echo; echo "Lossless.dll belongs to Lossless Scaling (THS) and is not part of this app. Each player chooses the file from an own copy."; } > $OUT/app/LICENSES-frame-generation.txt
# For the emulator only.
$BIN/x86_64-linux-android30-clang -O1 -Wall -Wno-unused-function -Inative/bloodframe/android -Iapp/src/main/cpp/winlator/include ci/framegen/host_test.c -o $OUT/test/host_test -lEGL -lGLESv3 -lGLESv2 -lnativewindow -llog -ldl -Wl,-rpath,.
W=$(mktemp -d); export WINEPREFIX=$W WINEDEBUG=-all WINEDLLOVERRIDES="d3dcompiler_47=n;mscoree,mshtml="
wineboot -i >/dev/null 2>&1 || true; mkdir -p $W/drive_c/stubs; python3 ci/framegen/stubs.py hlsl $W/drive_c/stubs
zstd -dc app/src/main/assets/wincomponents/direct3d.tzst | tar x -C $W/drive_c/windows
x86_64-w64-mingw32-gcc -O1 -static ci/framegen/compile.c -o $W/drive_c/compile.exe; (wine64 'C:\compile.exe' || wine 'C:\compile.exe') 2>/dev/null | tr -d '\r' | tee $OUT/compile.txt; grep -q 'compiled 25 failed 0' $OUT/compile.txt
python3 ci/framegen/stubs.py dll $W/drive_c/stubs $OUT/test/stand-in.dll
echo 'This is a text, not a library.' > $OUT/test/text.dll; head -c 9000 $OUT/test/stand-in.dll > $OUT/test/cut.dll; cp $W/drive_c/windows/system32/d3dcompiler_47.dll $OUT/test/other.dll
ls -la $OUT/app $OUT/test
