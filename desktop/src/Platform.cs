using System;
using System.Collections.Generic;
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

        // ---- Linux: the firewall ----

        /// <summary>
        /// Linux with firewalld running (Fedora, and the Steam Deck where it is turned on): the ports, of those given (like
        /// "11438/tcp" or "46984-46990/tcp"), that it doesn't let in yet. Null when firewalld isn't running, so nothing is
        /// blocked by it. Other firewalls (ufw, plain nftables) can't be checked without the password and aren't.
        /// </summary>
        public static List<string> FirewallClosedPorts(IEnumerable<string> ports)
        {
            if (!IsLinux) return null;
            var cmd = FindOnPath("firewall-cmd");
            if (cmd == null) return null;
            if (Run(cmd, out _, "--state") != 0) return null;
            var zones = FirewallZones(cmd);
            var closed = new List<string>();
            foreach (var p in ports)
                foreach (var z in zones)
                    if (Run(cmd, out var o, "--zone=" + z, "--query-port=" + p) != 0 || o.Trim() != "yes")
                    {
                        closed.Add(p);
                        break;
                    }
            return closed;
        }

        /// <summary>the zones in use (each network's), and the default one, which a network without a zone gets</summary>
        static List<string> FirewallZones(string cmd)
        {
            var zones = new List<string>();
            if (Run(cmd, out var active, "--get-active-zones") == 0)
                foreach (var line in active.Split('\n'))
                    if (line.Length > 0 && !char.IsWhiteSpace(line[0])) zones.Add(line.Split(' ')[0].Trim());
            if (Run(cmd, out var def, "--get-default-zone") == 0 && def.Trim().Length > 0 && !zones.Contains(def.Trim()))
                zones.Add(def.Trim());
            return zones;
        }

        /// <summary>the shell script that opens these ports in firewalld, now and after restarts, in every zone in use</summary>
        public static string FirewallFixScript(IEnumerable<string> ports)
        {
            var list = string.Join(" ", ports);
            return "zones=\"$(firewall-cmd --get-active-zones | grep -v '^[[:space:]]' | cut -d' ' -f1) $(firewall-cmd --get-default-zone)\"; "
                 + "for z in $(echo $zones | tr ' ' '\\n' | sort -u); do for p in " + list + "; do "
                 + "firewall-cmd --zone=$z --add-port=$p >/dev/null && firewall-cmd --permanent --zone=$z --add-port=$p >/dev/null || exit 1; "
                 + "done; done";
        }

        /// <summary>
        /// KDE Plasma: lets a Flatpak app share the screen and take input without asking each time (KDE's "kde-authorized"
        /// permission for remote desktop, the same one KDE's own settings set). Sunshine's screen capture on a Wayland
        /// desktop goes through that request; the Steam Deck asked again for every stream, and a stream that started while
        /// nobody was there to answer hung Sunshine ("Hang detected", reported 2026-12-09). Other desktops ignore it.
        /// </summary>
        public static void AllowKdeRemoteDesktop(string flatpakAppId)
        {
            if (!OperatingSystem.IsLinux() || string.IsNullOrEmpty(flatpakAppId)) return;
            var desktop = (Environment.GetEnvironmentVariable("XDG_CURRENT_DESKTOP") ?? "") + ":" + (Environment.GetEnvironmentVariable("XDG_SESSION_DESKTOP") ?? "");
            if (desktop.IndexOf("KDE", StringComparison.OrdinalIgnoreCase) < 0) return;
            int code = Run("flatpak", out _, "permission-set", "kde-authorized", "remote-desktop", flatpakAppId, "yes");
            Log.I("sunshine: screen sharing without asking each time (KDE) " + (code == 0 ? "allowed" : "not set (" + code + ")"));
        }

        static int Run(string file, out string output, params string[] args)
        {
            output = "";
            try
            {
                var psi = new ProcessStartInfo(file) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true };
                foreach (var a in args) psi.ArgumentList.Add(a);
                using (var p = Process.Start(psi))
                {
                    var o = p.StandardOutput.ReadToEndAsync();
                    p.StandardError.ReadToEndAsync();
                    if (!p.WaitForExit(8000)) { try { p.Kill(); } catch (Exception) { } return -1; }
                    output = o.Result;
                    return p.ExitCode;
                }
            }
            catch (Exception) { return -1; }
        }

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
