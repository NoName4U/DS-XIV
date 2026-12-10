using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>Starts and stops FFXIV, and passes one-time passwords to XIVLauncher.</summary>
    public sealed class Game
    {
        /// <summary>the game's own process, whichever launcher started it</summary>
        public const string ProcessName = "ffxiv_dx11";

        /// <summary>FFXIV's processes. On Linux it runs under Wine or Proton, where its process is "ffxiv_dx11.exe".</summary>
        public static Process[] Processes()
        {
            var ps = Process.GetProcessesByName(ProcessName);
            if (OperatingSystem.IsWindows()) return ps;
            return ps.Concat(Process.GetProcessesByName(ProcessName + ".exe")).ToArray();
        }
        /// <summary>XIVLauncher's "XL Authenticator app/OTP macro support" listens here, on this PC only</summary>
        const string OtpUrl = "http://127.0.0.1:4646/ffxivlauncher/";

        readonly Func<Settings> settings;
        readonly object gate = new object();
        Timer closeTimer;
        DateTime lastLaunch = DateTime.MinValue;
        bool streaming;
        /// <summary>the last word from the app while streaming; heartbeats only count once the app has sent one</summary>
        DateTime lastBeatUtc;
        bool beats;
        /// <summary>no heartbeat for this long = the stream ended without saying so (lost connection, phone off)</summary>
        static readonly TimeSpan BeatTimeout = TimeSpan.FromMinutes(3);

        public event Action Changed;

        /// <summary>a stream is on (the app said it started and hasn't said it ended)</summary>
        public bool Streaming { get { lock (gate) return streaming; } }
        public string Status { get; private set; } = "";

        public Game(Func<Settings> settings) { this.settings = settings; }

        public static bool Running
        {
            get
            {
                try
                {
                    var ps = Processes();
                    foreach (var p in ps) p.Dispose();
                    return ps.Length > 0;
                }
                catch (Exception) { return false; }
            }
        }

        void Say(string s)
        {
            Status = s;
            Log.I("game: " + s);
            try { Changed?.Invoke(); } catch (Exception) { }
        }

        /// <summary>Starts FFXIV the player's way, unless it already runs (or was just started and is still loading).</summary>
        public string Launch()
        {
            var s = settings();
            if (Running) { Say("already running"); return "already running"; }
            lock (gate)
            {
                if ((DateTime.UtcNow - lastLaunch).TotalSeconds < 90)
                {
                    return "starting";
                }
                lastLaunch = DateTime.UtcNow;
            }
            try
            {
                switch (s.LaunchMethod)
                {
                    case Settings.LaunchNone:
                        Say("not started (launch method: none)");
                        return "off";
                    case Settings.LaunchXivLauncher:
                        return StartExe(s.XivLauncherPath, "XIVLauncher");
                    case Settings.LaunchOfficial:
                        return StartExe(s.OfficialLauncherPath, "the official launcher");
                    case Settings.LaunchSteamTrial:
                        Platform.Open(Settings.SteamTrialUri);
                        Say("started through Steam (Free Trial)");
                        return "started";
                    default:
                        Platform.Open(Settings.SteamUri);
                        Say("started through Steam");
                        return "started";
                }
            }
            catch (Exception e)
            {
                lock (gate) lastLaunch = DateTime.MinValue;
                Say("couldn't start: " + e.Message);
                return "error: " + e.Message;
            }
        }

        string StartExe(string path, string what)
        {
            // Linux: XIVLauncher's Flatpak
            if (path != null && path.StartsWith(Settings.FlatpakPrefix, StringComparison.Ordinal))
            {
                var flatpak = Platform.FindOnPath("flatpak");
                if (flatpak == null)
                {
                    lock (gate) lastLaunch = DateTime.MinValue;
                    Say("Flatpak isn't installed, so XIVLauncher's Flatpak can't start");
                    return "error: flatpak not found";
                }
                var psi = new ProcessStartInfo(flatpak) { UseShellExecute = false };
                psi.ArgumentList.Add("run");
                psi.ArgumentList.Add(path.Substring(Settings.FlatpakPrefix.Length));
                Process.Start(psi)?.Dispose();
                Say("started with " + what);
                return "started";
            }
            if (string.IsNullOrWhiteSpace(path) || !File.Exists(path))
            {
                lock (gate) lastLaunch = DateTime.MinValue;
                Say(what + " not found at " + path);
                return "error: " + what + " not found";
            }
            Process.Start(new ProcessStartInfo(path) { UseShellExecute = OperatingSystem.IsWindows(), WorkingDirectory = Path.GetDirectoryName(path) })?.Dispose();
            Say("started with " + what);
            return "started";
        }

        /// <summary>Asks FFXIV to close (like the window's X), then ends it if it hasn't closed after 15 seconds.</summary>
        /// <summary>Closes FFXIV in the background (the PC window's button, the tray, and the timer after a stream).</summary>
        public void Close() => Task.Run(() => CloseNow());

        /// <summary>
        /// Closes FFXIV and says how it went (null = closed or wasn't running).
        /// Asking the window to close makes FFXIV show its own "exit the game?" question, which nobody at the PC answers
        /// (reported 2026-12-08), so after a few seconds the game is ended outright, the same as an exit from that question.
        /// </summary>
        public string CloseNow()
        {
            string error = null;
            try
            {
                var procs = Processes();
                if (procs.Length == 0) { Say("not running"); return null; }
                foreach (var p in procs)
                {
                    using (p)
                    {
                        Platform.AskToClose(p);
                        if (p.WaitForExit(4000)) continue;
                        try
                        {
                            p.Kill();
                            p.WaitForExit(5000);
                        }
                        catch (System.ComponentModel.Win32Exception e) when (e.NativeErrorCode == 5)
                        {
                            // access denied: FFXIV runs as administrator and DS-XIV Desktop doesn't
                            error = "FFXIV runs as administrator, so DS-XIV Desktop can't close it. Stop running XIVLauncher "
                                  + "(or Steam) as administrator, or run DS-XIV Desktop as administrator too.";
                        }
                        catch (Exception e) { error = "couldn't close FFXIV: " + e.Message; }
                    }
                }
            }
            catch (Exception e) { error = "couldn't close FFXIV: " + e.Message; }
            Say(error ?? "closed");
            if (error != null) Log.W("close: " + error);
            return error;
        }

        // ---- streams: close the game a while after the last one ends ----

        DateTime streamEndedUtc;

        public void StreamStarted(bool heartbeat = false)
        {
            lock (gate)
            {
                lastBeatUtc = DateTime.UtcNow;
                if (heartbeat) beats = true;
                else if (!streaming) beats = false;
                if (streaming && closeTimer == null) return; // nothing new
                streaming = true;
                closeTimer?.Dispose();
                closeTimer = null;
            }
            Say("streaming");
        }

        /// <summary>Called every few seconds: ends a stream whose heartbeats stopped.</summary>
        public void CheckHeartbeat()
        {
            bool lost;
            lock (gate) lost = streaming && beats && DateTime.UtcNow - lastBeatUtc > BeatTimeout;
            if (lost)
            {
                Log.I("no word from the app for " + BeatTimeout.TotalMinutes + " min: treating the stream as ended");
                StreamEnded();
            }
        }

        public void StreamEnded()
        {
            int minutes = settings().CloseAfterMinutes;
            lock (gate)
            {
                // Sunshine and the handheld both report the end; the first one starts the countdown
                if (!streaming && closeTimer != null) return;
                streaming = false;
                streamEndedUtc = DateTime.UtcNow;
                closeTimer?.Dispose();
                closeTimer = null;
                if (minutes > 0)
                    closeTimer = new Timer(_ => CloseIfIdle(), null, TimeSpan.FromMinutes(minutes), Timeout.InfiniteTimeSpan);
            }
            Say(minutes > 0 ? "stream ended; FFXIV closes in " + minutes + " min unless a stream starts again" : "stream ended");
            Ended?.Invoke();
        }

        /// <summary>a stream ended (may be raised twice for one stream: the handheld and Sunshine both report it)</summary>
        public event Action Ended;

        void CloseIfIdle()
        {
            lock (gate)
            {
                if (streaming) return;
            }
            if (!Running) return;
            // someone is playing at the PC itself: leave the game alone
            if (Platform.LastInputUtc() > streamEndedUtc.AddSeconds(5))
            {
                Say("stream ended, but the PC is in use: FFXIV stays open");
                return;
            }
            Say("closing FFXIV (no stream since " + settings().CloseAfterMinutes + " min)");
            Close();
        }

        // ---- one-time password ----

        /// <summary>
        /// XIVLauncher is asking for the one-time password right now: its OTP listener (port 4646) only runs while its
        /// one-time password window is open, and only if "Enable XL Authenticator app/OTP macro support" is on.
        /// Only connects; nothing is sent.
        /// </summary>
        public static bool OtpWaiting()
        {
            try
            {
                using (var c = new System.Net.Sockets.TcpClient())
                {
                    var t = c.ConnectAsync("127.0.0.1", 4646);
                    return t.Wait(300) && c.Connected;
                }
            }
            catch (Exception) { return false; }
        }

        /// <summary>XIVLauncher's "Enable XL Authenticator app/OTP macro support": true, false, or null if XIVLauncher's settings weren't found</summary>
        public static bool? OtpServerEnabled()
        {
            if (!OperatingSystem.IsWindows()) return LinuxOtpServerEnabled();
            try
            {
                var f = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "XIVLauncher", "launcherConfigV3.json");
                if (!System.IO.File.Exists(f)) return null;
                var m = System.Text.RegularExpressions.Regex.Match(System.IO.File.ReadAllText(f),
                    "\"OtpServerEnabled\"\\s*:\\s*\"?(true|false)", System.Text.RegularExpressions.RegexOptions.IgnoreCase);
                return m.Success ? (bool?)string.Equals(m.Groups[1].Value, "true", StringComparison.OrdinalIgnoreCase) : null;
            }
            catch (Exception) { return null; }
        }

        /// <summary>XIVLauncher.Core (Linux) keeps the same setting as IsOtpServer in launcher.ini (native or Flatpak install)</summary>
        static bool? LinuxOtpServerEnabled()
        {
            var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            foreach (var f in new[]
            {
                Path.Combine(home, ".xlcore", "launcher.ini"),
                Path.Combine(home, ".var", "app", "dev.goats.xivlauncher", "data", "xlcore", "launcher.ini"),
            })
            {
                try
                {
                    if (!File.Exists(f)) continue;
                    var m = System.Text.RegularExpressions.Regex.Match(File.ReadAllText(f), @"^\s*IsOtpServer\s*=\s*(true|false)",
                        System.Text.RegularExpressions.RegexOptions.IgnoreCase | System.Text.RegularExpressions.RegexOptions.Multiline);
                    if (m.Success) return string.Equals(m.Groups[1].Value, "true", StringComparison.OrdinalIgnoreCase);
                    return false; // XIVLauncher.Core writes it once it's been turned on
                }
                catch (Exception) { }
            }
            return null;
        }

        public async Task<string> SendOtp(string otp)
        {
            otp = new string((otp ?? "").Where(char.IsDigit).ToArray());
            if (otp.Length != 6) return "The one-time password is 6 digits.";
            try
            {
                using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(5) })
                using (var r = await http.GetAsync(OtpUrl + otp).ConfigureAwait(false))
                {
                    if (r.IsSuccessStatusCode) { Say("one-time password sent to XIVLauncher"); return null; }
                    return "XIVLauncher answered " + (int)r.StatusCode + ".";
                }
            }
            catch (Exception)
            {
                return "XIVLauncher isn't waiting for a one-time password. In XIVLauncher's settings, turn on "
                     + "\"Enable XL Authenticator app/OTP macro support\", and send it while XIVLauncher asks for it.";
            }
        }
    }
}
