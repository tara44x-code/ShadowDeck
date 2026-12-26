#!/bin/bash
# Microsoft's shader compiler has to work under every Box64 preset of the app.
set -uo pipefail
source ci/wine-smoke.sh
set +e
W="$ROOT/opt/wine/bin/wine"; export WINEDEBUG=-all
for x in 32 64; do $([ $x = 64 ] && echo x86_64 || echo i686)-w64-mingw32-gcc -O1 -static ci/lab/shaderc.c -o "$PREFIX/drive_c/shaderc$x.exe" || exit 1; done
preset() {
  export BOX64_DYNAREC_SAFEFLAGS=$1 BOX64_DYNAREC_FASTNAN=$2 BOX64_DYNAREC_FASTROUND=$3 BOX64_DYNAREC_X87DOUBLE=$4 BOX64_DYNAREC_BIGBLOCK=$5 BOX64_DYNAREC_STRONGMEM=$6 BOX64_DYNAREC_FORWARD=$7 BOX64_DYNAREC_CALLRET=$8 BOX64_DYNAREC_WAIT=$9 BOX64_DYNAREC_NATIVEFLAGS=${10} BOX64_DYNAREC_WEAKBARRIER=${11}
}
all() {
  for p in "stability 2 0 0 1 0 2 128 0 0 0 0" "intermediate 2 1 0 1 2 0 128 0 1 0 2" "performance 1 1 1 0 3 0 512 1 1 1 2"; do
    set -- $p; name=$1; shift; preset "$@"
    for x in 32 64; do for t in 1 4; do for d in $DLLS; do
      echo "== $name $x-bit $t threads $d: $(WINEDLLOVERRIDES="${OVERRIDES:-$d=$MODE}" run "$W" "C:\\shaderc$x.exe" $d $t 12 2>&1 | tr -d '\r' | tail -5) [${PIPESTATUS[0]}]"
    done; done; done
  done
}
# Without the files games stop with "Shader compile failed"; with them, and the app's own setting, everything builds.
mkdir -p /tmp/sl && javac -d /tmp/sl app/src/main/java/com/winlator/deck/ShaderLibraries.java ci/ShaderOverrides.java || exit 1
echo "##### Wine's own"; MODE=b DLLS="d3dcompiler_43" all > /tmp/shader-own.txt; grep RESULT /tmp/shader-own.txt | head -2
[ -n "$(java -cp /tmp/sl ShaderOverrides "$PREFIX/drive_c/windows")" ] || { echo "Wine's files were taken for Microsoft's"; exit 1; }
zstd -dc $ASSETS/wincomponents/direct3d.tzst | tar x -C "$PREFIX/drive_c/windows"
[ -z "$(java -cp /tmp/sl ShaderOverrides "$PREFIX/drive_c/windows")" ] || { echo "Microsoft's files are not complete"; exit 1; }
echo "##### Microsoft's"; OVERRIDES="$(java -cp /tmp/sl ShaderOverrides)" DLLS="d3dcompiler_43 d3dcompiler_47" all | tee /tmp/shader.txt
[ $(grep -c 'failed 0 ' /tmp/shader.txt) = 24 ] && ! grep -q 'failed [1-9]' /tmp/shader.txt || { echo "Shaders do not compile"; exit 1; }
echo "Microsoft's shader compiler works under every preset"
