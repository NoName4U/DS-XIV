using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading;

namespace DsxivDesktop
{
    /// <summary>another device on the player's tailnet</summary>
    public sealed class TunnelPeer
    {
        public string Name, Ip, Os;
        public bool Online, Direct;
    }

    /// <summary>
    /// "Play anywhere": runs dsxiv-net.exe (next to DSXIVDesktop.exe), an embedded Tailscale device that makes this PC's
    /// stream server, DS-XIV link and XIV Duo plugin reachable from the handheld on any network, without router settings or
    /// a separate VPN app. The player signs in once with a free Tailscale account. Connections through it reach the PC's
    /// services from 127.0.0.2 (<see cref="Source"/>), so the link can tell them from programs on the PC itself.
    /// </summary>
    public sealed class Tunnel : IDisposable
    {
        /// <summary>the local address tunnelled connections come from</summary>
        public const string Source = "127.0.0.2";

        readonly object gate = new object();
        Process proc;
        bool wanted;
        int crashes;
        DateTime startedUtc;
        Timer restartTimer;
        string args;

        /// <summary>Off, Starting, NeedsLogin, NeedsMachineAuth, Running, Stopped, Error, Missing</summary>
        public string State { get; private set; } = "Off";
        public string AuthUrl { get; private set; }
        public string Ip { get; private set; }
        public string Name { get; private set; }
        public string Account { get; private set; }
        public string Error { get; private set; }
        public List<TunnelPeer> Peers { get; private set; } = new List<TunnelPeer>();

        public event Action Changed;

        public static string Exe => Path.Combine(Paths.AppDir, "dsxiv-net" + Platform.ExeSuffix);
        public static string StateDir => Path.Combine(Paths.DataDir, "tailscale");
        public bool Available => File.Exists(Exe);
        public bool Running => State == "Running";

        void Raise() { try { Changed?.Invoke(); } catch (Exception) { } }

        /// <summary>Starts the helper with the ports to make reachable (all on 127.0.0.1).</summary>
        public void Start(string hostname, IEnumerable<int> tcp, IEnumerable<int> udp)
        {
            args = "-dir \"" + StateDir + "\" -hostname " + hostname + " -from " + Source
                 + " -tcp " + string.Join(",", tcp) + " -udp " + string.Join(",", udp);
            lock (gate)
            {
                wanted = true;
                Launch();
            }
        }

        void Launch()
        {
            if (proc != null && !proc.HasExited) return;
            if (!Available) { State = "Missing"; Error = "dsxiv-net" + Platform.ExeSuffix + " is missing next to DS-XIV Desktop"; Raise(); return; }
            try
            {
                var p = new Process
                {
                    StartInfo = new ProcessStartInfo(Exe, args)
                    {
                        WorkingDirectory = Paths.AppDir,
                        UseShellExecute = false,
                        CreateNoWindow = true,
                        RedirectStandardInput = true,
                        RedirectStandardOutput = true,
                        RedirectStandardError = true,
                    },
                    EnableRaisingEvents = true,
                };
                p.OutputDataReceived += (s, e) => OnLine(s, e.Data);
                p.ErrorDataReceived += (s, e) => { };
                p.Exited += OnExited;
                p.Start();
                p.BeginOutputReadLine();
                p.BeginErrorReadLine();
                proc = p;
                startedUtc = DateTime.UtcNow;
                State = "Starting";
                Error = null;
                Log.I("play anywhere: started");
            }
            catch (Exception e)
            {
                State = "Error";
                Error = "couldn't start dsxiv-net.exe: " + e.Message;
                Log.W("play anywhere: " + Error);
            }
            Raise();
        }

        void OnLine(object sender, string line)
        {
            if (string.IsNullOrWhiteSpace(line)) return;
            lock (gate) if (!ReferenceEquals(sender, proc)) return;
            var d = Json.Obj(line);
            if (d == null) return;
            var log = d.Str("log");
            if (log != null) { Log.I("play anywhere: " + log); return; }

            var state = d.Str("state") ?? "Starting";
            bool changed = state != State || d.Str("ip") != Ip || d.Str("authURL") != AuthUrl;
            if (state != State) Log.I("play anywhere: " + state + (d.Str("ip") != null ? " (" + d.Str("ip") + ")" : ""));
            State = state;
            AuthUrl = d.Str("authURL");
            Ip = d.Str("ip");
            Name = d.Str("name");
            Account = d.Str("account");
            Error = d.Str("error");
            var peers = new List<TunnelPeer>();
            if (d.TryGetValue("peers", out var pv) && pv is object[] arr)
            {
                foreach (var o in arr.OfType<Dictionary<string, object>>())
                    peers.Add(new TunnelPeer { Name = o.Str("name"), Ip = o.Str("ip"), Os = o.Str("os"), Online = o.Bool("online"), Direct = o.Bool("direct") });
            }
            Peers = peers;
            if (State == "Running") lock (gate) crashes = 0;
            Raise();
        }

        void OnExited(object sender, EventArgs e)
        {
            int code = -1;
            try { code = ((Process)sender).ExitCode; } catch (Exception) { }
            lock (gate)
            {
                if (!ReferenceEquals(sender, proc)) return;
                proc = null;
                if (!wanted) { State = "Off"; Raise(); return; }
                if (DateTime.UtcNow - startedUtc > TimeSpan.FromMinutes(3)) crashes = 0;
                crashes++;
                int delay = Math.Min(60, 2 << Math.Min(crashes, 5));
                Log.W("play anywhere: helper stopped (code " + code + "), restarting in " + delay + " s");
                State = "Starting";
                restartTimer?.Dispose();
                restartTimer = new Timer(_ => { lock (gate) if (wanted) Launch(); }, null, delay * 1000, Timeout.Infinite);
            }
            Raise();
        }

        /// <summary>Stops the helper (the sign-in is kept for next time).</summary>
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
            Quit(p, "quit");
            State = "Off";
            AuthUrl = Ip = Name = Account = Error = null;
            Peers = new List<TunnelPeer>();
            Raise();
        }

        /// <summary>Signs this PC out of Tailscale and starts it again (it shows a new sign-in).</summary>
        public void SignOut()
        {
            Process p;
            lock (gate)
            {
                p = proc;
                proc = null;
            }
            Quit(p, "logout");
            State = "Starting";
            AuthUrl = Ip = Name = Account = Error = null;
            Peers = new List<TunnelPeer>();
            Raise();
            lock (gate) if (wanted) Launch();
        }

        static void Quit(Process p, string command)
        {
            if (p == null) return;
            try
            {
                if (!p.HasExited)
                {
                    p.StandardInput.WriteLine(command);
                    p.StandardInput.Flush();
                    if (!p.WaitForExit(command == "logout" ? 20000 : 5000)) p.Kill();
                }
            }
            catch (Exception)
            {
                try { if (!p.HasExited) p.Kill(); } catch (Exception) { }
            }
        }

        /// <summary>one line for the window</summary>
        public string Describe()
        {
            switch (State)
            {
                case "Off": return "off";
                case "Missing": return "not available (" + Error + ")";
                case "Starting": return "connecting to Tailscale...";
                case "NeedsLogin": return "waiting for the sign-in" + (AuthUrl == null ? "..." : " (press Sign in)");
                case "NeedsMachineAuth": return "waiting for approval in the Tailscale admin console";
                case "Running":
                    var phones = Peers.Where(x => x.Online).Select(x => x.Name).ToList();
                    return "on as " + (Account ?? "your Tailscale account") + " (" + Ip + ")"
                         + (phones.Count > 0 ? ". Online: " + string.Join(", ", phones) : ". No other device of yours is online.");
                default: return State.ToLowerInvariant() + (string.IsNullOrEmpty(Error) ? "" : ": " + Error);
            }
        }

        public void Dispose() => Stop();
    }
}
