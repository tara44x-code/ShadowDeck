#!/bin/bash
# Protected .NET trainers: Mono must refuse the scrambled program and run the one the app has put in order.
set -uo pipefail
S=$PWD; T=$(mktemp -d); cd "$T"
fail() { echo "NetFlow check failed: $*"; exit 1; }
javac -d . "$S"/app/src/main/java/com/winlator/deck/NetFlow.java "$S"/tools/netflow/NetFlowTool.java || fail javac
cp "$(find /usr/lib/mono -name Mono.Cecil.dll | head -1)" . ; R=$(find /usr/lib/mono -name Mono.Cecil.Rocks.dll | head -1); [ -n "$R" ] && cp "$R" .
sed 's/^using System; /using System; using Mono.Cecil.Rocks; /' "$S/tools/netflow/Scramble.cs" > s.cs
mcs -out:scramble.exe -r:Mono.Cecil.dll ${R:+-r:Mono.Cecil.Rocks.dll} s.cs || fail "scrambler"
cat > sample.cs <<'C'
using System; using System.Collections.Generic; using System.Linq; using System.Threading.Tasks;
class Loud : IDisposable { public void Dispose() { Console.Write("bye "); } }
class Sample {
    static int F(int n) { try { if (n % 3 == 0) throw new Exception("three"); return n > 5 ? n * 2 : n; } catch (InvalidOperationException) { return -1; } catch (Exception e) { return e.Message.Length; } finally { Console.Write("."); } }
    static string G(object o) { switch (o as string) { case "a": return "A"; case "b": return "B"; case "c": return "C"; case "d": case "e": case "f": case "g": return "many"; default: return o == null ? "null" : o.ToString(); } }
    static IEnumerable<int> H() { for (int i = 0; i < 5; i++) { using (new Loud()) yield return i * i; } }
    static async Task<long> A() { await Task.Yield(); long s = 0; foreach (var x in Enumerable.Range(1, 1000).Where(x => (x & 1) == 1)) s += x; return s; }
    static void Main() { int t = 0; for (int i = 0; i < 12; i++) t += F(i); Console.WriteLine(t); foreach (var s in new object[] { "a", "b", "e", null, 5.5, "z" }) Console.Write(G(s) + " "); Console.WriteLine(string.Join(",", H())); Console.WriteLine(A().Result); }
}
C
mcs -out:sample.exe sample.cs && mono sample.exe > want.txt || fail sample
mono scramble.exe sample.exe bad.exe || fail scramble
mono bad.exe > bad.txt 2>&1 && cmp -s bad.txt want.txt && fail "Mono runs scrambled code by itself, the test shows nothing"
grep -o 'InvalidProgram[A-Za-z]*\|Invalid IL' bad.txt | head -1
java -cp . NetFlowTool bad.exe good.exe || fail tool
mono good.exe > got.txt 2>&1; cmp got.txt want.txt || { cat got.txt | head -20; fail "result differs"; }
# A whole compiler: thousands of methods.
MCS=$(find /usr/lib/mono/4.5 -name mcs.exe); mono scramble.exe "$MCS" badmcs.exe && java -cp . NetFlowTool badmcs.exe goodmcs.exe || fail "compiler"
mono badmcs.exe -out:x.exe sample.cs >/dev/null 2>&1 && fail "scrambled compiler works"
mono goodmcs.exe -out:again.exe sample.cs || fail "straightened compiler does not work"
mono again.exe > got.txt; cmp got.txt want.txt || fail "compiler output differs"
cp bad.exe good.exe want.txt "${1:-/tmp}/"
echo "NetFlow check passed"
