using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Text.Json;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>
    /// Linux: installs Sunshine for the player, so there's nothing to look up. With Flatpak (the Steam Deck, Fedora, Mint and
    /// most desktops), Flathub's Sunshine, the one Discover and GNOME Software install: for the whole PC, or for this user if
    /// that isn't allowed. Without Flatpak, Sunshine's AppImage from its GitHub releases, kept in DS-XIV's data folder.
    /// </summary>
    public static class SunshineInstall
    {
        const string FlatpakId = "dev.lizardbyte.app.Sunshine";
        const string FlathubRepo = "https://dl.flathub.org/repo/flathub.flatpakrepo";
        const string ReleasesApi = "https://api.github.com/repos/LizardByte/Sunshine/releases/latest";

        /// <summary>
        /// Sunshine's own Flatpak build with the screen capture fix (Sunshine PR 6044, "subscribe to portal responses before
        /// making requests"). Flathub's Sunshine (2026.914) asks the desktop for the screen, then starts listening for the
        /// answer; KDE, allowed to share without asking, can answer first, and that Sunshine then waits forever: no video on
        /// the handheld, then "Hang detected" (the Steam Deck, 2026-12-09). Pinned to one build, checked by its SHA-256.
        /// </summary>
        public const string FixedBuild = "2026.1209.32134";
        const string FixedBundleUrl = "https://github.com/LizardByte/Sunshine/releases/download/v" + FixedBuild + "/sunshine_x86_64.flatpak";
        const string FixedBundleSha = "482f351ade53842325907337f2d767262e8e03f8d790eeaeddde6ba6b768ac70";
        const long FixedBundleSize = 33932128;
        /// <summary>the Flatpak branch Sunshine's own builds install as (Flathub's is "stable")</summary>
        public const string FixedBranch = "master";

        /// <summary>Installs Sunshine and returns its path for SunshineFiles.Exe ("flatpak:..." or the AppImage). Throws with a
        /// message for the player if it can't.</summary>
        public static async Task<string> Run(IProgress<string> say)
        {
            var flatpak = Platform.FindOnPath("flatpak");
            if (flatpak != null)
            {
                var exe = Settings.FlatpakPrefix + FlatpakId;
                say.Report("Downloading Sunshine from Flathub (the first time this can take several minutes)...");
                var err = await Flatpak(flatpak, "install", "--system", "-y", "--noninteractive", "flathub", FlatpakId).ConfigureAwait(false);
                if (Paths.SunshineExists(exe)) return await WithFix(exe, say).ConfigureAwait(false);
                Log.W("flatpak install --system: " + err);
                say.Report("Downloading Sunshine from Flathub, for your user...");
                await Flatpak(flatpak, "remote-add", "--user", "--if-not-exists", "flathub", FlathubRepo).ConfigureAwait(false);
                err = await Flatpak(flatpak, "install", "--user", "-y", "--noninteractive", "flathub", FlatpakId).ConfigureAwait(false);
                if (Paths.SunshineExists(exe)) return await WithFix(exe, say).ConfigureAwait(false);
                Log.W("flatpak install --user: " + err);
                say.Report("Flathub didn't work; downloading Sunshine's AppImage instead...");
            }
            return await AppImage(say).ConfigureAwait(false);
        }

        /// <summary>
        /// Installs Sunshine's fixed build (FixedBuild) next to Flathub's, for this user: no password, and Flathub's stays as
        /// it was. It uses the runtime Flathub's Sunshine already has (KDE 6.11), or downloads it from Flathub. DS-XIV Desktop
        /// then runs that branch (see SunshineHost.Psi). Throws with a message for the player if it can't.
        /// </summary>
        public static async Task UpdateFlatpak(IProgress<string> say)
        {
            var flatpak = Platform.FindOnPath("flatpak") ?? throw new Exception("Flatpak isn't installed.");
            var dir = Path.Combine(Paths.DataDir, "sunshine-app");
            Directory.CreateDirectory(dir);
            var bundle = Path.Combine(dir, "sunshine_x86_64.flatpak");
            Log.I("sunshine: downloading the fixed build " + FixedBuild);
            await Download(FixedBundleUrl, bundle, FixedBundleSize, FixedBundleSha, say).ConfigureAwait(false);
            try
            {
                say.Report("Installing Sunshine " + FixedBuild + " (this can take a few minutes)...");
                await Flatpak(flatpak, "remote-add", "--user", "--if-not-exists", "flathub", FlathubRepo).ConfigureAwait(false);
                var err = await Flatpak(flatpak, "install", "--user", "-y", "--noninteractive", "--reinstall", "--bundle", bundle).ConfigureAwait(false);
                if (!Paths.FlatpakBranchInstalled(FlatpakId, FixedBranch))
                    throw new Exception("Flatpak couldn't install it: " + (err ?? "no reason given"));
                if (err != null) Log.W("flatpak install --bundle: " + err);
                Log.I("sunshine: installed " + FixedBuild + " (Flatpak branch " + FixedBranch + ", for this user)");
            }
            finally { try { File.Delete(bundle); } catch (Exception) { } }
        }

        /// <summary>
        /// After installing Flathub's Sunshine: adds the fixed build too, unless Flathub's is already as new. If that fails,
        /// Flathub's Sunshine is used as it is (Settings → Linux setup then offers Update Sunshine).
        /// </summary>
        static async Task<string> WithFix(string exe, IProgress<string> say)
        {
            if (!UseFixedBranch()) return exe;
            try { await UpdateFlatpak(say).ConfigureAwait(false); }
            catch (Exception e) { Log.W("sunshine: the fixed build couldn't be added: " + e.Message); }
            return exe;
        }

        /// <summary>a Sunshine version ("2026.914.233613") as a number that sorts by date, or 0</summary>
        public static long VersionKey(string v)
        {
            var p = (v ?? "").Trim().Split('.');
            if (p.Length < 2 || !long.TryParse(p[0], out long y) || !long.TryParse(p[1], out long md)) return 0;
            long hms = p.Length > 2 && long.TryParse(p[2], out long t) ? t : 0;
            return (y * 10000 + md) * 1000000 + hms;
        }

        /// <summary>the version of an installed Flatpak Sunshine branch, from "flatpak info", or null</summary>
        static string InstalledVersion(string branch)
        {
            var flatpak = Platform.FindOnPath("flatpak");
            if (flatpak == null) return null;
            try
            {
                var psi = new ProcessStartInfo(flatpak) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true };
                psi.ArgumentList.Add("info");
                psi.ArgumentList.Add(FlatpakId + "//" + branch);
                using (var p = Process.Start(psi))
                {
                    var outText = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(5000);
                    foreach (var line in outText.Split('\n'))
                    {
                        var l = line.Trim();
                        if (l.StartsWith("Version:", StringComparison.OrdinalIgnoreCase)) return l.Substring(8).Trim();
                    }
                }
            }
            catch (Exception) { }
            return null;
        }

        /// <summary>
        /// Run (or install) the fixed build rather than Flathub's: true unless Flathub's Sunshine is at least as new (once
        /// Flathub ships the fix, DS-XIV Desktop goes back to it by itself). Unknown versions count as older.
        /// </summary>
        public static bool UseFixedBranch()
        {
            long stable = VersionKey(InstalledVersion("stable"));
            long fixedOne = Paths.FlatpakBranchInstalled(FlatpakId, FixedBranch) ? VersionKey(InstalledVersion(FixedBranch)) : 0;
            if (fixedOne == 0) fixedOne = VersionKey(FixedBuild);
            return stable < fixedOne;
        }

        static async Task<string> Flatpak(string flatpak, params string[] args)
        {
            try
            {
                var psi = new ProcessStartInfo(flatpak) { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true };
                foreach (var a in args) psi.ArgumentList.Add(a);
                using (var p = Process.Start(psi))
                {
                    var outTask = p.StandardOutput.ReadToEndAsync();
                    var errTask = p.StandardError.ReadToEndAsync();
                    var done = p.WaitForExitAsync();
                    if (await Task.WhenAny(done, Task.Delay(TimeSpan.FromMinutes(30))).ConfigureAwait(false) != done)
                    {
                        try { p.Kill(true); } catch (Exception) { }
                        return "timed out";
                    }
                    await outTask.ConfigureAwait(false);
                    var err = (await errTask.ConfigureAwait(false)).Trim();
                    return p.ExitCode == 0 ? null : (err.Length > 0 ? err : "exit code " + p.ExitCode);
                }
            }
            catch (Exception e) { return e.Message; }
        }

        /// <summary>the newest Sunshine AppImage, saved as Sunshine.AppImage in DS-XIV's data folder</summary>
        static async Task<string> AppImage(IProgress<string> say)
        {
            string url, sha = null, name;
            long size;
            using (var http = Updater.NewClient(TimeSpan.FromSeconds(30)))
            {
                using var doc = JsonDocument.Parse(await http.GetStringAsync(ReleasesApi).ConfigureAwait(false));
                var asset = doc.RootElement.GetProperty("assets").EnumerateArray()
                    .Where(a => a.GetProperty("name").GetString().EndsWith(".AppImage", StringComparison.OrdinalIgnoreCase))
                    .OrderByDescending(a => a.GetProperty("name").GetString().Contains("x86_64", StringComparison.OrdinalIgnoreCase)
                                         || a.GetProperty("name").GetString().Contains("amd64", StringComparison.OrdinalIgnoreCase))
                    .Cast<JsonElement?>().FirstOrDefault()
                    ?? throw new Exception("Sunshine's latest release has no AppImage.");
                var a = asset;
                name = a.GetProperty("name").GetString();
                url = a.GetProperty("browser_download_url").GetString();
                size = a.GetProperty("size").GetInt64();
                if (a.TryGetProperty("digest", out var d) && d.ValueKind == JsonValueKind.String && d.GetString().StartsWith("sha256:"))
                    sha = d.GetString().Substring(7).ToLowerInvariant();
            }
            Log.I("sunshine: downloading " + name);
            var dir = Path.Combine(Paths.DataDir, "sunshine-app");
            Directory.CreateDirectory(dir);
            var target = Path.Combine(dir, "Sunshine.AppImage");
            await Download(url, target, size, sha, say).ConfigureAwait(false);
            Paths.MakeRunnable(target);
            return target;
        }

        /// <summary>downloads url to target (through a .part file), checking its size and SHA-256 when known</summary>
        internal static async Task Download(string url, string target, long size, string sha, IProgress<string> say, string what = "Sunshine")
        {
            var part = target + ".part";
            using (var http = Updater.NewClient(TimeSpan.FromMinutes(20)))
            using (var r = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead).ConfigureAwait(false))
            {
                r.EnsureSuccessStatusCode();
                long total = r.Content.Headers.ContentLength ?? size;
                using (var src = await r.Content.ReadAsStreamAsync().ConfigureAwait(false))
                using (var dst = File.Create(part))
                {
                    var buf = new byte[81920];
                    long done = 0;
                    int n, last = -1;
                    while ((n = await src.ReadAsync(buf, 0, buf.Length).ConfigureAwait(false)) > 0)
                    {
                        await dst.WriteAsync(buf, 0, n).ConfigureAwait(false);
                        done += n;
                        int pct = total > 0 ? (int)(done * 100 / total) : -1;
                        if (pct != last && pct % 5 == 0) { last = pct; say.Report("Downloading " + what + "... " + pct + "%"); }
                    }
                }
            }
            if (size > 0 && new FileInfo(part).Length != size) throw new Exception("The download is incomplete. Try again.");
            if (sha != null)
            {
                string got;
                using (var s = File.OpenRead(part))
                using (var h = System.Security.Cryptography.SHA256.Create())
                    got = Convert.ToHexString(h.ComputeHash(s)).ToLowerInvariant();
                if (got != sha) throw new Exception("The download doesn't match " + what + "'s release (checksum differs). Try again.");
            }
            File.Move(part, target, true);
        }
    }
}
