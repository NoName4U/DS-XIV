using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>
    /// DS-XIV's own copy of Sunshine (bundled in the release zip): its config, apps, login, certificate and log all live in
    /// %LOCALAPPDATA%\DS-XIV\sunshine, and it uses its own ports, so a Sunshine or Apollo the player installed themselves is never
    /// touched. The approach follows DS Forever Desktop (github.com/Jreese702/DS-Forever, GPL-3.0).
    /// </summary>
    public sealed class SunshineFiles
    {
        /// <summary>the stream server's program: the bundled sunshine.exe on Windows; on Linux the installed one (or the one
        /// picked in Settings). Null if there is none.</summary>
        public string Exe;
        public string ExeDir => Exe == null || Paths.FlatpakId(Exe) != null ? null : Path.GetDirectoryName(Exe);
        public string DataDir => Path.Combine(Paths.DataDir, "sunshine");
        public string Conf => Path.Combine(DataDir, "sunshine.conf");
        public string State => Path.Combine(DataDir, "sunshine_state.json");
        public string Credentials => Path.Combine(DataDir, "credentials.json");
        public string Apps => Path.Combine(DataDir, "apps.json");
        public string Cert => Path.Combine(DataDir, "cacert.pem");
        public string Pkey => Path.Combine(DataDir, "cakey.pem");
        public string LogFile => Path.Combine(DataDir, "sunshine.log");

        public const string GameAppName = "FINAL FANTASY XIV";

        static string P(string path) => path.Replace('\\', '/');

        bool kdeAllowed, usesPortal;

        /// <summary>Sunshine captures the screen through the desktop's screen sharing (Linux, Flatpak or AppImage, Wayland).</summary>
        public bool UsesPortal => usesPortal;

        public void Write(int basePort, bool upnp, string display = null)
        {
            Directory.CreateDirectory(DataDir);
            DedupePairedDevices();
            File.WriteAllText(Conf, ConfText(basePort, upnp, display), new UTF8Encoding(false));
            File.WriteAllText(Apps, AppsJson(), new UTF8Encoding(false));
        }

        /// <summary>sunshine.conf's text for these settings (what Write writes)</summary>
        public string ConfText(int basePort, bool upnp, string display = null)
        {
            usesPortal = false;
            var kv = new List<KeyValuePair<string, string>>
            {
                new("sunshine_name", SafeName(Environment.MachineName)),
                new("port", basePort.ToString()),
                new("address_family", "ipv4"),
                // the web page / API answers this PC only; DS-XIV Desktop is the only thing that talks to it
                new("origin_web_ui_allowed", "pc"),
                // "Away from home": Sunshine asks the router to forward its own ports
                new("upnp", upnp ? "enabled" : "disabled"),
                new("system_tray", "disabled"),
                new("notify_pre_releases", "disabled"),
                new("install_steam_audio_drivers", "disabled"),
                // 0: Sunshine offers what the encoder can; the handheld picks (see PreferH264)
                new("hevc_mode", "0"),
                new("av1_mode", "0"),
                new("min_log_level", "2"),
                new("file_state", P(State)),
                new("credentials_file", P(Credentials)),
                new("file_apps", P(Apps)),
                new("cert", P(Cert)),
                new("pkey", P(Pkey)),
                new("log_path", P(LogFile)),
            };
            if (OperatingSystem.IsWindows()) kv.Add(new("nvenc_opengl_vulkan_on_dxgi", "disabled"));
            // the monitor to stream (empty = the main monitor; Linux: Sunshine's monitor number)
            if (!string.IsNullOrWhiteSpace(display)) kv.Add(new("output_name", display.Trim()));
            // Linux, a Flatpak or AppImage Sunshine on a Wayland desktop: these can't use KMS, and on their own they'd settle on
            // X11 (XWayland), which shows a black screen. The desktop's screen sharing (the portal) works: it asks once.
            if (OperatingSystem.IsLinux() && !Paths.SunshineCanUseKms(Exe) && !string.IsNullOrEmpty(Environment.GetEnvironmentVariable("WAYLAND_DISPLAY")))
            {
                kv.Add(new("capture", "portal"));
                usesPortal = true;
                if (!kdeAllowed) { kdeAllowed = true; Platform.AllowKdeRemoteDesktop(Paths.FlatpakId(Exe)); }
            }
            // Linux: VA-API, the long-proven video encoder for AMD and Intel (what Steam Remote Play uses on the Steam Deck).
            // Newer Sunshine tries its Vulkan encoder first, which on the Steam Deck (RADV) streamed broken, blocky video
            // (reported 2026-12-09). Sunshine falls back to its own choice when VA-API doesn't work (NVIDIA, say).
            if (OperatingSystem.IsLinux()) kv.Add(new("encoder", "vaapi"));
            var sb = new StringBuilder("# Written by DS-XIV Desktop. Edits are replaced at the next start.\n");
            foreach (var p in kv) sb.Append(p.Key).Append(" = ").Append(p.Value).Append('\n');
            return sb.ToString();
        }

        /// <summary>
        /// Sunshine (2026.914 at least) added a device again each time it paired again, and then refused it: it lets a device
        /// in only when it's listed exactly once ("The client is not authorized. Certificate verification failed", 401,
        /// reported 2026-12-09 with the same phone listed 6 times). Keeps the newest entry of each certificate. Called
        /// while Sunshine is stopped (it writes this file itself while running).
        /// </summary>
        void DedupePairedDevices()
        {
            try
            {
                if (!File.Exists(State)) return;
                var doc = System.Text.Json.Nodes.JsonNode.Parse(File.ReadAllText(State));
                var root = doc?["root"] as System.Text.Json.Nodes.JsonObject;
                if (root?["named_devices"] is not System.Text.Json.Nodes.JsonArray devices) return;
                var seen = new HashSet<string>();
                var keep = new List<System.Text.Json.Nodes.JsonNode>();
                for (int i = devices.Count - 1; i >= 0; i--) // newest last: keep the last of each
                {
                    var d = devices[i];
                    var cert = d?["cert"]?.GetValue<string>()?.Replace("\r", "").Trim();
                    if (cert != null && !seen.Add(cert)) continue;
                    keep.Insert(0, d);
                }
                if (keep.Count == devices.Count) return;
                int removed = devices.Count - keep.Count;
                devices.Clear();
                foreach (var d in keep) devices.Add(d?.DeepClone());
                File.WriteAllText(State, doc.ToJsonString(new System.Text.Json.JsonSerializerOptions { WriteIndented = true }), new UTF8Encoding(false));
                Log.I("sunshine: removed " + removed + " duplicate paired device entr" + (removed == 1 ? "y" : "ies"));
            }
            catch (Exception e) { Log.W("sunshine: paired devices: " + e.Message); }
        }

        /// <summary>
        /// The handheld streams H.264 from this PC when its codec setting is Auto, if true. Was true for Linux with AMD graphics
        /// (the Steam Deck) since 0.8.4, after blocky HEVC on a hotel connection; on home Wi-Fi with the fixed Sunshine, HEVC was
        /// clean and felt the same as H.264 (2026-12-10), so Auto lets the handheld pick (HEVC where it can) everywhere again.
        /// The handheld still reads this, for a PC that needs it later.
        /// </summary>
        public static bool PreferH264 => false;

        /// <summary>
        /// Two apps. "FINAL FANTASY XIV": starting it asks DS-XIV Desktop to start the game the player's way (Steam, XIVLauncher or
        /// the official launcher) unless it already runs. "Desktop": just the screen. Both tell DS-XIV Desktop when a stream starts and
        /// stops (the prep commands), which drives "close FFXIV after the stream".
        /// </summary>
        static string AppsJson()
        {
            // No prep or detached commands: the portable Sunshine can't start other programs (Windows answers
            // "access denied"), and a failed prep command makes Sunshine refuse the app ("Failed to start the
            // specified application", error -1 in the app; reported 2026-12-08, and DS Forever found the same).
            // Instead the DS-XIV app tells DS-XIV Desktop over its link: stream start (which starts FFXIV),
            // a heartbeat while streaming, and stream end.
            var game = new Dictionary<string, object>
            {
                ["name"] = GameAppName,
                ["auto-detach"] = true,
                ["wait-all"] = false,
            };
            var desktop = new Dictionary<string, object>
            {
                ["name"] = "Desktop",
                ["image-path"] = "desktop.png",
                ["auto-detach"] = true,
                ["wait-all"] = false,
            };
            return Json.Write(new Dictionary<string, object>
            {
                ["env"] = new Dictionary<string, object>(),
                ["apps"] = new object[] { game, desktop },
            });
        }

        static string SafeName(string s)
        {
            var t = new string((s ?? "PC").Where(c => char.IsLetterOrDigit(c) || c == '-' || c == '_' || c == ' ').ToArray()).Trim();
            return t.Length == 0 ? "PC" : (t.Length > 40 ? t.Substring(0, 40) : t);
        }
    }

    /// <summary>
    /// Picks Sunshine's base port: never the stock block (47984-48010) a separately installed Sunshine or Apollo uses.
    /// HTTP = base, HTTPS = base-5, web/API = base+1, RTSP = base+21, UDP video/control/audio = base+9..11.
    /// </summary>
    public static class PortPlanner
    {
        static readonly int[] Candidates = { 50989, 51189, 46989, 45989, 44989 };
        static readonly int[] TcpOffsets = { -5, 0, 1, 21 };
        static readonly int[] UdpOffsets = { 9, 10, 11 };

        /// <summary>
        /// The base port: the one this PC used before if it's still free (the handhelds paired with it know it), else the
        /// first free candidate, skipping <paramref name="avoid"/> (other DS-XIV PCs' ports on this network) when it can.
        /// </summary>
        public static int Pick(int sticky, ICollection<int> avoid = null)
        {
            var order = new List<int>();
            if (sticky > 0) order.Add(sticky);
            var rest = Candidates.Where(c => c != sticky).ToList();
            if (avoid != null && avoid.Count > 0) rest = rest.Where(c => !avoid.Contains(c)).Concat(rest.Where(avoid.Contains)).ToList();
            order.AddRange(rest);
            foreach (var b in order)
                if (TcpOffsets.All(o => TcpFree(b + o)) && UdpOffsets.All(o => UdpFree(b + o))) return b;
            return sticky > 0 ? sticky : Candidates[0];
        }

        public static IEnumerable<int> TcpPorts(int b) => TcpOffsets.Select(o => b + o);
        public static IEnumerable<int> UdpPorts(int b) => UdpOffsets.Select(o => b + o);

        // read from the listener table rather than by binding: a test bind is itself what raises the Windows Firewall prompt
        static bool TcpFree(int port)
        {
            try { return !System.Net.NetworkInformation.IPGlobalProperties.GetIPGlobalProperties().GetActiveTcpListeners().Any(e => e.Port == port); }
            catch (Exception) { return true; }
        }

        static bool UdpFree(int port)
        {
            try { return !System.Net.NetworkInformation.IPGlobalProperties.GetIPGlobalProperties().GetActiveUdpListeners().Any(e => e.Port == port); }
            catch (Exception) { return true; }
        }
    }

    /// <summary>
    /// Runs the bundled sunshine.exe as a windowless child process (not a service), stopped with DS-XIV Desktop. A Windows job
    /// object makes sure it also goes if DS-XIV Desktop is killed. It is restarted with a back-off if it dies on its own.
    /// </summary>
    public sealed class SunshineHost : IDisposable
    {
        readonly SunshineFiles files;
        readonly object gate = new object();
        Process proc;
        IntPtr job = IntPtr.Zero;
        bool wanted;
        int crashes;
        DateTime startedUtc;
        Timer restartTimer;

        public string Status { get; private set; } = "stopped";
        public event Action Changed;

        public SunshineHost(SunshineFiles files) { this.files = files; }

        public bool Available => Paths.SunshineExists(files.Exe);
        public bool Running { get { lock (gate) return proc != null && !proc.HasExited; } }

        void Say(string s)
        {
            Status = s;
            Log.I("sunshine: " + s);
            try { Changed?.Invoke(); } catch (Exception) { }
        }

        ProcessStartInfo Psi(string args)
        {
            // Linux: setpriv ends Sunshine if DS-XIV Desktop goes away without stopping it (Windows uses a job object)
            var setpriv = OperatingSystem.IsLinux() ? Platform.FindOnPath("setpriv") : null;
            // a Flatpak runs through "flatpak run" (its sandbox ends with it); an AppImage needs the "run" permission
            var flatpakId = Paths.FlatpakId(files.Exe);
            string exe = files.Exe;
            if (flatpakId != null)
            {
                exe = Platform.FindOnPath("flatpak") ?? "flatpak";
                // Sunshine's own fixed build, once DS-XIV Desktop installed it next to Flathub's (see SunshineInstall.FixedBuild)
                // (unless Flathub's has since caught up: then Flathub's again)
                var branch = flatpakId == "dev.lizardbyte.app.Sunshine" && Paths.FlatpakBranchInstalled(flatpakId, SunshineInstall.FixedBranch)
                    && SunshineInstall.UseFixedBranch() ? "--branch=" + SunshineInstall.FixedBranch + " " : "";
                args = "run " + branch + flatpakId + " " + args;
            }
            else
            {
                Paths.MakeRunnable(exe);
            }
            var psi = setpriv != null
                ? new ProcessStartInfo(setpriv, "--pdeathsig KILL -- \"" + exe + "\" " + args)
                : new ProcessStartInfo(exe, args);
            // Windows: Sunshine finds its assets/ (web files, shaders) from its own folder
            psi.WorkingDirectory = OperatingSystem.IsWindows() ? files.ExeDir : files.DataDir;
            psi.UseShellExecute = false;
            psi.CreateNoWindow = true;
            psi.RedirectStandardOutput = true;
            psi.RedirectStandardError = true;
            psi.RedirectStandardInput = true;
            return psi;
        }

        string PidFile => Path.Combine(files.DataDir, "sunshine.pid");

        /// <summary>
        /// Linux, a Flatpak Sunshine: ends our Sunshine's sandboxes. Killing "flatpak run" doesn't end the Sunshine inside
        /// it, which then keeps the ports and every later start fails ("Couldn't bind RTSP server ... Address already in
        /// use"). Only instances started with our config are ended, so a Sunshine the player runs themselves is left alone.
        /// </summary>
        public static void KillFlatpakSunshines(SunshineFiles files)
        {
            var id = Paths.FlatpakId(files?.Exe);
            var flatpak = id == null ? null : Platform.FindOnPath("flatpak");
            if (flatpak == null) return;
            try
            {
                var psi = new ProcessStartInfo(flatpak) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true };
                foreach (var a in new[] { "ps", "--columns=instance,application,pid,child-pid" }) psi.ArgumentList.Add(a);
                string list;
                using (var p = Process.Start(psi))
                {
                    list = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(5000);
                }
                foreach (var line in list.Split('\n'))
                {
                    var c = line.Split(new[] { '\t', ' ' }, StringSplitOptions.RemoveEmptyEntries);
                    if (c.Length < 2 || c[1] != id) continue;
                    bool ours = false;
                    foreach (var pid in c.Skip(2))
                    {
                        try
                        {
                            var cmd = File.ReadAllText("/proc/" + pid + "/cmdline").Replace('\0', ' ');
                            if (cmd.Contains(files.Conf)) ours = true;
                        }
                        catch (Exception) { }
                    }
                    // the sandbox's own processes aren't always readable: then look inside it for our config
                    if (!ours) ours = InstanceUsesConf(c[0], files.Conf);
                    if (!ours) continue;
                    Log.I("sunshine: ending its Flatpak instance " + c[0]);
                    var kill = new ProcessStartInfo(flatpak) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true };
                    kill.ArgumentList.Add("kill");
                    kill.ArgumentList.Add(c[0]);
                    using (var k = Process.Start(kill)) k.WaitForExit(5000);
                }
            }
            catch (Exception e) { Log.W("sunshine: flatpak ps/kill: " + e.Message); }
        }

        /// <summary>true if any process in this Flatpak instance has our config on its command line</summary>
        static bool InstanceUsesConf(string instance, string conf)
        {
            try
            {
                foreach (var dir in Directory.GetDirectories("/proc"))
                {
                    var pid = Path.GetFileName(dir);
                    if (!pid.All(char.IsDigit)) continue;
                    try
                    {
                        var cmd = File.ReadAllText(Path.Combine(dir, "cmdline")).Replace('\0', ' ');
                        if (!cmd.Contains(conf)) continue;
                        var info = Path.Combine(dir, "root/.flatpak-info");
                        if (File.Exists(info) && File.ReadAllText(info).Contains("instance-id=" + instance)) return true;
                    }
                    catch (Exception) { }
                }
            }
            catch (Exception) { }
            return false;
        }

        /// <summary>Linux: a Sunshine left from an earlier DS-XIV Desktop that didn't stop it (it holds the ports)</summary>
        void StopLeftover()
        {
            if (OperatingSystem.IsWindows()) return;
            KillFlatpakSunshines(files);
            try
            {
                if (!File.Exists(PidFile)) return;
                if (int.TryParse(File.ReadAllText(PidFile).Trim(), out int pid))
                {
                    using (var p = Process.GetProcessById(pid))
                    {
                        // a Flatpak's process is its sandbox (bwrap) or flatpak itself
                        if (p.ProcessName.StartsWith("sunshine", StringComparison.OrdinalIgnoreCase)
                            || (Paths.FlatpakId(files.Exe) != null && (p.ProcessName == "bwrap" || p.ProcessName == "flatpak")))
                        {
                            Log.I("sunshine: stopping one left from before (pid " + pid + ")");
                            p.Kill();
                            p.WaitForExit(5000);
                        }
                    }
                }
            }
            catch (Exception) { }
            try { File.Delete(PidFile); } catch (Exception) { }
        }

        /// <summary>sunshine.exe &lt;conf&gt; --creds user pass: writes the API login into our credentials file, then exits</summary>
        public bool SetCredentials(string user, string pass)
        {
            if (!Available) return false;
            try
            {
                using (var p = Process.Start(Psi("\"" + files.Conf + "\" --creds " + user + " " + pass)))
                {
                    p.StandardOutput.ReadToEnd();
                    if (!p.WaitForExit(30000)) { try { p.Kill(); } catch (Exception) { } return false; }
                }
            }
            catch (Exception e) { Log.W("sunshine --creds: " + e.Message); return false; }
            return File.Exists(files.Credentials);
        }

        public void Start()
        {
            lock (gate)
            {
                wanted = true;
                if (proc != null && !proc.HasExited) return;
                if (!Available)
                {
                    Say(OperatingSystem.IsWindows() ? "not found (the sunshine folder is missing next to DSXIVDesktop.exe)"
                        : "not found: install Sunshine, then click Search in Settings → Linux setup");
                    return;
                }
                StopLeftover();
                try
                {
                    try { StartedConf = File.ReadAllText(files.Conf); } catch (Exception) { StartedConf = null; }
                    var p = new Process { StartInfo = Psi("\"" + files.Conf + "\""), EnableRaisingEvents = true };
                    p.OutputDataReceived += (s, e) => { };
                    p.ErrorDataReceived += (s, e) => { };
                    p.Exited += OnExited;
                    p.Start();
                    p.BeginOutputReadLine();
                    p.BeginErrorReadLine();
                    if (OperatingSystem.IsWindows()) AddToJob(p);
                    else try { File.WriteAllText(PidFile, p.Id.ToString()); } catch (Exception) { }
                    proc = p;
                    startedUtc = DateTime.UtcNow;
                    Say("running");
                }
                catch (Exception e) { Say("failed to start: " + e.Message); }
            }
        }

        void OnExited(object sender, EventArgs e)
        {
            int code = -1;
            try { code = ((Process)sender).ExitCode; } catch (Exception) { }
            lock (gate)
            {
                if (!ReferenceEquals(sender, proc)) return;
                proc = null;
                if (!wanted) { Say("stopped"); return; }
                // a run of a few minutes counts as healthy: back to the short delay (the delays used to keep growing
                // across monitor switches, up to a minute: 2026-12-08)
                if (DateTime.UtcNow - startedUtc > TimeSpan.FromMinutes(3)) crashes = 0;
                crashes++;
                int delay = crashes == 1 ? 2 : Math.Min(60, 2 << Math.Min(crashes, 5));
                Say("stopped unexpectedly (code " + code + "), restarting in " + delay + " s");
                if (Paths.FlatpakId(files.Exe) != null) System.Threading.Tasks.Task.Run(() => KillFlatpakSunshines(files));
                restartTimer?.Dispose();
                restartTimer = new Timer(_ => { if (wanted) Start(); }, null, delay * 1000, Timeout.Infinite);
            }
        }

        /// <summary>Sunshine reached "ready" (its servers started): the next stop is not a crash loop</summary>
        public void MarkHealthy() { lock (gate) crashes = 0; }

        /// <summary>the config text Sunshine was last started with (to skip a restart when the settings came back to it)</summary>
        public string StartedConf { get; private set; }

        public void Stop()
        {
            Process p;
            lock (gate)
            {
                wanted = false;
                restartTimer?.Dispose();
                restartTimer = null;
                p = proc;
                proc = null;
            }
            if (p == null) return;
            try
            {
                if (!p.HasExited)
                {
                    p.Kill();
                    p.WaitForExit(5000);
                }
            }
            catch (Exception) { }
            KillFlatpakSunshines(files);
            Say("stopped");
        }

        public void Dispose()
        {
            Stop();
            if (job != IntPtr.Zero) { CloseHandle(job); job = IntPtr.Zero; }
        }

        void AddToJob(Process p)
        {
            try
            {
                if (job == IntPtr.Zero)
                {
                    job = CreateJobObject(IntPtr.Zero, null);
                    var info = new JOBOBJECT_EXTENDED_LIMIT_INFORMATION();
                    info.BasicLimitInformation.LimitFlags = 0x2000; // JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE
                    int len = Marshal.SizeOf(typeof(JOBOBJECT_EXTENDED_LIMIT_INFORMATION));
                    IntPtr ptr = Marshal.AllocHGlobal(len);
                    try
                    {
                        Marshal.StructureToPtr(info, ptr, false);
                        SetInformationJobObject(job, 9 /* JobObjectExtendedLimitInformation */, ptr, (uint)len);
                    }
                    finally { Marshal.FreeHGlobal(ptr); }
                }
                AssignProcessToJobObject(job, p.Handle);
            }
            catch (Exception e) { Log.W("job object: " + e.Message); }
        }

        [StructLayout(LayoutKind.Sequential)]
        struct JOBOBJECT_BASIC_LIMIT_INFORMATION
        {
            public long PerProcessUserTimeLimit;
            public long PerJobUserTimeLimit;
            public uint LimitFlags;
            public UIntPtr MinimumWorkingSetSize;
            public UIntPtr MaximumWorkingSetSize;
            public uint ActiveProcessLimit;
            public UIntPtr Affinity;
            public uint PriorityClass;
            public uint SchedulingClass;
        }

        [StructLayout(LayoutKind.Sequential)]
        struct IO_COUNTERS
        {
            public ulong ReadOperationCount, WriteOperationCount, OtherOperationCount, ReadTransferCount, WriteTransferCount, OtherTransferCount;
        }

        [StructLayout(LayoutKind.Sequential)]
        struct JOBOBJECT_EXTENDED_LIMIT_INFORMATION
        {
            public JOBOBJECT_BASIC_LIMIT_INFORMATION BasicLimitInformation;
            public IO_COUNTERS IoInfo;
            public UIntPtr ProcessMemoryLimit;
            public UIntPtr JobMemoryLimit;
            public UIntPtr PeakProcessMemoryUsed;
            public UIntPtr PeakJobMemoryUsed;
        }

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode)]
        static extern IntPtr CreateJobObject(IntPtr attrs, string name);

        [DllImport("kernel32.dll")]
        static extern bool SetInformationJobObject(IntPtr job, int infoClass, IntPtr info, uint length);

        [DllImport("kernel32.dll")]
        static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);

        [DllImport("kernel32.dll")]
        static extern bool CloseHandle(IntPtr handle);
    }

    /// <summary>
    /// Sunshine's local web API on https://127.0.0.1:(base+1), with basic auth. Used for one thing: typing the Moonlight pairing PIN
    /// for the player. Newer Sunshine lists waiting pairings (GET /api/pin) and takes {"pairing_id","pin","name"}; older builds take
    /// {"pin","name"}. POSTs carry the CSRF token from /api/csrf-token.
    /// </summary>
    public sealed class SunshineApi : IDisposable
    {
        readonly HttpClient http;
        readonly string baseUrl;
        string csrf;

        public SunshineApi(int basePort, string user, string pass)
        {
            baseUrl = "https://127.0.0.1:" + (basePort + 1);
            var h = new HttpClientHandler
            {
                // Sunshine's own self-signed certificate, on this PC only
                ServerCertificateCustomValidationCallback = (req, cert, chain, errors) => req.RequestUri.Host == "127.0.0.1",
                UseProxy = false,
            };
            http = new HttpClient(h) { Timeout = TimeSpan.FromSeconds(30) };
            http.DefaultRequestHeaders.Authorization =
                new AuthenticationHeaderValue("Basic", Convert.ToBase64String(Encoding.UTF8.GetBytes(user + ":" + pass)));
        }

        async Task<Dictionary<string, object>> Get(string path)
        {
            using (var r = await http.GetAsync(baseUrl + path).ConfigureAwait(false))
            {
                if (r.StatusCode == HttpStatusCode.Unauthorized) throw new UnauthorizedAccessException("Sunshine refused DS-XIV's login");
                return Json.Obj(await r.Content.ReadAsStringAsync().ConfigureAwait(false)) ?? new Dictionary<string, object>();
            }
        }

        async Task<Dictionary<string, object>> Post(string path, object body)
        {
            if (csrf == null)
            {
                try { csrf = (await Get("/api/csrf-token").ConfigureAwait(false)).Str("csrf_token"); }
                catch (Exception) { csrf = null; }
            }
            for (int attempt = 0; attempt < 2; attempt++)
            {
                var req = new HttpRequestMessage(HttpMethod.Post, baseUrl + path)
                {
                    Content = new StringContent(Json.Write(body), Encoding.UTF8, "application/json"),
                };
                if (csrf != null) req.Headers.TryAddWithoutValidation("X-CSRF-Token", csrf);
                using (var r = await http.SendAsync(req).ConfigureAwait(false))
                {
                    var text = await r.Content.ReadAsStringAsync().ConfigureAwait(false);
                    if (r.StatusCode == HttpStatusCode.Unauthorized) throw new UnauthorizedAccessException("Sunshine refused DS-XIV's login");
                    var o = Json.Obj(text) ?? new Dictionary<string, object> { ["_status"] = (int)r.StatusCode, ["_body"] = text };
                    if (attempt == 0 && (o.Str("error") ?? "").IndexOf("CSRF", StringComparison.OrdinalIgnoreCase) >= 0)
                    {
                        csrf = (await Get("/api/csrf-token").ConfigureAwait(false)).Str("csrf_token");
                        continue;
                    }
                    return o;
                }
            }
            return new Dictionary<string, object>();
        }

        public async Task<bool> Alive()
        {
            try { await Get("/api/clients/list").ConfigureAwait(false); return true; }
            catch (Exception) { return false; }
        }

        /// <summary>
        /// Types the PIN the device shows into Sunshine. The device starts its pairing handshake at the same time; this waits (up to
        /// [seconds]) for that handshake to show up in Sunshine, then submits. True when Sunshine accepted it.
        /// </summary>
        public async Task<bool> SubmitPin(string pin, string deviceName, int seconds = 30)
        {
            // A device pairing again replaces its old pairing. Sunshine would otherwise list it twice and then refuse it
            // (see SunshineFiles.DedupePairedDevices). Its old entries carry the same name; its new one is added after the PIN.
            await RemoveClientsNamed(deviceName).ConfigureAwait(false);
            var until = DateTime.UtcNow.AddSeconds(seconds);
            while (DateTime.UtcNow < until)
            {
                string pairingId = null;
                bool listsPairings = false;
                try
                {
                    var o = await Get("/api/pin").ConfigureAwait(false);
                    if (o.TryGetValue("pairings", out var arr) && arr is object[] items)
                    {
                        listsPairings = true;
                        var first = items.OfType<Dictionary<string, object>>().FirstOrDefault();
                        pairingId = first.Str("id");
                    }
                }
                catch (UnauthorizedAccessException) { throw; }
                catch (Exception) { /* older Sunshine: no GET /api/pin */ }

                if (!listsPairings || pairingId != null)
                {
                    var body = new Dictionary<string, object> { ["pin"] = pin, ["name"] = deviceName };
                    if (pairingId != null) body["pairing_id"] = pairingId;
                    try
                    {
                        var res = await Post("/api/pin", body).ConfigureAwait(false);
                        if (res.Bool("status")) return true;
                        Log.W("sunshine pin: " + Json.Write(res));
                    }
                    catch (TaskCanceledException) { /* Sunshine doesn't answer a wrong PIN */ }
                    if (!listsPairings) await Task.Delay(1500).ConfigureAwait(false);
                    else return false;
                }
                else
                {
                    await Task.Delay(500).ConfigureAwait(false);
                }
            }
            return false;
        }

        /// <summary>Unpairs Sunshine's clients with this name (a device that's pairing again).</summary>
        /// <summary>forgets every device Sunshine has paired (they need to pair again)</summary>
        public async Task<bool> UnpairAll()
        {
            try
            {
                var res = await Post("/api/clients/unpair-all", new Dictionary<string, object>()).ConfigureAwait(false);
                if (!res.Bool("status")) Log.W("sunshine unpair-all: " + Json.Write(res));
                return res.Bool("status");
            }
            catch (Exception e) { Log.W("sunshine unpair-all: " + e.Message); return false; }
        }

        /// <summary>forgets the devices Sunshine has paired under this name</summary>
        public Task Unpair(string name) => RemoveClientsNamed(name, "was forgotten");

        async Task RemoveClientsNamed(string name, string why = "is pairing again")
        {
            if (string.IsNullOrWhiteSpace(name)) return;
            try
            {
                var list = await Get("/api/clients/list").ConfigureAwait(false);
                if (!(list.TryGetValue("named_certs", out var arr) && arr is object[] items)) return;
                int n = 0;
                foreach (var c in items.OfType<Dictionary<string, object>>())
                {
                    var uuid = c.Str("uuid");
                    if (string.IsNullOrEmpty(uuid) || !string.Equals(c.Str("name"), name, StringComparison.Ordinal)) continue;
                    var res = await Post("/api/clients/unpair", new Dictionary<string, object> { ["uuid"] = uuid }).ConfigureAwait(false);
                    if (res.Bool("status")) n++;
                    else Log.W("sunshine unpair: " + Json.Write(res));
                }
                if (n > 0) Log.I("sunshine: " + name + " " + why + ": removed its " + n + " pairing" + (n == 1 ? "" : "s"));
            }
            catch (UnauthorizedAccessException) { throw; }
            catch (Exception e) { Log.W("sunshine: old pairings of " + name + ": " + e.Message); }
        }

        public void Dispose() => http.Dispose();
    }
}
