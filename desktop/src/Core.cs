using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Win32;

namespace DsxivDesktop
{
    /// <summary>Everything DS-XIV Desktop does, without the window: the window only shows <see cref="Core"/>'s state.</summary>
    public sealed class Core : IDisposable
    {
        public static string Version => Assembly.GetExecutingAssembly().GetName().Version.ToString(3);

        public Settings Settings { get; private set; }
        public SunshineFiles Files { get; private set; }
        public SunshineHost Sunshine { get; private set; }
        public Game Game { get; private set; }
        public Upnp Upnp { get; } = new Upnp();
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
            Files = new SunshineFiles { ExeDir = Paths.SunshineDir() };
            Game = new Game(() => Settings);
            Game.Changed += Raise;

            StartSunshine();

            bridge = new BridgeServer(Handle);
            try { bridge.Start(); BridgeStatus = "listening on port " + BridgeServer.Port; }
            catch (Exception e) { BridgeStatus = "couldn't open port " + BridgeServer.Port + ": " + e.Message; Log.W("bridge: " + e.Message); }

            discovery = new DiscoveryResponder();
            discovery.Start();

            NewCode();
            Settings.ApplyStartWithWindows();
            upnpTimer = new Timer(_ => RefreshUpnp(), null, TimeSpan.FromSeconds(5), TimeSpan.FromMinutes(20));
            updateTimer = new Timer(_ => { if (Settings.CheckForUpdates) CheckForUpdates(); }, null, TimeSpan.FromSeconds(15), TimeSpan.FromHours(6));
            tick = new Timer(_ => Tick(), null, TimeSpan.FromSeconds(3), TimeSpan.FromSeconds(3));
        }

        void StartSunshine()
        {
            SunshinePort = PortPlanner.Pick(Settings.SunshinePort);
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

        /// <summary>Applies changed settings: rewrites Sunshine's config and restarts it if "away from home" changed.</summary>
        public void SettingsChanged(bool restartSunshine)
        {
            Settings.Save();
            Settings.ApplyStartWithWindows();
            if (restartSunshine)
            {
                Sunshine.Stop();
                Files.Write(SunshinePort, Settings.AwayFromHome, Settings.StreamDisplay);
                Sunshine.Start();
                if (Settings.AwayFromHome) RefreshUpnp();
                else _ = Upnp.Remove(UpnpPorts());
            }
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

        void RefreshUpnp()
        {
            if (!Settings.AwayFromHome) { Raise(); return; }
            Task.Run(async () =>
            {
                await Upnp.Refresh(UpnpPorts()).ConfigureAwait(false);
                Raise();
            });
        }

        /// <summary>"ok", "missing" or "unknown": Sunshine's virtual controller needs the ViGEmBus driver</summary>
        public static string PadDriver
        {
            get
            {
                try
                {
                    using (var k = Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Services\ViGEmBus"))
                        return k != null ? "ok" : "missing";
                }
                catch (Exception) { return "unknown"; }
            }
        }

        Dictionary<string, object> Info()
        {
            return new Dictionary<string, object>
            {
                ["ok"] = true,
                ["app"] = "dsxiv-desktop",
                ["version"] = Version,
                ["pcName"] = Environment.MachineName,
                ["sunshine"] = new Dictionary<string, object>
                {
                    ["port"] = SunshinePort,
                    ["running"] = Sunshine != null && Sunshine.Running,
                    ["appName"] = SunshineFiles.GameAppName,
                },
                ["addresses"] = new Dictionary<string, object>
                {
                    ["lan"] = NetInfo.LanAddresses().ToArray(),
                    ["tailscale"] = NetInfo.TailscaleAddress(),
                    ["public"] = Settings.AwayFromHome ? Upnp.PublicAddress : null,
                },
                ["ports"] = new Dictionary<string, object>
                {
                    ["bridge"] = BridgeServer.Port,
                    ["companion"] = Settings.CompanionPort,
                },
                ["game"] = new Dictionary<string, object> { ["running"] = Game.Running },
                ["padDriver"] = PadDriver,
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
                    if (!IPAddress.IsLoopback(req.Remote)) return BridgeResponse.Error(403, "this PC only");
                    return BridgeResponse.Ok(OnEvent(req.JsonBody.Str("event")));

                case "/api/pair":
                    return Pair(req);
            }

            if (!Settings.IsDeviceToken(req.Header("X-DSXIV-Token")))
                return BridgeResponse.Error(401, "This device isn't paired with DS-XIV Desktop (or was forgotten). Pair again with the code.");

            var body = req.JsonBody;
            switch (req.Path)
            {
                case "/api/info":
                    return BridgeResponse.Ok(Info());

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
                    });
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

                case "/api/launch":
                    return BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true, ["result"] = Game.Launch() });

                case "/api/close-game":
                    Game.Close();
                    return BridgeResponse.Ok(new Dictionary<string, object> { ["ok"] = true });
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
            Log.I("paired with " + name + " (" + req.Remote + ")");
            NewCode(); // single use
            var info = Info();
            info["token"] = token;
            return BridgeResponse.Ok(info);
        }

        /// <summary>the monitors Sunshine found when it last started (empty until it has)</summary>
        public List<StreamDisplay> StreamDisplays() => Displays.FromSunshineLog(Files.LogFile);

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
            return "FFXIV is on " + game.ShortName + ", but the stream shows " + shown.ShortName
                 + ". In DS-XIV Desktop on the PC, pick " + game.ShortName + " under \"Stream this monitor\".";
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

        public void Dispose()
        {
            updateTimer?.Dispose();
            upnpTimer?.Dispose();
            tick?.Dispose();
            bridge?.Dispose();
            discovery?.Dispose();
            Sunshine?.Dispose();
        }
    }
}
