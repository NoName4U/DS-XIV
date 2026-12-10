using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>Everything DS-XIV Desktop does, without the window: the window only shows <see cref="Core"/>'s state.</summary>
    public sealed class Core : IDisposable
    {
        /// <summary>"0.9.1", or "0.9.1.1" for a hotfix (four parts only when the fourth isn't 0)</summary>
        public static string Version
        {
            get
            {
                var v = Assembly.GetExecutingAssembly().GetName().Version;
                return v.Revision > 0 ? v.ToString(4) : v.ToString(3);
            }
        }

        public Settings Settings { get; private set; }
        public SunshineFiles Files { get; private set; }
        public SunshineHost Sunshine { get; private set; }
        public Game Game { get; private set; }
        public Upnp Upnp { get; } = new Upnp();
        public Tunnel Tunnel { get; } = new Tunnel();
        public int SunshinePort { get; private set; }
        public string BridgeStatus { get; private set; } = "starting";

        /// <summary>a newer release, once a check found one</summary>
        public UpdateInfo Update { get; private set; }
        public string UpdateStatus { get; private set; } = "not checked yet";
        int updateChecking;

        public string PairCode { get; private set; }
        DateTime codeExpiresUtc;
        int codeFailures;

        BridgeServer bridge;
        DiscoveryResponder discovery;
        Timer upnpTimer, tick, updateTimer;

        /// <summary>something on screen may have changed (raised on any thread)</summary>
        public event Action Changed;
        /// <summary>a second copy of the app was started: show the window</summary>
        public event Action ShowRequested;

        void Raise() { try { Changed?.Invoke(); } catch (Exception) { } }

        public void Start()
        {
            Log.I("DS-XIV Desktop " + Version + " starting");
            Settings = Settings.Load();
            Files = new SunshineFiles { Exe = Paths.SunshineExe(Settings.SunshinePath) };
            Game = new Game(() => Settings);
            Game.Changed += Raise;
            Game.Ended += RestartSunshineAfterStream;
            Game.Ended += () => { if (restartAfterThisStream) ScheduleSunshineRestart(); };

            StartSunshine();
            Tunnel.Changed += Raise;
            if (Settings.PlayAnywhere) StartTunnel();

            bridge = new BridgeServer(Handle);
            try { bridge.Start(); BridgeStatus = "listening on port " + BridgeServer.Port; }
            catch (Exception e) { BridgeStatus = "couldn't open port " + BridgeServer.Port + ": " + e.Message; Log.W("bridge: " + e.Message); }

            DiscoveryResponder.SunshinePort = () => SunshinePort;
            DiscoveryResponder.Upnp = () => Settings.AwayFromHome;
            discovery = new DiscoveryResponder();
            discovery.Start();
            peerTimer = new Timer(_ => CheckUpnpPeers(), null, TimeSpan.FromSeconds(10), TimeSpan.FromMinutes(10));

            NewCode();
            Settings.ApplyStartWithWindows();
            upnpTimer = new Timer(_ => RefreshUpnp(), null, TimeSpan.FromSeconds(5), TimeSpan.FromMinutes(20));
            updateTimer = new Timer(_ => { if (Settings.CheckForUpdates) CheckForUpdates(); }, null, TimeSpan.FromSeconds(15), TimeSpan.FromHours(6));
            tick = new Timer(_ => Tick(), null, TimeSpan.FromSeconds(3), TimeSpan.FromSeconds(3));
        }

        void StartSunshine()
        {
            // a Flatpak Sunshine left running would hold the ports and push ours to other ones
            SunshineHost.KillFlatpakSunshines(Files);
            // a new install: not the stream ports another DS-XIV PC here uses (an existing one keeps its ports: the handhelds
            // paired with it know them)
            List<int> others = null;
            if (Settings.SunshinePort <= 0)
            {
                try { others = LanPeers.Find(800).GetAwaiter().GetResult().Select(p => p.SunshinePort).Where(p => p > 0).ToList(); }
                catch (Exception) { }
                if (others != null && others.Count > 0) Log.I("ports: other DS-XIV PCs here use " + string.Join(", ", others));
            }
            SunshinePort = PortPlanner.Pick(Settings.SunshinePort, others);
            bool save = false;
            if (SunshinePort != Settings.SunshinePort) { Settings.SunshinePort = SunshinePort; save = true; }
            if (string.IsNullOrEmpty(Settings.SunshineUser) || string.IsNullOrEmpty(Crypto.Unprotect(Settings.SunshinePassProtected)))
            {
                Settings.SunshineUser = "dsxiv";
                Settings.SunshinePassProtected = Crypto.Protect(Crypto.RandomHex(16));
                save = true;
            }
            if (save) Settings.Save();

            Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
            Sunshine = new SunshineHost(Files);
            Sunshine.Changed += Raise;
            if (Sunshine.Available)
            {
                if (!Sunshine.SetCredentials(Settings.SunshineUser, Crypto.Unprotect(Settings.SunshinePassProtected)))
                    Log.W("sunshine: couldn't set its login");
                Sunshine.Start();
            }
            else
            {
                Sunshine.Start(); // reports "not found"
            }
        }

        /// <summary>the ports the handheld needs: the stream server's (Moonlight's), the DS-XIV link and the XIV Duo plugin</summary>
        void StartTunnel()
        {
            int b = SunshinePort;
            var tcp = new[] { b - 5, b, b + 21, BridgeServer.Port, Settings.CompanionPort };
            var udp = new[] { b + 9, b + 10, b + 11 };
            Tunnel.Start(TunnelHostname(), tcp, udp);
        }

        /// <summary>this PC's name on the tailnet: "dsxiv-" and the PC's name, in the letters a device name allows</summary>
        static string TunnelHostname()
        {
            var name = new string(Environment.MachineName.ToLowerInvariant().Select(c => char.IsLetterOrDigit(c) && c < 128 ? c : '-').ToArray()).Trim('-');
            if (name.Length > 40) name = name.Substring(0, 40);
            return "dsxiv-" + (name == "" ? "pc" : name);
        }

        /// <summary>turns "Play anywhere" on or off (the sign-in is kept either way)</summary>
        public void SetPlayAnywhere(bool on)
        {
            Settings.PlayAnywhere = on;
            Settings.Save();
            if (on) StartTunnel(); else Tunnel.Stop();
            Raise();
        }

        /// <summary>Applies changed settings: rewrites Sunshine's config and restarts it if "away from home" changed.</summary>
        public void SettingsChanged(bool restartSunshine)
        {
            Settings.Save();
            Settings.ApplyStartWithWindows();
            if (restartSunshine)
            {
                if (Settings.AwayFromHome) RefreshUpnp();
                else _ = Upnp.Remove(UpnpPorts());
                CheckUpnpPeers();
                ScheduleSunshineRestart();
            }
            Raise();
        }

        int settingsRestart;
        volatile bool restartAfterThisStream, forceRestart;

        /// <summary>the stream server restarts with new settings once the stream ends</summary>
        public bool SunshineRestartPending => restartAfterThisStream;

        /// <summary>
        /// Restarts Sunshine with changed settings: 3 s after the last change (quick flips make one restart, or none if they
        /// end where they started), and never under a stream (then once it ends). Five quick UPnP flips restarted Sunshine five
        /// times, and a stream starting in between failed ("error 0", 2026-12-10).
        /// </summary>
        void ScheduleSunshineRestart()
        {
            int mine = Interlocked.Increment(ref settingsRestart);
            Task.Run(async () =>
            {
                await Task.Delay(3000).ConfigureAwait(false);
                if (mine != Volatile.Read(ref settingsRestart) || disposed) return;
                ApplySunshineSettings();
            });
        }

        void ApplySunshineSettings()
        {
            if (Game.Streaming)
            {
                if (!restartAfterThisStream) Log.I("sunshine: new settings apply when the stream ends");
                restartAfterThisStream = true;
                Raise();
                return;
            }
            restartAfterThisStream = false;
            var conf = Files.ConfText(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
            bool force = forceRestart;
            forceRestart = false;
            if (!force && Sunshine.Running && conf == Sunshine.StartedConf)
            {
                Log.I("sunshine: settings are back as it runs with: no restart");
                Raise();
                return;
            }
            Log.I(force ? "sunshine: restarting to pick up the controller driver" : "sunshine: restarting with the new settings");
            Sunshine.Stop();
            Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
            Sunshine.Start();
            Raise();
        }

        void Tick()
        {
            if (DateTime.UtcNow > codeExpiresUtc) NewCode();
            Game.CheckHeartbeat();
            Raise();
        }

        public void NewCode()
        {
            PairCode = Crypto.RandomInt(1000000).ToString("D6");
            codeExpiresUtc = DateTime.UtcNow.AddMinutes(10);
            codeFailures = 0;
            Raise();
        }

        public TimeSpan CodeTimeLeft => codeExpiresUtc - DateTime.UtcNow;

        IEnumerable<KeyValuePair<int, string>> UpnpPorts()
        {
            yield return new KeyValuePair<int, string>(BridgeServer.Port, "TCP");
            yield return new KeyValuePair<int, string>(Settings.CompanionPort, "TCP");
        }

        Timer peerTimer;
        int checkingPeers;

        /// <summary>
        /// Another DS-XIV PC on this network that also asks the router to open its ports (UPnP), or null. The router gives
        /// each outside port to one PC, so away from home only one of them answers (the DS-XIV link's port, 11438, is the
        /// same on every PC). Play anywhere has no such limit.
        /// </summary>
        public string UpnpClash { get; private set; }

        void CheckUpnpPeers()
        {
            if (!Settings.AwayFromHome)
            {
                if (UpnpClash != null) { UpnpClash = null; Raise(); }
                return;
            }
            if (Interlocked.Exchange(ref checkingPeers, 1) == 1) return;
            Task.Run(async () =>
            {
                try
                {
                    var clash = (await LanPeers.Find(1500).ConfigureAwait(false)).FirstOrDefault(p => p.Upnp);
                    var name = Settings.AwayFromHome && clash != null ? (clash.Name == "" ? clash.Address : clash.Name) : null;
                    if (name != UpnpClash)
                    {
                        if (name != null) Log.W("upnp: " + name + " (" + clash.Address + ") on this network asks the router for the same ports");
                        UpnpClash = name;
                        Raise();
                    }
                }
                finally { Volatile.Write(ref checkingPeers, 0); }
            });
        }

        void RefreshUpnp()
        {
            if (!Settings.AwayFromHome) { Raise(); return; }
            Task.Run(async () =>
            {
                await Upnp.Refresh(UpnpPorts()).ConfigureAwait(false);
                Raise();
            });
        }

        /// <summary>"ok", "missing" or "unknown": the virtual controller (Windows: the ViGEmBus driver; Linux: /dev/uinput)</summary>
        public static string PadDriver => Platform.ControllerStatus();

        /// <summary>
        /// Windows: installs the controller driver (ViGEmBus), then restarts Sunshine so it uses it (once the stream ends,
        /// if one runs). Returns null, "restart" (Windows wants a restart to finish), or an error.
        /// </summary>
        public async Task<string> InstallControllerDriver(IProgress<string> say)
        {
            var res = await ControllerDriver.Install(say).ConfigureAwait(false);
            if (res == null || res == "restart")
            {
                Log.I("controller: ViGEmBus installed" + (res == "restart" ? " (Windows wants a restart)" : ""));
                forceRestart = true;
                ScheduleSunshineRestart();
            }
            return res;
        }

        /// <summary>Linux: the controller can be fixed from the window (a system password prompt)</summary>
        public static Task<string> FixController() => Platform.RunAsAdmin(Platform.ControllerFixScript);

        /// <summary>
        /// Linux: a reason the stream server can't capture the screen, from its log, or null. Sunshine tries several ways and
        /// logs the ones that fail (KMS without its permission, say) before settling on one that works, so only its final word
        /// counts: "Screencasting with ..." is fine; "Unable to initialize capture method" (or no display) is a problem.
        /// </summary>
        public string CaptureProblem()
        {
            if (OperatingSystem.IsWindows() || Files?.Exe == null) return null;
            string log;
            try
            {
                if (!File.Exists(Files.LogFile)) return null;
                using (var fs = new FileStream(Files.LogFile, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                using (var r = new StreamReader(fs)) log = r.ReadToEnd();
            }
            catch (Exception) { return null; }
            int ok = log.LastIndexOf("Screencasting with", StringComparison.Ordinal);
            int bad = Math.Max(log.LastIndexOf("Unable to initialize capture method", StringComparison.Ordinal),
                      Math.Max(log.LastIndexOf("Unable to find display or encoder", StringComparison.Ordinal),
                               log.LastIndexOf("No display devices are active", StringComparison.Ordinal)));
            int waiting = log.LastIndexOf("Portal capture is awaiting user permission", StringComparison.Ordinal);
            if (waiting > ok && waiting >= bad)
                return "Allow screen sharing in the window your desktop opened (pick the screen FFXIV is on).";
            if (bad < 0 || ok > bad) return null;
            if (log.Contains("Neither WAYLAND_DISPLAY nor DISPLAY"))
                return "The stream server can't see the desktop. Quit DS-XIV Desktop and start it again from the app menu.";
            if (CaptureFixable)
                return "The stream server can't capture the screen: it needs permission to (Linux's CAP_SYS_ADMIN).";
            return "The stream server can't capture the screen. Make sure you're on the desktop (on the Steam Deck, Desktop Mode), then click Try again.";
        }

        string sunshineVersion;

        /// <summary>the running Sunshine's version from its log ("2026.914.233613"), or the last one seen, or null</summary>
        public string SunshineVersion()
        {
            try
            {
                if (Files?.LogFile != null && File.Exists(Files.LogFile))
                {
                    using (var fs = new FileStream(Files.LogFile, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                    using (var r = new StreamReader(fs))
                    {
                        for (int i = 0; i < 20; i++)
                        {
                            var line = r.ReadLine();
                            if (line == null) break;
                            int at = line.IndexOf("Sunshine version: ", StringComparison.Ordinal);
                            if (at < 0) continue;
                            var v = line.Substring(at + 18).Split(' ')[0].Trim();
                            if (v.Length > 0) sunshineVersion = v;
                            break;
                        }
                    }
                }
            }
            catch (Exception) { }
            return sunshineVersion;
        }

        /// <summary>
        /// Linux: the Flatpak Sunshine capturing through the desktop's screen sharing is a build with the portal bug (before
        /// 2026-11-06, Flathub's 2026.914): streams can fail to start. SunshineInstall.UpdateFlatpak installs the fixed build.
        /// </summary>
        public bool SunshineNeedsUpdate
        {
            get
            {
                if (!OperatingSystem.IsLinux() || Files == null || !Files.UsesPortal || Paths.FlatpakId(Files.Exe) != "dev.lizardbyte.app.Sunshine") return false;
                var v = SunshineVersion()?.Split('.');
                return v != null && v.Length >= 2 && int.TryParse(v[0], out int y) && int.TryParse(v[1], out int md)
                    && y * 10000 + md < 20261106;
            }
        }

        /// <summary>Linux: installs Sunshine's fixed build (see SunshineInstall.UpdateFlatpak) and restarts Sunshine on it.</summary>
        public async Task<string> UpdateSunshine(IProgress<string> say)
        {
            try
            {
                await SunshineInstall.UpdateFlatpak(say).ConfigureAwait(false);
                say.Report("Starting Sunshine...");
                sunshineVersion = null;
                await Task.Run(() => UseSunshine(Files.Exe)).ConfigureAwait(false);
                return null;
            }
            catch (Exception e)
            {
                Log.W("sunshine update: " + e);
                return e.Message;
            }
        }

        /// <summary>true if Fix can give Sunshine the capture permission (an installed program, not a Flatpak or AppImage)</summary>
        public bool CaptureFixable => Paths.SunshineCanUseKms(Files?.Exe);

        /// <summary>Linux: restarts the stream server with a fresh log (after the player allowed screen sharing, say)</summary>
        int restartAfterStream;

        /// <summary>
        /// Linux, an older Sunshine capturing through the desktop's screen sharing: start Sunshine fresh after each stream. In Sunshine
        /// 2026.914 on the Steam Deck the first stream after a start works, and the next one never gets the screen: Sunshine
        /// hangs, then quits ("Hang detected! Session failed to terminate", reported 2026-12-09 three times), and the handheld
        /// says it got no video or couldn't start the game. A few seconds after the stream, unless another one started.
        /// </summary>
        void RestartSunshineAfterStream()
        {
            // the fixed Sunshine build doesn't need it (see SunshineNeedsUpdate)
            if (!OperatingSystem.IsLinux() || !Files.UsesPortal || disposed || !SunshineNeedsUpdate) return;
            int mine = Interlocked.Increment(ref restartAfterStream);
            Task.Run(async () =>
            {
                await Task.Delay(3000).ConfigureAwait(false);
                if (mine != Volatile.Read(ref restartAfterStream) || Game.Streaming || disposed) return;
                Log.I("sunshine: starting fresh for the next stream (its screen capture works once per start here)");
                Sunshine.Stop();
                Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
                Sunshine.MarkHealthy();
                Sunshine.Start();
                Raise();
            });
        }

        public void RestartSunshine()
        {
            Sunshine.Stop();
            try { File.Delete(Files.LogFile); } catch (Exception) { }
            Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
            Sunshine.MarkHealthy();
            Sunshine.Start();
            Raise();
        }

        /// <summary>
        /// The ports the handheld connects to: the DS-XIV link (TCP) and discovery (UDP), the XIV Duo plugin, and the stream
        /// server's (Moonlight's) TCP and UDP ports around its base port.
        /// </summary>
        public IEnumerable<string> FirewallPorts()
        {
            int b = SunshinePort;
            yield return BridgeServer.Port + "/tcp";
            yield return DiscoveryResponder.Port + "/udp";
            yield return Settings.CompanionPort + "/tcp";
            yield return (b - 5) + "-" + (b + 1) + "/tcp";
            yield return (b + 21) + "/tcp";
            yield return (b + 9) + "-" + (b + 13) + "/udp";
        }

        List<string> firewallClosed;
        DateTime firewallCheckedUtc;
        int firewallChecking;

        /// <summary>
        /// Linux: the ports the firewall still blocks (empty: none; null: no firewall found that blocks them), checked in the
        /// background at most every 20 seconds.
        /// </summary>
        public List<string> FirewallClosed
        {
            get
            {
                if (OperatingSystem.IsLinux() && DateTime.UtcNow - firewallCheckedUtc > TimeSpan.FromSeconds(20)
                    && Interlocked.Exchange(ref firewallChecking, 1) == 0)
                {
                    firewallCheckedUtc = DateTime.UtcNow;
                    Task.Run(() =>
                    {
                        try
                        {
                            var closed = Platform.FirewallClosedPorts(FirewallPorts().ToList());
                            bool changed = (closed == null) != (firewallClosed == null) || (closed != null && closed.Count != firewallClosed.Count);
                            firewallClosed = closed;
                            if (changed) Raise();
                        }
                        finally { firewallChecking = 0; }
                    });
                }
                return firewallClosed;
            }
        }

        /// <summary>Linux: lets the handheld through the firewall (asks for the password once).</summary>
        public async Task<string> FixFirewall()
        {
            var err = await Platform.RunAsAdmin(Platform.FirewallFixScript(FirewallPorts())).ConfigureAwait(false);
            firewallCheckedUtc = DateTime.MinValue;
            if (err == null) Log.I("opened DS-XIV's ports in the firewall");
            Raise();
            return err;
        }

        /// <summary>Linux: downloads and installs Sunshine (see SunshineInstall), then runs it. Returns an error or null.</summary>
        public async Task<string> InstallSunshine(IProgress<string> say)
        {
            try
            {
                var exe = await SunshineInstall.Run(say).ConfigureAwait(false);
                say.Report("Starting Sunshine...");
                await Task.Run(() => UseSunshine(exe)).ConfigureAwait(false);
                return null;
            }
            catch (Exception e)
            {
                Log.W("sunshine install: " + e);
                return e.Message;
            }
        }

        /// <summary>Linux: runs another Sunshine (one found or picked in Settings) from now on, without restarting the app.</summary>
        public void UseSunshine(string exe)
        {
            Settings.SunshinePath = exe ?? "";
            Settings.Save();
            Log.I("stream server: " + (exe == null ? "none" : Paths.SunshineLabel(exe)));
            Sunshine.Stop();
            Files.Exe = exe;
            sunshineVersion = null;
            Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
            if (Sunshine.Available)
            {
                try { File.Delete(Files.LogFile); } catch (Exception) { }
                if (!Sunshine.SetCredentials(Settings.SunshineUser, Crypto.Unprotect(Settings.SunshinePassProtected)))
                    Log.W("sunshine: couldn't set its login");
                Sunshine.MarkHealthy();
            }
            Sunshine.Start();
            Raise();
        }

        /// <summary>Linux: gives Sunshine's program the capture permission, then restarts it.</summary>
        public async Task<string> FixCapture()
        {
            var exe = Files?.Exe;
            if (exe == null) return "Sunshine isn't installed.";
            if (!CaptureFixable)
            {
                await Task.Run(RestartSunshine).ConfigureAwait(false);
                return null;
            }
            string real;
            try { real = new FileInfo(exe).ResolveLinkTarget(true)?.FullName ?? exe; } catch (Exception) { real = exe; }
            var err = await Platform.RunAsAdmin("setcap cap_sys_admin+p '" + real.Replace("'", "'\\''") + "'").ConfigureAwait(false);
            if (err == null)
            {
                Log.I("gave the stream server the screen capture permission");
                Sunshine.Stop();
                try { File.Delete(Files.LogFile); } catch (Exception) { }
                Sunshine.MarkHealthy();
                Sunshine.Start();
            }
            return err;
        }

        /// <summary>whether the XIV Duo plugin (the companion screen) is set up here</summary>
        public XivDuo.Result CompanionStatus() => XivDuo.Check(Settings.CompanionPort, Settings.LaunchMethod, Game.Running);

        Dictionary<string, object> Info()
        {
            return new Dictionary<string, object>
            {
                ["ok"] = true,
                ["app"] = "dsxiv-desktop",
                ["version"] = Version,
                ["pcName"] = Environment.MachineName,
                // the handheld's codec when its setting is Auto
                ["video"] = new Dictionary<string, object> { ["preferH264"] = SunshineFiles.PreferH264 },
                ["sunshine"] = new Dictionary<string, object>
                {
                    ["port"] = SunshinePort,
                    ["running"] = Sunshine != null && Sunshine.Running,
                    ["appName"] = SunshineFiles.GameAppName,
                },
                ["addresses"] = new Dictionary<string, object>
                {
                    ["lan"] = NetInfo.LanAddresses().ToArray(),
                    // the embedded tunnel's address first; a Tailscale app on the PC otherwise
                    ["tailscale"] = Tunnel.Running ? Tunnel.Ip : NetInfo.TailscaleAddress(),
                    ["public"] = Settings.AwayFromHome ? Upnp.PublicAddress : null,
                },
                ["ports"] = new Dictionary<string, object>
                {
                    ["bridge"] = BridgeServer.Port,
                    ["companion"] = Settings.CompanionPort,
                },
                ["game"] = new Dictionary<string, object> { ["running"] = Game.Running },
                ["tunnel"] = new Dictionary<string, object>
                {
                    ["enabled"] = Settings.PlayAnywhere,
                    ["state"] = Tunnel.State,
                    ["ip"] = Tunnel.Ip,
                    ["name"] = Tunnel.Name,
                    ["account"] = Tunnel.Account,
                },
                ["padDriver"] = PadDriver,
                ["companion"] = XivDuo.Json(CompanionStatus()),
                ["away"] = new Dictionary<string, object>
                {
                    ["enabled"] = Settings.AwayFromHome,
                    ["status"] = Settings.AwayFromHome ? Upnp.Status : "off",
                },
            };
        }

        async Task<BridgeResponse> Handle(BridgeRequest req)
        {
            switch (req.Path)
            {
                case "/api/hello":
                    return BridgeResponse.Ok(new Dictionary<string, object>
                    {
                        ["ok"] = true,
                        ["app"] = "dsxiv-desktop",
                        ["version"] = Version,
                        ["pcName"] = Environment.MachineName,
                        ["paired"] = Settings.IsDeviceToken(req.Header("X-DSXIV-Token")),
                    });

                case "/api/event":
                    // from this PC only: Sunshine's app commands and a second copy of the app
                    // (not through the tunnel: those come from 127.0.0.2)
                    if (!IPAddress.IsLoopback(req.Remote) || req.Remote.ToString() == Tunnel.Source) return BridgeResponse.Error(403, "this PC only");
                    return BridgeResponse.Ok(OnEvent(req.JsonBody.Str("event")));

                case "/api/pair":
                    return Pair(req);
            }

            if (!Settings.IsDeviceToken(req.Header("X-DSXIV-Token")))
            {
                NoteUnpairedDevice(req);
                return BridgeResponse.Error(401, "This device isn't paired with DS-XIV Desktop (or was forgotten). Pair again with the code.");
            }
            Settings.Seen(req.Header("X-DSXIV-Token"));

            var body = req.JsonBody;
            switch (req.Path)
            {
                case "/api/info":
                    return BridgeResponse.Ok(Info());

                case "/api/unpair":
                {
                    // the app unpaired this PC (or removed it): forget the device here and in Sunshine
                    var d = Settings.DeviceFor(req.Header("X-DSXIV-Token"));
                    if (d != null)
                    {
                        Log.I(d.Name + " unpaired itself");
                        await ForgetDevice(d).ConfigureAwait(false);
                    }
                    return BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true });
                }

                case "/api/moonlight-pin":
                {
                    var pin = body.Str("pin") ?? "";
                    var name = body.Str("name") ?? "DS-XIV";
                    if (Sunshine == null || !Sunshine.Running) return BridgeResponse.Error(503, "DS-XIV's Sunshine isn't running on the PC.");
                    using (var api = new SunshineApi(SunshinePort, Settings.SunshineUser, Crypto.Unprotect(Settings.SunshinePassProtected)))
                    {
                        bool ok = await api.SubmitPin(pin, name).ConfigureAwait(false);
                        Log.I("pairing PIN for " + name + ": " + (ok ? "accepted" : "not accepted"));
                        return ok ? BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true })
                                  : BridgeResponse.Error(409, "Sunshine didn't accept the pairing.");
                    }
                }

                case "/api/status":
                {
                    // polled by the app while a stream starts: is XIVLauncher asking for the one-time password?
                    var otp = Game.OtpServerEnabled();
                    return BridgeResponse.Ok(new Dictionary<string, object>
                    {
                        ["ok"] = true,
                        ["gameRunning"] = Game.Running,
                        ["otpWaiting"] = Game.OtpWaiting(),
                        ["otpServer"] = otp.HasValue ? (object)otp.Value : null,
                        ["status"] = Game.Status,
                        ["monitorHint"] = MonitorHint(),
                        ["gameDisplay"] = GameDisplayId(),
                        ["streamReady"] = StreamReady(),
                        ["companion"] = XivDuo.Json(CompanionStatus()),
                    });
                }

                case "/api/displays":
                    return BridgeResponse.Ok(DisplaysInfo());

                case "/api/display":
                {
                    // the app picked a monitor: restart the stream server with it, and answer once it takes connections again
                    var id = body.Str("id") ?? "";
                    bool changed = await SwitchDisplay(id).ConfigureAwait(false);
                    var info = DisplaysInfo();
                    info["changed"] = changed;
                    return BridgeResponse.Ok(info);
                }

                case "/api/otp":
                {
                    var err = await Game.SendOtp(body.Str("otp")).ConfigureAwait(false);
                    return err == null ? BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true }) : BridgeResponse.Error(409, err);
                }

                case "/api/session":
                {
                    // from the DS-XIV app: "start" when the stream connects (with "launch" for the FFXIV app),
                    // "beat" every minute while it streams, "end" when it stops
                    var state = body.Str("state");
                    var reply = new Dictionary<string, object> { ["ok"] = true };
                    if (state == "start" || state == "beat")
                    {
                        Game.StreamStarted(heartbeat: state == "beat");
                        if (state == "start" && body.Bool("launch")) reply["result"] = Game.Launch();
                    }
                    else Game.StreamEnded();
                    return BridgeResponse.Ok(reply);
                }

                case "/api/tunnel":
                {
                    // the app's "Play anywhere" setup: turn it on here, and report where it is
                    if (body.Bool("enable") && !Settings.PlayAnywhere) SetPlayAnywhere(true);
                    return BridgeResponse.Ok(new Dictionary<string, object>
                    {
                        ["ok"] = true,
                        ["enabled"] = Settings.PlayAnywhere,
                        ["available"] = Tunnel.Available,
                        ["state"] = Tunnel.State,
                        ["ip"] = Tunnel.Ip,
                        ["account"] = Tunnel.Account,
                        ["authURL"] = Tunnel.AuthUrl,
                    });
                }

                case "/api/open-signin":
                {
                    // the handheld's Tailscale sign-in, opened on the PC (easier than signing in on a handheld): only
                    // Tailscale's own sign-in pages, only from the home network
                    var url = body.Str("url") ?? "";
                    if (!NetInfo.IsPrivate(req.Remote)) return BridgeResponse.Error(403, "Only from the home network.");
                    if (!url.StartsWith("https://login.tailscale.com/", StringComparison.Ordinal) || url.Any(char.IsWhiteSpace))
                        return BridgeResponse.Error(400, "Not a Tailscale sign-in page.");
                    try { System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(url) { UseShellExecute = true }); }
                    catch (Exception e) { return BridgeResponse.Error(500, "Couldn't open the browser: " + e.Message); }
                    Log.I("opened the handheld's Tailscale sign-in");
                    try { ShowRequested?.Invoke(); } catch (Exception) { }
                    return BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true });
                }

                case "/api/launch":
                    return BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true, ["result"] = Game.Launch() });

                case "/api/close-game":
                {
                    var err = await Task.Run(() => Game.CloseNow()).ConfigureAwait(false);
                    return err == null ? BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true }) : BridgeResponse.Error(409, err);
                }
            }
            return BridgeResponse.Error(404, "not found");
        }

        Dictionary<string, object> OnEvent(string ev)
        {
            Log.I("event: " + ev);
            switch (ev)
            {
                case "launch": return new Dictionary<string, object> { ["ok"] = true, ["result"] = Game.Launch() };
                case "stream-start": Game.StreamStarted(); break;
                case "stream-stop": Game.StreamEnded(); break;
                case "show": try { ShowRequested?.Invoke(); } catch (Exception) { } break;
            }
            return new Dictionary<string, object> { ["ok"] = true };
        }

        string unpairedName;
        DateTime unpairedUtc;

        /// <summary>
        /// A device that isn't paired here (or was forgotten, or paired with another PC since) asked for something: it streams
        /// (that's Sunshine's own pairing) but can't start FFXIV or use the companion. Home says so for a while (reported
        /// 2026-12-10: the phone's pairing had been replaced by the Steam Deck's, and FFXIV silently didn't start).
        /// </summary>
        void NoteUnpairedDevice(BridgeRequest req)
        {
            var name = (req.Header("X-DSXIV-Device") ?? "").Trim();
            if (name.Length == 0 || name.Length > 60) name = "A device";
            bool log = name != unpairedName || DateTime.UtcNow - unpairedUtc > TimeSpan.FromMinutes(5);
            unpairedName = name;
            unpairedUtc = DateTime.UtcNow;
            if (log) Log.W(name + " (" + req.Remote + ") isn't paired here, refused " + req.Path);
            Raise();
        }

        /// <summary>for Home: a device that recently tried to connect without being paired here, or null</summary>
        public string UnpairedDeviceHint()
        {
            if (unpairedName == null || DateTime.UtcNow - unpairedUtc > TimeSpan.FromMinutes(20)) return null;
            return unpairedName + " tried to connect, but it isn't paired with this PC (it may have paired with another PC since), "
                + "so it can't start FFXIV here. On it: Settings → DS-XIV Desktop → Pair, and type the code shown here.";
        }

        /// <summary>forgets one paired device: its DS-XIV pairing and its Sunshine pairing (by its name)</summary>
        public async Task ForgetDevice(PairedDevice d)
        {
            if (d == null) return;
            Settings.ForgetDevice(d);
            Raise();
            if (Sunshine == null || !Sunshine.Running) return;
            try
            {
                using (var api = new SunshineApi(SunshinePort, Settings.SunshineUser, Crypto.Unprotect(Settings.SunshinePassProtected)))
                    await api.Unpair(d.Name).ConfigureAwait(false);
            }
            catch (Exception e) { Log.W("sunshine unpair " + d.Name + ": " + e.Message); }
        }

        /// <summary>forgets every paired device, here and in Sunshine</summary>
        public async Task ForgetAllDevices()
        {
            Settings.ForgetDevices();
            Log.I("forgot all paired devices");
            Raise();
            if (Sunshine == null || !Sunshine.Running) return;
            try
            {
                using (var api = new SunshineApi(SunshinePort, Settings.SunshineUser, Crypto.Unprotect(Settings.SunshinePassProtected)))
                    if (await api.UnpairAll().ConfigureAwait(false)) Log.I("sunshine: forgot all its paired devices");
            }
            catch (Exception e) { Log.W("sunshine unpair-all: " + e.Message); }
        }

        BridgeResponse Pair(BridgeRequest req)
        {
            // pairing happens at home: never from an address on the internet
            if (!NetInfo.IsPrivate(req.Remote)) return BridgeResponse.Error(403, "Pair on the same network as the PC.");
            var body = req.JsonBody;
            var code = new string((body.Str("code") ?? "").Where(char.IsDigit).ToArray());
            if (code.Length != 6 || !Crypto.Same(code, PairCode) || DateTime.UtcNow > codeExpiresUtc)
            {
                if (++codeFailures >= 5) NewCode(); // no guessing: a few wrong tries and the code changes
                return BridgeResponse.Error(403, "That code isn't right (or it expired). Check the code DS-XIV Desktop shows.");
            }
            var token = Crypto.RandomHex(32);
            var name = body.Str("name") ?? "Device";
            Settings.AddDevice(name, token);
            unpairedName = null;
            Log.I("paired with " + name + " (" + req.Remote + ")");
            NewCode(); // single use
            var info = Info();
            info["token"] = token;
            return BridgeResponse.Ok(info);
        }

        /// <summary>the monitors Sunshine found when it last started (empty until it has)</summary>
        public List<StreamDisplay> StreamDisplays()
        {
            // Sunshine lists the monitors some seconds after it starts: until then, the list from before (after a restart, the
            // app showed only the main monitor; reported 2026-12-10)
            var list = Displays.FromSunshineLog(Files.LogFile);
            if (list.Count > 0) lastDisplays = list;
            return list.Count > 0 ? list : lastDisplays;
        }

        List<StreamDisplay> lastDisplays = new List<StreamDisplay>();

        /// <summary>The monitors for the app's picker: id, name, friendly, primary, game (FFXIV is on it), and which one is streamed.</summary>
        Dictionary<string, object> DisplaysInfo()
        {
            var gameOn = Displays.GameMonitor();
            var saved = Settings.StreamDisplay ?? "";
            var list = StreamDisplays().Where(d => d.Active).ToList();
            var shown = list.FirstOrDefault(d => saved != "" ? string.Equals(d.DeviceId, saved, StringComparison.OrdinalIgnoreCase) : d.Primary);
            return new Dictionary<string, object>
            {
                ["ok"] = true,
                ["selected"] = saved,
                ["streamed"] = shown?.DeviceId ?? "",
                ["displays"] = list.Select(d => (object)new Dictionary<string, object>
                {
                    ["id"] = d.DeviceId,
                    ["name"] = d.ShortName,
                    ["friendly"] = d.Friendly ?? "",
                    ["primary"] = d.Primary,
                    ["game"] = string.Equals(d.DisplayName, gameOn, StringComparison.OrdinalIgnoreCase),
                }).ToArray(),
            };
        }

        readonly SemaphoreSlim displaySwitch = new SemaphoreSlim(1, 1);

        /// <summary>
        /// Streams another monitor ("" = Windows' main one). Sunshine only reads it at start, so it restarts (which ends a
        /// stream in progress). Returns once Sunshine takes connections again (at most ~25 s); false if nothing changed.
        /// </summary>
        public async Task<bool> SwitchDisplay(string id)
        {
            id = id ?? "";
            await displaySwitch.WaitAsync().ConfigureAwait(false);
            try
            {
                if (string.Equals(id, Settings.StreamDisplay ?? "", StringComparison.OrdinalIgnoreCase)) return false;
                Settings.StreamDisplay = id;
                Log.I("stream monitor (from the app): " + (id == "" ? "main" : id));
                Settings.Save();

                // Restarting Sunshine under a stream that is still closing can hang the app's side of it
                // (2026-12-08): wait (a little) for the app to say the stream ended, then a moment for Sunshine to let go.
                var endBy = DateTime.UtcNow.AddSeconds(8);
                while (Game.Streaming && DateTime.UtcNow < endBy) await Task.Delay(250).ConfigureAwait(false);
                await Task.Delay(1000).ConfigureAwait(false);

                var t0 = DateTime.UtcNow;
                Sunshine.Stop();
                Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
                // a fresh log, so "ready" below is this start's and the monitor list is the new one
                try { File.Delete(Files.LogFile); } catch (Exception e) { Log.W("sunshine log: " + e.Message); }
                // the new Sunshine can't open its ports while the old one's are still closing: wait for them
                var freeBy = DateTime.UtcNow.AddSeconds(15);
                while (PortOpen(SunshinePort) && DateTime.UtcNow < freeBy) await Task.Delay(250).ConfigureAwait(false);
                Sunshine.MarkHealthy();
                Sunshine.Start();
                Raise();
                bool ready = await WaitForSunshineReady(TimeSpan.FromSeconds(75)).ConfigureAwait(false);
                if (ready) Sunshine.MarkHealthy();
                Log.I("stream server " + (ready ? "ready" : "NOT ready") + " " + (int)(DateTime.UtcNow - t0).TotalSeconds
                      + " s after the monitor switch started");
                Raise();
                return true;
            }
            finally { displaySwitch.Release(); }
        }

        /// <summary>Sunshine runs and takes connections (for the app's "reconnecting" screen)</summary>
        bool StreamReady() => Sunshine != null && Sunshine.Running && PortOpen(SunshinePort) && SunshineLogSaysReady();

        bool SunshineLogSaysReady()
        {
            try
            {
                using (var fs = new FileStream(Files.LogFile, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                using (var r = new StreamReader(fs))
                {
                    var log = r.ReadToEnd();
                    return log.Contains("Configuration UI available") || log.Contains("Registered Sunshine mDNS");
                }
            }
            catch (Exception) { return false; }
        }

        /// <summary>Sunshine is up when its log says its servers started (the way DS Forever Desktop checks) and its port answers.</summary>
        async Task<bool> WaitForSunshineReady(TimeSpan max)
        {
            var until = DateTime.UtcNow + max;
            while (DateTime.UtcNow < until)
            {
                await Task.Delay(500).ConfigureAwait(false);
                if (PortOpen(SunshinePort) && SunshineLogSaysReady()) return true;
            }
            return PortOpen(SunshinePort);
        }

        static bool PortOpen(int port)
        {
            try
            {
                using (var c = new System.Net.Sockets.TcpClient())
                {
                    var t = c.ConnectAsync("127.0.0.1", port);
                    return t.Wait(400) && c.Connected;
                }
            }
            catch (Exception) { return false; }
        }

        /// <summary>the id of the monitor FFXIV's window is on, or null</summary>
        string GameDisplayId()
        {
            var gameOn = Displays.GameMonitor();
            if (gameOn == null) return null;
            return StreamDisplays().FirstOrDefault(d => d.Active && string.Equals(d.DisplayName, gameOn, StringComparison.OrdinalIgnoreCase))?.DeviceId;
        }

        /// <summary>If FFXIV's window is on a different monitor than the stream shows, what to do about it; otherwise null.</summary>
        public string MonitorHint()
        {
            var gameOn = Displays.GameMonitor();
            if (gameOn == null) return null;
            var list = StreamDisplays().Where(d => d.Active).ToList();
            var saved = Settings.StreamDisplay ?? "";
            var shown = list.FirstOrDefault(d => saved != "" ? string.Equals(d.DeviceId, saved, StringComparison.OrdinalIgnoreCase) : d.Primary);
            var game = list.FirstOrDefault(d => string.Equals(d.DisplayName, gameOn, StringComparison.OrdinalIgnoreCase));
            if (shown == null || game == null || game.DeviceId == shown.DeviceId) return null;
            return "FFXIV is on " + game.ShortName + ", but the stream shows " + shown.ShortName + ".";
        }

        /// <summary>Asks GitHub for a newer release (in the background). Raises Changed when done, and UpdateFound for a new one.</summary>
        public void CheckForUpdates()
        {
            if (System.Threading.Interlocked.Exchange(ref updateChecking, 1) == 1) return;
            UpdateStatus = "checking...";
            Raise();
            System.Threading.Tasks.Task.Run(async () =>
            {
                try
                {
                    var u = await Updater.CheckAsync().ConfigureAwait(false);
                    bool fresh = u != null && (Update == null || Update.Version != u.Version);
                    Update = u;
                    UpdateStatus = u == null ? "up to date (checked " + DateTime.Now.ToString("t") + ")" : "version " + u.Version + " is available";
                    if (fresh) { Log.I("update available: " + u.Version); try { UpdateFound?.Invoke(u); } catch (Exception) { } }
                }
                catch (Exception e)
                {
                    UpdateStatus = "couldn't check (" + e.Message + ")";
                    Log.W("update check: " + e.Message);
                }
                finally
                {
                    System.Threading.Interlocked.Exchange(ref updateChecking, 0);
                    Raise();
                }
            });
        }

        /// <summary>a check found a newer release (raised on a background thread)</summary>
        public event Action<UpdateInfo> UpdateFound;

        bool disposed;

        public void Dispose()
        {
            if (disposed) return;
            disposed = true;
            updateTimer?.Dispose();
            upnpTimer?.Dispose();
            peerTimer?.Dispose();
            tick?.Dispose();
            bridge?.Dispose();
            discovery?.Dispose();
            Sunshine?.Dispose();
            Tunnel.Dispose();
        }
    }
}
