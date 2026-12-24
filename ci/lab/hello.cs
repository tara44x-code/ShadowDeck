using System; using System.IO; using System.Reflection; using System.Reflection.Emit; using System.Runtime.InteropServices; using System.Security.Cryptography; using System.Threading;
public static class Extra { public static int Twice(int x) { return x * 2; } }
static class P {
  [DllImport("kernel32")] static extern IntPtr GetCurrentProcess();
  [DllImport("user32")] static extern short GetAsyncKeyState(int k);
  static void Try(string name, Func<object> f) { try { Console.WriteLine("ok   " + name + " " + f()); } catch (Exception e) { var s = e.ToString(); Console.WriteLine("FAIL " + name + " " + s.Substring(0, Math.Min(600, s.Length))); } }
  /* Delegates built from metadata tokens at start-up, the way obfuscators hide calls. */
  static object Proxy() { var h = Assembly.GetExecutingAssembly().GetModules()[0].ModuleHandle; int token = typeof(Extra).GetMethod("Twice").MetadataToken; var m = (MethodInfo)MethodBase.GetMethodFromHandle(h.GetRuntimeMethodHandleFromMetadataToken(token));
    var d = new DynamicMethod("", typeof(int), new[]{typeof(int)}, typeof(P), true); var il = d.GetILGenerator(); il.Emit(OpCodes.Ldarg_0); il.Emit(OpCodes.Call, m); il.Emit(OpCodes.Ret); return ((Func<int,int>)d.CreateDelegate(typeof(Func<int,int>)))(21); }
  static object Work() { long x = 0; var t = new Thread[4]; for (int i = 0; i < 4; i++) { t[i] = new Thread(() => { for (int k = 0; k < 200000; k++) { var o = new object[8]; Interlocked.Add(ref x, o.Length); } }); t[i].Start(); } foreach (var q in t) q.Join(); return x; }
  [STAThread] static void Main() {
    Console.WriteLine("NET " + Environment.Version + " " + IntPtr.Size * 8 + "-bit");
    Try("pinvoke", () => GetCurrentProcess() + " " + GetAsyncKeyState(0x70)); Try("proxy", Proxy);
    Try("md5", () => new MD5CryptoServiceProvider().ComputeHash(new byte[3]).Length); Try("des", () => new DESCryptoServiceProvider().KeySize); Try("rijndael", () => new RijndaelManaged().KeySize); Try("rsa", () => new RSACryptoServiceProvider(512).KeySize);
    Try("deflate", () => { var ms = new MemoryStream(); using (var z = new System.IO.Compression.DeflateStream(ms, System.IO.Compression.CompressionMode.Compress, true)) z.Write(new byte[1000], 0, 1000); return ms.Length; });
    Try("entry", () => Assembly.GetExecutingAssembly().Location + " " + Assembly.GetExecutingAssembly().GetName().GetPublicKeyToken().Length); Try("threads", Work);
    Try("process", () => System.Diagnostics.Process.GetProcessesByName("hello").Length); } }
