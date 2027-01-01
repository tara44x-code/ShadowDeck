#!/bin/bash
# The frame generation layer on ARM64 with the container's own glibc and Vulkan loader, and a processor as graphics chip.
# The library it reads here is made by native/framegen/test/stubs.py; the real Lossless.dll is never part of a test.
set -uo pipefail
source ci/wine-smoke.sh
set +e
fail() { echo "Frame generation test failed: $1"; exit 1; }
F=native/framegen; T=/tmp/fg; rm -rf $T; mkdir -p $T/layer $T/loader

echo "##### build"
cmake -S $F -B $T/build >/dev/null && cmake --build $T/build -j4 2>&1 | grep -E 'error|Built'
L=$T/layer/libshadowdeck_framegen.so; cp $T/build/libshadowdeck_framegen.so $L && cp $F/layer/manifest.json $T/layer/ || fail build
file $L | grep -q 'ARM aarch64' || fail "not for ARM64"
readelf -d $L | grep NEEDED; readelf -d $L | grep -q 'libstdc++\|libvulkan' && fail "needs libraries the container may not have"
M=$(readelf -V $L | grep -o 'GLIBC_2\.[0-9]*' | sort -Vu | tail -1); echo "newest glibc needed: $M"; [ "$(printf '%s\nGLIBC_2.39\n' $M | sort -V | tail -1)" = GLIBC_2.39 ] || fail "needs a newer glibc"

echo "##### stand-in library"
mkdir -p "$PREFIX/drive_c/stubs"; python3 $F/test/stubs.py hlsl "$PREFIX/drive_c/stubs"
zstd -dc $ASSETS/wincomponents/direct3d.tzst | tar x -C "$PREFIX/drive_c/windows"
x86_64-w64-mingw32-gcc -O1 -static $F/test/compile.c -o "$PREFIX/drive_c/compile.exe" || fail "compiler"
WINEDEBUG=-all WINEDLLOVERRIDES="d3dcompiler_47=n" run "$ROOT/opt/wine/bin/wine" 'C:\compile.exe' | tr -d '\r' | tee $T/compile.txt
grep -q 'compiled 25 failed 0' $T/compile.txt || fail "stand-in shaders"
python3 $F/test/stubs.py dll "$PREFIX/drive_c/stubs" $T/stand-in.dll; run "$ROOT/opt/wine/bin/wineserver" -k

gcc -O1 $F/test/show.c -o $T/show -lvulkan -lxcb -lpthread || fail "test game"
# Only the loader comes from the container: the processor driver needs the system's LLVM.
cp -L "$ROOT/usr/lib/libvulkan.so.1" $T/loader/; strings $T/loader/libvulkan.so.1 | grep -o 'Vulkan-Loader-[0-9.]*' | sort -u
Xvfb :9 -screen 0 800x600x24 >/dev/null 2>&1 & sleep 2
unset HOME WINEPREFIX; export HOME=$T DISPLAY=:9 VK_DRIVER_FILES=$(ls /usr/share/vulkan/icd.d/lvp_icd*.json | head -1) XDG_RUNTIME_DIR=$T
# show NAME DLL [environment...] -- [arguments]
show() {
  local name=$1 dll=$2; shift 2; local env=(); while [ "$1" != -- ]; do env+=("$1"); shift; done; shift
  mkdir -p $T/$name; echo "=== $name"
  env LD_LIBRARY_PATH=$T/loader VK_ADD_IMPLICIT_LAYER_PATH=$T/layer SHADOWDECK_FG_DIR=$T/$name SHADOWDECK_FG_DLL=$dll "${env[@]}" timeout 120 $T/show "$@" > $T/$name/out 2> $T/$name/err; local code=$?
  cat $T/$name/out; grep -v '^$' $T/$name/err | sort | uniq -c | sort -rn | head -12 | cut -c1-600
  [ -f $T/$name/reason ] && echo "reason: $(cat $T/$name/reason)"
  [ -f $T/$name/state ] && python3 -c "import struct;print('state %d real %d generated %d' % struct.unpack('<4xIQQ',open('$T/$name/state','rb').read()))"
  [ $code = 0 ] || { echo "exit code $code"; return 1; }
}
purple() { grep -o 'purple [0-9]*' $T/$1/out | cut -d' ' -f2; }
both() { [ "$(grep -o 'red [0-9]*' $T/$1/out | cut -d' ' -f2)" -ge 15 ] && [ "$(grep -o 'blue [0-9]*' $T/$1/out | cut -d' ' -f2)" -ge 15 ]; }

show off $T/stand-in.dll X=1 -- 60 && both off && [ "$(purple off)" = 0 ] && [ ! -e $T/off/state ] || fail "switched off, it must not even be loaded"
show on $T/stand-in.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 -- 60 && both on && [ "$(purple on)" -ge 30 ] || fail "no generated frames on the screen"
python3 -c "import struct,sys;s,r,g=struct.unpack('<4xIQQ',open('$T/on/state','rb').read());sys.exit(not (s==1 and r==60 and 50<=g<=57))" || fail "the counters are wrong"
show old $T/stand-in.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 -- 60 plain && both old && [ "$(purple old)" -ge 30 ] || fail "a game with old Vulkan"
show again $T/stand-in.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 -- 90 recreate && both again && [ "$(purple again)" -ge 30 ] || fail "new swapchains"
show checked $T/stand-in.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 VK_INSTANCE_LAYERS=VK_LAYER_KHRONOS_validation -- 60 recreate || fail "under the validation layer"
grep -q 'Validation\|VUID' $T/checked/out $T/checked/err && fail "breaks the rules of Vulkan"

# Whatever is wrong, the game goes on as without it, and the reason is written down.
echo 'This is a text, not a library.' > $T/text.dll; head -c 9000 $T/stand-in.dll > $T/cut.dll; cp "$PREFIX/drive_c/windows/system32/d3dcompiler_47.dll" $T/other.dll 2>/dev/null
python3 - $T <<'P'
import sys; sys.path.insert(0,'native/framegen/test'); import stubs; t=sys.argv[1]
open(t+'/broken.dll','wb').write(stubs.library({n: b'DXBC'+bytes(range(200)) for n in stubs.SHAPES}))
P
for d in missing text cut other broken; do show $d $T/$d.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 -- 60 && both $d && [ "$(purple $d)" = 0 ] && [ -s $T/$d/reason ] || fail "$d library"; done
show driver $T/stand-in.dll SHADOWDECK_FG=1 -- 60 && both driver && [ "$(purple driver)" = 0 ] && grep -q 'Only the Turnip driver' $T/driver/reason || fail "another driver"
mv $L $L.away; show gone $T/stand-in.dll SHADOWDECK_FG=1 SHADOWDECK_FG_ANY=1 -- 60 && both gone || fail "a missing layer file"; mv $L.away $L
# What goes into the app.
mkdir -p $T/assets; cp $L $F/layer/manifest.json $T/assets/
{ echo "Frame generation in ShadowDeck contains parts of these projects, both changed:"; echo; echo "lsfg-vk 1.0.0, https://github.com/PancakeTAS/lsfg-vk"; echo; cat $F/lsfg/LICENSE.md; echo; echo "DXVK 2.6.2, https://github.com/doitsujin/dxvk"; echo; cat $F/dxbc/LICENSE; } > $T/assets/LICENSES.txt
ls -la $T/assets; sha256sum $T/assets/*.so
echo "Frame generation test passed"
