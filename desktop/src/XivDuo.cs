using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net.Sockets;

namespace DsxivDesktop
{
    /// <summary>
    /// Whether the XIV Duo plugin (the companion screen's source) is set up on this PC, checked on disk so it's known with
    /// FFXIV closed too: Dalamud installs plugins in XIVLauncher's folder, "installedPlugins/XivDuoBridge". While FFXIV
    /// runs, the plugin answers on the companion port.
    /// </summary>
    public static class XivDuo
    {
        public const string InternalName = "XivDuoBridge";
        public const string RepoUrl = "https://raw.githubusercontent.com/NoName4U/XIV-Duo/plugin-repo/repo.json";
        public const string GuideUrl = "https://github.com/NoName4U/XIV-Duo#install";

        /// <summary>
        /// "running" (the plugin answers), "installed" (it starts with FFXIV), "not-loaded" (installed and FFXIV runs, but it
        /// doesn't answer: off in /xlplugins?), "missing" (XIVLauncher is here, the plugin isn't), "no-xivlauncher", or
        /// "official" (FFXIV starts with the official launcher, which doesn't load plugins).
        /// </summary>
        public sealed class Result
        {
            public string State;
            public bool RepoAdded;
            public string Text;
        }

        static Result cached;
        static DateTime cachedUtc;
        static readonly object gate = new object();

        static int refreshing;

        /// <summary>The last check, refreshed in the background every few seconds (the window asks often: it never waits).</summary>
        public static Result Check(int port, string launchMethod, bool gameRunning)
        {
            Result now;
            lock (gate) now = cached;
            if (now == null)
            {
                now = Compute(port, launchMethod, gameRunning, probe: false); // the first time: from the disk only, quick
                lock (gate) { if (cached == null) cached = now; }
            }
            if (DateTime.UtcNow - cachedUtc > TimeSpan.FromSeconds(5) && System.Threading.Interlocked.Exchange(ref refreshing, 1) == 0)
            {
                System.Threading.Tasks.Task.Run(() =>
                {
                    try
                    {
                        var r = Compute(port, launchMethod, gameRunning, probe: true);
                        lock (gate) { cached = r; cachedUtc = DateTime.UtcNow; }
                    }
                    finally { System.Threading.Volatile.Write(ref refreshing, 0); }
                });
            }
            return now;
        }

        static Result Compute(int port, string launchMethod, bool gameRunning, bool probe)
        {
            if (probe && Answers(port)) return new Result { State = "running", Text = "Running: the handheld's companion screen can show it." };
            var roots = XivLauncherFolders().Where(Directory.Exists).ToList();
            bool installed = roots.Any(r => Directory.Exists(Path.Combine(r, "installedPlugins", InternalName))
                                         && Directory.EnumerateFileSystemEntries(Path.Combine(r, "installedPlugins", InternalName)).Any());
            bool repo = roots.Any(RepoListed);
            if (launchMethod == Settings.LaunchOfficial)
                return new Result { State = "official", RepoAdded = repo, Text = "FFXIV starts with the official launcher, which doesn't load plugins: the companion needs XIVLauncher (Settings → Start FFXIV with)." };
            if (installed && gameRunning && probe)
                return new Result { State = "not-loaded", RepoAdded = repo, Text = "Installed, but it doesn't answer while FFXIV runs. In game, check it's on in /xlplugins." };
            if (installed)
                return new Result { State = "installed", RepoAdded = repo, Text = "Installed. It starts with FFXIV." };
            if (roots.Count == 0)
                return new Result { State = "no-xivlauncher", Text = "XIVLauncher wasn't found. The companion screen needs XIVLauncher (Dalamud) and the XIV Duo plugin." };
            return new Result
            {
                State = "missing", RepoAdded = repo,
                Text = repo ? "Not installed yet: in game, /xlplugins, search XIV Duo, Install."
                            : "Not installed. Needed for the companion screen; click How to set up.",
            };
        }

        /// <summary>XIVLauncher's folders: Windows %AppData%\XIVLauncher; Linux XIVLauncher.Core, native or Flatpak</summary>
        static IEnumerable<string> XivLauncherFolders()
        {
            if (OperatingSystem.IsWindows())
            {
                yield return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "XIVLauncher");
                yield break;
            }
            var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            yield return Path.Combine(home, ".xlcore");
            yield return Path.Combine(home, ".var", "app", "dev.goats.xivlauncher", "data", "xlcore");
        }

        /// <summary>the plugin's repository is in Dalamud's custom repositories ("Custom Plugin Repositories" in /xlsettings)</summary>
        static bool RepoListed(string root)
        {
            try
            {
                var f = Path.Combine(root, "dalamudConfig.json");
                return File.Exists(f) && File.ReadAllText(f).IndexOf("NoName4U/XIV-Duo", StringComparison.OrdinalIgnoreCase) >= 0;
            }
            catch (Exception) { return false; }
        }

        static bool Answers(int port)
        {
            try
            {
                using (var c = new TcpClient())
                {
                    var t = c.ConnectAsync("127.0.0.1", port);
                    return t.Wait(300) && c.Connected;
                }
            }
            catch (Exception) { return false; }
        }

        public static Dictionary<string, object> Json(Result r) => new Dictionary<string, object>
        {
            ["plugin"] = r.State,
            ["repoAdded"] = r.RepoAdded,
            ["text"] = r.Text,
            ["guide"] = GuideUrl,
            ["repoUrl"] = RepoUrl,
        };
    }
}
