#!/bin/bash
# Runs the bundled Windows layer from ShadowDeck's directory on a real ARM64 kernel.
set -euo pipefail
ROOT=/data/data/com.shadowdk/files/rootfs
ASSETS=app/src/main/assets
sudo mkdir -p "$ROOT" && sudo chown -R "$USER" /data
mkdir -p /tmp/reloc && cp app/src/main/java/com/winlator/core/PathRelocator.java ci/RelocateStdin.java /tmp/reloc/
javac -d /tmp/reloc /tmp/reloc/*.java
unpack() { zstd -dc "$ASSETS/$1.tzst" | java -cp /tmp/reloc RelocateStdin | tar x --keep-directory-symlink -C "$ROOT"; }
unpack rootfs
unpack box64/box64-0.4.4

mkdir -p "$ROOT/home/xuser-1" "$ROOT/tmp/shm"
# Its one relocated entry is a symlink, and rewriting that inside a tar header would break the checksum.
zstd -dc "$ASSETS/container_pattern.tzst" | tar x -C "$ROOT/home/xuser-1"
ln -sfn "$ROOT" "$ROOT/home/xuser-1/.wine/dosdevices/z:"
ln -sfn xuser-1 "$ROOT/home/xuser"
# Same order as the app: the patches write through the xuser link into the active container.
unpack rootfs_patches
if grep -rlF '/data/data/com.winlator' "$ROOT"; then echo "Old paths left behind"; exit 1; fi
PREFIX="$ROOT/home/xuser/.wine"
python3 - "$ROOT" "$PREFIX" "$ASSETS/common_dlls.json" <<'PY'
import json,shutil,sys,os
root,prefix,f=sys.argv[1:]
d=json.load(open(f))
for arch,dst in (('x86_64-windows','system32'),('i386-windows','syswow64')):
    os.makedirs(f"{prefix}/drive_c/windows/{dst}", exist_ok=True)
    for n in d[dst]:
        s=f'{root}/opt/wine/lib/wine/{arch}/{n}'
        if os.path.exists(s): shutil.copy(s,f'{prefix}/drive_c/windows/{dst}/{n}')
PY
find "$ROOT/opt/wine/bin" "$ROOT/usr/bin" "$ROOT/usr/local/bin" -type f -exec chmod 755 {} +

export HOME="$ROOT/home/xuser" USER=xuser TMPDIR="$ROOT/tmp" WINEPREFIX="$PREFIX" LC_ALL=en_US.UTF-8
export BOX64_LD_LIBRARY_PATH="$ROOT/lib/x86_64-linux-gnu" BOX64_NOBANNER=1 BOX64_DYNAREC=1 WINEDEBUG=-all,err+all
run() { env LD_LIBRARY_PATH="$ROOT/usr/lib" PATH="$ROOT/opt/wine/bin:$ROOT/usr/local/bin:$ROOT/usr/bin:/usr/bin:/bin" timeout 180 "$ROOT/usr/local/bin/box64" "$@"; }

echo "--- wine --version"
run "$ROOT/opt/wine/bin/wine" --version | tee /tmp/version.txt
grep -q '^wine-' /tmp/version.txt
echo "--- 64-bit Windows program"
run "$ROOT/opt/wine/bin/wine" cmd /c "echo SHADOWDECK_OK_%PROCESSOR_ARCHITECTURE%" | tee /tmp/cmd.txt || true
grep -q 'SHADOWDECK_OK_AMD64' /tmp/cmd.txt
echo "--- 32-bit Windows program"
run "$ROOT/opt/wine/bin/wine" 'C:\windows\syswow64\cmd.exe' /c "echo SHADOWDECK32_%PROCESSOR_ARCHITECTURE%" | tee /tmp/cmd32.txt || true
grep -q 'SHADOWDECK32_x86' /tmp/cmd32.txt
echo "Windows layer works from $ROOT"
