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

        /// <summary>
        /// The plugin's pairing key and port, from its settings file xivduo.json: next to the plugin
        /// (installedPlugins/XivDuoBridge/&lt;version&gt;, the newest version folder), else in XIVLauncher's folder. Null when
        /// there's no file or no key, or the plugin doesn't ask for one (requireKey false). Sent only to paired devices, which
        /// open the companion page with it; never logged.
        /// </summary>
        public sealed class Pairing
        {
            public string Key;
            public int Port;
        }

        static Pairing pairing;
        static DateTime pairingUtc;

        public static Pairing ReadPairing()
        {
            lock (gate)
            {
                if (DateTime.UtcNow - pairingUtc < TimeSpan.FromSeconds(5)) return pairing;
            }
            Pairing p = null;
            try
            {
                foreach (var f in PairingFiles())
                {
                    if (!File.Exists(f)) continue;
                    p = ParsePairing(File.ReadAllText(f));
                    break; // the first file found is the one the plugin uses
                }
            }
            catch (Exception) { p = null; }
            lock (gate) { pairing = p; pairingUtc = DateTime.UtcNow; }
            return p;
        }

        static IEnumerable<string> PairingFiles()
        {
            var roots = XivLauncherFolders().Where(Directory.Exists).ToList();
            foreach (var root in roots)
            {
                var dir = Path.Combine(root, "installedPlugins", InternalName);
                if (!Directory.Exists(dir)) continue;
                // the version folder changes with every update: the newest one
                var newest = Directory.EnumerateDirectories(dir)
                    .OrderByDescending(d => Version.TryParse(Path.GetFileName(d), out var v) ? v : new Version(0, 0))
                    .ThenByDescending(Directory.GetLastWriteTimeUtc)
                    .FirstOrDefault();
                if (newest != null) yield return Path.Combine(newest, "xivduo.json");
            }
            foreach (var root in roots) yield return Path.Combine(root, "xivduo.json");
        }

        internal static Pairing ParsePairing(string json)
        {
            using (var doc = System.Text.Json.JsonDocument.Parse(json, new System.Text.Json.JsonDocumentOptions
                   { AllowTrailingCommas = true, CommentHandling = System.Text.Json.JsonCommentHandling.Skip }))
            {
                if (doc.RootElement.ValueKind != System.Text.Json.JsonValueKind.Object) return null;
                string key = null;
                bool required = true;
                int port = 0;
                foreach (var prop in doc.RootElement.EnumerateObject())
                {
                    if (prop.Name.Equals("accessKey", StringComparison.OrdinalIgnoreCase) && prop.Value.ValueKind == System.Text.Json.JsonValueKind.String)
                        key = prop.Value.GetString();
                    else if (prop.Name.Equals("requireKey", StringComparison.OrdinalIgnoreCase) && prop.Value.ValueKind == System.Text.Json.JsonValueKind.False)
                        required = false;
                    else if (prop.Name.Equals("port", StringComparison.OrdinalIgnoreCase) && prop.Value.ValueKind == System.Text.Json.JsonValueKind.Number)
                        prop.Value.TryGetInt32(out port);
                }
                if (!required || string.IsNullOrWhiteSpace(key)) return null;
                return new Pairing { Key = key.Trim(), Port = port };
            }
        }

        public static Dictionary<string, object> Json(Result r)
        {
            var p = ReadPairing();
            return new Dictionary<string, object>
            {
                ["plugin"] = r.State,
                ["repoAdded"] = r.RepoAdded,
                ["text"] = r.Text,
                ["guide"] = GuideUrl,
                ["repoUrl"] = RepoUrl,
                // only ever sent to paired devices (the API answers these only with a device token)
                ["key"] = p?.Key,
                ["keyPort"] = p != null && p.Port > 0 ? (object)p.Port : null,
            };
        }
    }
}
