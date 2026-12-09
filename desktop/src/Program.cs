using System;
using System.Linq;
using System.Net.Http;
using System.Text;
using System.Threading;
using Avalonia;

namespace DsxivDesktop
{
    public static class Program
    {
        /// <summary>the arguments it was started with: "--tray" (start hidden), "--updated" (an update just finished)</summary>
        public static string[] Args { get; private set; } = new string[0];

        [STAThread]
        public static int Main(string[] args)
        {
            Args = args;
            // "--event NAME": sent to the running copy (a second copy uses "show"), then exit
            int ev = Array.IndexOf(args, "--event");
            if (ev >= 0) return SendEvent(ev + 1 < args.Length ? args[ev + 1] : "") ? 0 : 1;

            // "--wait-pid N": started by an update; wait for the old copy to exit before taking over
            int wp = Array.IndexOf(args, "--wait-pid");
            if (wp >= 0 && wp + 1 < args.Length && int.TryParse(args[wp + 1], out int oldPid))
            {
                try { using (var old = System.Diagnostics.Process.GetProcessById(oldPid)) old.WaitForExit(60000); }
                catch (ArgumentException) { } // already gone
            }

            using (var single = new Mutex(true, "DSXIV-Desktop-Instance", out bool first))
            using (var fileLock = first ? LockInstance() : null)
            {
                // Linux: the named mutex doesn't reach a copy started from another session or sandbox (Steam, say), and two
                // copies stop each other's Sunshine in a loop (reported 2026-12-09). A locked file does.
                if (first && fileLock == null && !OperatingSystem.IsWindows()) first = false;
                if (!first)
                {
                    SendEvent("show");
                    return 0;
                }
                Updater.CleanUp();
                return BuildAvaloniaApp().StartWithClassicDesktopLifetime(args, Avalonia.Controls.ShutdownMode.OnExplicitShutdown);
            }
        }

        /// <summary>Linux and macOS: holds DataDir/instance.lock while running; null when another copy holds it.</summary>
        static System.IO.FileStream LockInstance()
        {
            if (OperatingSystem.IsWindows()) return null;
            try
            {
                System.IO.Directory.CreateDirectory(Paths.DataDir);
                return new System.IO.FileStream(System.IO.Path.Combine(Paths.DataDir, "instance.lock"),
                    System.IO.FileMode.OpenOrCreate, System.IO.FileAccess.ReadWrite, System.IO.FileShare.None);
            }
            catch (System.IO.IOException) { return null; }
            catch (UnauthorizedAccessException) { return null; }
        }

        public static AppBuilder BuildAvaloniaApp() =>
            AppBuilder.Configure<Ui.App>()
                .UsePlatformDetect()
                .WithInterFont()
                .With(new X11PlatformOptions { WmClass = "DSXIVDesktop" })
                .LogToTrace();

        static bool SendEvent(string name)
        {
            try
            {
                using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(5) })
                {
                    var body = new StringContent(Json.Write(new System.Collections.Generic.Dictionary<string, object> { ["event"] = name }),
                        Encoding.UTF8, "application/json");
                    using (var r = http.PostAsync("http://127.0.0.1:" + BridgeServer.Port + "/api/event", body).GetAwaiter().GetResult())
                        return r.IsSuccessStatusCode;
                }
            }
            catch (Exception) { return false; }
        }
    }
}
