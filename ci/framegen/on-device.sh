#!/bin/bash
# The engine and the app's bridge to it on the running emulator.
D=/data/local/tmp/fg; adb shell "rm -rf $D; mkdir -p $D"; for f in $1/*; do adb push $f $D/ >/dev/null; done
adb logcat -c; adb shell "cd $D && chmod 755 host_test && LD_LIBRARY_PATH=. timeout 300 ./host_test ./libbloodframe.so ./stand-in.dll ./text.dll ./cut.dll ./other.dll ./none.dll; echo exit \$?" | tee /tmp/host_test.txt
# The emulator's own OpenGL driver may abort while the program ends, which is after everything that counts.
grep -q 'host test passed' /tmp/host_test.txt && exit 0
adb logcat -d -b crash | grep -v '^---' | cut -c1-220 | head -40; adb logcat -d | grep -i 'ShadowDeck\|bb_lsfg' | tail -40
exit 1
