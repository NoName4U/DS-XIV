using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using Microsoft.Win32;

namespace DsxivDesktop
{
    /// <summary>What differs between Windows and Linux: starting with the computer, the virtual controller, the PC's idle
    /// time, closing a program, and fixing permissions on Linux.</summary>
    public static class Platform
    {
        public static bool IsWindows => OperatingSystem.IsWindows();
        public static bool IsLinux => OperatingSystem.IsLinux();
        /// <summary>".exe" on Windows, "" on Linux</summary>
        public static string ExeSuffix => IsWindows ? ".exe" : "";
        public static string Name => IsWindows ? "Windows" : "Linux";

        // ---- opening files, folders and pages ----

        public static void Open(string target)
        {
            try
            {
                if (IsLinux) Process.Start(new ProcessStartInfo("xdg-open") { ArgumentList = { target }, UseShellExecute = false })?.Dispose();
                else Process.Start(new ProcessStartInfo(target) { UseShellExecute = true })?.Dispose();
            }
            catch (Exception e) { Log.W("open " + target + ": " + e.Message); }
        }

        /// <summary>the full path of a program on PATH, or null</summary>
        public static string FindOnPath(string name)
        {
            var path = Environment.GetEnvironmentVariable("PATH") ?? "";
            foreach (var dir in path.Split(Path.PathSeparator).Where(d => d.Length > 0))
            {
                try
                {
                    var f = Path.Combine(dir, name);
                    if (File.Exists(f)) return f;
                }
                catch (Exception) { }
            }
            return null;
        }

        // ---- start with the computer ----

        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string RunName = "DS-XIV Desktop";
        static string AutostartFile => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".config", "autostart", "dsxiv-desktop.desktop");

        public static void ApplyAutostart(bool on)
        {
            try
            {
                if (OperatingSystem.IsWindows())
                {
                    using (var k = Registry.CurrentUser.OpenSubKey(RunKey, true))
                    {
                        if (k == null) return;
                        if (on) k.SetValue(RunName, "\"" + Paths.Exe + "\" --tray");
                        else if (k.GetValue(RunName) != null) k.DeleteValue(RunName, false);
                    }
                }
                else
                {
                    if (on)
                    {
                        Directory.CreateDirectory(Path.GetDirectoryName(AutostartFile));
                        File.WriteAllText(AutostartFile, DesktopEntry("--tray"));
                    }
                    else if (File.Exists(AutostartFile)) File.Delete(AutostartFile);
                }
            }
            catch (Exception e) { Log.W("start with the computer: " + e.Message); }
        }

        // ---- Linux: the applications menu ----

        static string MenuFile => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "share", "applications", "dsxiv-desktop.desktop");
        static string IconFile => Path.Combine(Paths.DataDir, "dsxiv.png");

        static string DesktopEntry(string args) =>
            "[Desktop Entry]\nType=Application\nName=DS-XIV Desktop\nComment=Stream FFXIV to the DS-XIV app\n"
            + "Exec=\"" + Paths.Exe + "\"" + (string.IsNullOrEmpty(args) ? "" : " " + args) + "\n"
            + "Icon=" + IconFile + "\nTerminal=false\nCategories=Game;\nStartupWMClass=DSXIVDesktop\n";

        /// <summary>Linux: puts DS-XIV Desktop in the applications menu (and keeps the entry pointing at this copy).</summary>
        public static void InstallMenuEntry(Func<Stream> icon)
        {
            if (!IsLinux) return;
            try
            {
                Directory.CreateDirectory(Paths.DataDir);
                using (var s = icon()) if (s != null) using (var f = File.Create(IconFile)) s.CopyTo(f);
                Directory.CreateDirectory(Path.GetDirectoryName(MenuFile));
                File.WriteAllText(MenuFile, DesktopEntry(""));
                if (File.Exists(AutostartFile)) File.WriteAllText(AutostartFile, DesktopEntry("--tray"));
            }
            catch (Exception e) { Log.W("applications menu: " + e.Message); }
        }

        // ---- the virtual controller ----

        /// <summary>"ok", "missing" or "unknown". Windows: the ViGEmBus driver. Linux: /dev/uinput, which the stream server
        /// needs to be allowed to write to.</summary>
        public static string ControllerStatus()
        {
            try
            {
                if (OperatingSystem.IsWindows())
                {
                    using (var k = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Services\ViGEmBus"))
                        return k != null ? "ok" : "missing";
                }
                if (!File.Exists("/dev/uinput")) return "missing";
                return access("/dev/uinput", 2 /* W_OK */) == 0 ? "ok" : "missing";
            }
            catch (Exception) { return "unknown"; }
        }

        /// <summary>Linux: lets this user's programs create virtual controllers (the rule Sunshine's own packages install).</summary>
        public const string ControllerFixScript =
            "echo 'KERNEL==\"uinput\", SUBSYSTEM==\"misc\", OPTIONS+=\"static_node=uinput\", TAG+=\"uaccess\"' > /etc/udev/rules.d/60-dsxiv-uinput.rules"
            + " && modprobe uinput && udevadm control --reload-rules && udevadm trigger --name-match=uinput";

        [DllImport("libc", SetLastError = true)]
        static extern int access(string path, int mode);

        // ---- Linux: running a fix as administrator ----

        /// <summary>Runs a shell command as administrator through the system's password prompt (pkexec). Null when it worked,
        /// else what went wrong.</summary>
        public static async Task<string> RunAsAdmin(string script)
        {
            if (!IsLinux) return "only on Linux";
            var pkexec = FindOnPath("pkexec");
            if (pkexec == null) return "pkexec wasn't found. Run this in a terminal instead: sudo sh -c '" + script + "'";
            try
            {
                var psi = new ProcessStartInfo(pkexec) { UseShellExecute = false, RedirectStandardError = true, RedirectStandardOutput = true };
                psi.ArgumentList.Add("/bin/sh");
                psi.ArgumentList.Add("-c");
                psi.ArgumentList.Add(script);
                using (var p = Process.Start(psi))
                {
                    var err = await p.StandardError.ReadToEndAsync().ConfigureAwait(false);
                    await p.WaitForExitAsync().ConfigureAwait(false);
                    if (p.ExitCode == 0) return null;
                    if (p.ExitCode == 126 || p.ExitCode == 127) return "the password prompt was closed";
                    return string.IsNullOrWhiteSpace(err) ? "it failed (code " + p.ExitCode + ")" : err.Trim();
                }
            }
            catch (Exception e) { return e.Message; }
        }

        // ---- closing a program ----

        /// <summary>Asks a program to close the way its window's X would (Windows) or with SIGTERM (Linux).</summary>
        public static void AskToClose(Process p)
        {
            try
            {
                if (IsWindows) p.CloseMainWindow();
                else kill(p.Id, 15 /* SIGTERM */);
            }
            catch (Exception) { }
        }

        [DllImport("libc", SetLastError = true)]
        static extern int kill(int pid, int sig);

        // ---- someone using the PC ----

        /// <summary>When the PC's own keyboard or mouse was last used; DateTime.MinValue if that can't be known (Linux).</summary>
        public static DateTime LastInputUtc()
        {
            if (!IsWindows) return DateTime.MinValue;
            var info = new LASTINPUTINFO { cbSize = (uint)Marshal.SizeOf<LASTINPUTINFO>() };
            if (!GetLastInputInfo(ref info)) return DateTime.MinValue;
            uint idleMs = unchecked((uint)Environment.TickCount - info.dwTime);
            return DateTime.UtcNow - TimeSpan.FromMilliseconds(idleMs);
        }

        [StructLayout(LayoutKind.Sequential)]
        struct LASTINPUTINFO { public uint cbSize; public uint dwTime; }

        [DllImport("user32.dll")]
        static extern bool GetLastInputInfo(ref LASTINPUTINFO info);
    }
}
