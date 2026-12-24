// Chops a program's code up the way the common .NET protectors do. Only for testing NetFlow.
using System; using System.Collections.Generic; using System.Linq; using Mono.Cecil; using Mono.Cecil.Cil;
class Scramble {
    static bool Ends(Instruction i) { var f = i.OpCode.FlowControl; return f == FlowControl.Branch || f == FlowControl.Return || f == FlowControl.Throw || i.OpCode.Code == Code.Endfinally; }
    static void Main(string[] args) {
        var random = new Random(5); int done = 0;
        var module = ModuleDefinition.ReadModule(args[0]);
        foreach (var type in module.GetTypes()) foreach (var method in type.Methods) {
            if (!method.HasBody) continue;
            var body = method.Body; if (body.Instructions.Count < 4 || body.ExceptionHandlers.Any(h => h.HandlerType == ExceptionHandlerType.Filter)) continue;
            foreach (var i in body.Instructions) if (i.OpCode.OperandType == OperandType.ShortInlineBrTarget)
                i.OpCode = (OpCode)typeof(OpCodes).GetFields().Select(f => f.GetValue(null)).First(o => ((OpCode)o).Name == i.OpCode.Name.Replace(".s", ""));
            var old = body.Instructions.ToList(); var edges = new HashSet<Instruction> { old[0] };
            foreach (var h in body.ExceptionHandlers) foreach (var e in new[] { h.TryStart, h.TryEnd, h.HandlerStart, h.HandlerEnd }) if (e != null) edges.Add(e);
            var runs = new List<List<Instruction>>();
            foreach (var i in old) { if (edges.Contains(i)) runs.Add(new List<Instruction>()); runs[runs.Count - 1].Add(i); }
            var result = new List<Instruction>(); var heads = new Dictionary<Instruction, Instruction>();
            for (int r = 0; r < runs.Count; r++) {
                var run = runs[r]; var parts = new List<List<Instruction>> { new List<Instruction>() };
                for (int k = 0; k < run.Count; k++) {
                    parts[parts.Count - 1].Add(run[k]);
                    if (k + 1 < run.Count && run[k].OpCode.OpCodeType != OpCodeType.Prefix && random.Next(3) == 0) parts.Add(new List<Instruction>());
                }
                var head = Instruction.Create(OpCodes.Br, run[0]); heads[run[0]] = head; result.Add(head);
                var next = new Dictionary<List<Instruction>, Instruction>();
                for (int k = 0; k < parts.Count; k++) next[parts[k]] = k + 1 < parts.Count ? parts[k + 1][0] : r + 1 < runs.Count ? runs[r + 1][0] : null;
                foreach (var part in parts.OrderBy(x => random.Next()).ToList()) {
                    result.AddRange(part);
                    if (!Ends(part[part.Count - 1])) result.Add(Instruction.Create(OpCodes.Br, next[part]));
                }
            }
            body.Instructions.Clear(); foreach (var i in result) body.Instructions.Add(i);
            // Jumps into another protected range have to go through its first instruction.
            foreach (var i in result) if (!heads.ContainsValue(i)) {
                var t = i.Operand as Instruction; if (t != null && heads.ContainsKey(t)) i.Operand = heads[t];
                var many = i.Operand as Instruction[]; if (many != null) i.Operand = many.Select(x => heads.ContainsKey(x) ? heads[x] : x).ToArray();
            }
            foreach (var h in body.ExceptionHandlers) {
                h.TryStart = heads[h.TryStart]; h.TryEnd = heads[h.TryEnd]; h.HandlerStart = heads[h.HandlerStart]; if (h.HandlerEnd != null) h.HandlerEnd = heads[h.HandlerEnd];
            }
            done++;
        }
        module.Write(args[1]); Console.WriteLine("scrambled " + done + " methods");
    }
}
