using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>A DS-XIV release that is newer than the running copy.</summary>
    public sealed class UpdateInfo
    {
        public string Version;
        public string PageUrl;
        public string ZipUrl;
        public long ZipSize;
        /// <summary>the zip's SHA-256 as GitHub reports it (lowercase hex), or null if GitHub gave none</summary>
        public string Sha256;
    }

    /// <summary>
    /// Updates DS-XIV Desktop in place from the newest GitHub release of DS-XIV.
    /// Settings, paired devices and Sunshine's pairing live in %LOCALAPPDATA%\DS-XIV, so they are kept.
    ///
    /// How it swaps files while running: Windows lets a running .exe be renamed but not overwritten,
    /// so each file that is replaced is first renamed to "name.old", then the new one is put in its place.
    /// The private Sunshine is stopped first. The new copy is started with --wait-pid so it waits for this one to exit,
    /// and it deletes the .old files when it starts. If anything fails part-way, the renamed files are put back.
    /// </summary>
    public static class Updater
    {
        public const string Repo = "NoName4U/DS-XIV";
        const string LatestApi = "https://api.github.com/repos/" + Repo + "/releases/latest";
        public const string ReleasesPage = "https://github.com/" + Repo + "/releases";
        const string OldSuffix = ".old";

        /// <summary>
        /// This system's download in a release: "DS-XIV-Desktop-x.y.z.zip" (Windows; the name DS-XIV Desktop 0.6 and older
        /// look for, so they update into this one) or "DS-XIV-Desktop-Linux-x.y.z.tar.gz".
        /// </summary>
        public static bool IsOurAsset(string name)
        {
            if (!name.StartsWith("DS-XIV-Desktop-", StringComparison.OrdinalIgnoreCase)) return false;
            if (OperatingSystem.IsWindows())
                return name.EndsWith(".zip", StringComparison.OrdinalIgnoreCase) && name.IndexOf("Linux", StringComparison.OrdinalIgnoreCase) < 0;
            return name.StartsWith("DS-XIV-Desktop-Linux-", StringComparison.OrdinalIgnoreCase) && name.EndsWith(".tar.gz", StringComparison.OrdinalIgnoreCase);
        }

        internal static HttpClient NewClient(TimeSpan timeout)
        {
            var http = new HttpClient { Timeout = timeout };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("DS-XIV-Desktop/" + Core.Version);
            http.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");
            return http;
        }

        /// <summary>The newest release if it is newer than this copy, otherwise null. Throws if GitHub can't be reached.</summary>
        public static async Task<UpdateInfo> CheckAsync()
        {
            string text;
            using (var http = NewClient(TimeSpan.FromSeconds(20)))
            using (var r = await http.GetAsync(LatestApi).ConfigureAwait(false))
            {
                if (r.StatusCode == HttpStatusCode.NotFound) return null; // no release yet
                r.EnsureSuccessStatusCode();
                text = await r.Content.ReadAsStringAsync().ConfigureAwait(false);
            }
            var rel = Json.Obj(text) ?? throw new Exception("GitHub's answer couldn't be read.");
            var tag = rel.Str("tag_name") ?? "";
            var ver = tag.TrimStart('v', 'V');
            if (!IsNewer(ver, Core.Version)) return null;

            var assets = rel.TryGetValue("assets", out var a) ? a as System.Collections.IEnumerable : null;
            if (assets == null) return null;
            foreach (var o in assets)
            {
                if (!(o is Dictionary<string, object> asset)) continue;
                var name = asset.Str("name") ?? "";
                if (!IsOurAsset(name)) continue;
                var digest = asset.Str("digest");
                return new UpdateInfo
                {
                    Version = ver,
                    PageUrl = rel.Str("html_url") ?? ReleasesPage,
                    ZipUrl = asset.Str("browser_download_url"),
                    ZipSize = asset.TryGetValue("size", out var sz) ? Convert.ToInt64(sz) : 0,
                    Sha256 = digest != null && digest.StartsWith("sha256:") ? digest.Substring(7).ToLowerInvariant() : null,
                };
            }
            return null; // a release without the PC program in it
        }

        /// <summary>true if version a is newer than version b ("0.3.0" vs "0.2.0")</summary>
        public static bool IsNewer(string a, string b)
        {
            return System.Version.TryParse(Pad(a), out var va) && System.Version.TryParse(Pad(b), out var vb) && va > vb;
        }

        static string Pad(string v)
        {
            v = (v ?? "").Split('-', '+')[0];
            int dots = v.Count(c => c == '.');
            return dots == 0 ? v + ".0" : v;
        }

        /// <summary>Can this copy replace its own files? (Not if it was unzipped somewhere like Program Files.)</summary>
        public static bool CanWriteAppDir(out string error)
        {
            try
            {
                var probe = Path.Combine(Paths.AppDir, ".dsxiv-write-test");
                File.WriteAllText(probe, "x");
                File.Delete(probe);
                error = null;
                return true;
            }
            catch (Exception e)
            {
                error = "DS-XIV Desktop can't change its own folder (" + Paths.AppDir.TrimEnd('\\') + "): " + e.Message
                        + "\nMove the DS-XIV-Desktop folder somewhere you own, such as Documents, or download the update by hand.";
                return false;
            }
        }

        /// <summary>Downloads and checks the update, then unpacks it to a folder beside the app. Returns that folder.</summary>
        public static async Task<string> DownloadAsync(UpdateInfo u, IProgress<int> percent)
        {
            var work = Path.Combine(Path.GetTempPath(), "DS-XIV-update");
            if (Directory.Exists(work)) Directory.Delete(work, true);
            Directory.CreateDirectory(work);
            var zip = Path.Combine(work, OperatingSystem.IsWindows() ? "update.zip" : "update.tar.gz");

            using (var http = NewClient(TimeSpan.FromMinutes(15)))
            using (var r = await http.GetAsync(u.ZipUrl, HttpCompletionOption.ResponseHeadersRead).ConfigureAwait(false))
            {
                r.EnsureSuccessStatusCode();
                long total = r.Content.Headers.ContentLength ?? u.ZipSize;
                using (var src = await r.Content.ReadAsStreamAsync().ConfigureAwait(false))
                using (var dst = File.Create(zip))
                {
                    var buf = new byte[81920];
                    long done = 0;
                    int n, last = -1;
                    while ((n = await src.ReadAsync(buf, 0, buf.Length).ConfigureAwait(false)) > 0)
                    {
                        await dst.WriteAsync(buf, 0, n).ConfigureAwait(false);
                        done += n;
                        if (total > 0)
                        {
                            int p = (int)(done * 100 / total);
                            if (p != last) { last = p; percent?.Report(p); }
                        }
                    }
                }
            }

            if (u.ZipSize > 0 && new FileInfo(zip).Length != u.ZipSize)
                throw new Exception("the download is incomplete. Try again.");
            if (u.Sha256 != null)
            {
                string got;
                using (var s = File.OpenRead(zip))
                using (var sha = System.Security.Cryptography.SHA256.Create())
                    got = BitConverter.ToString(sha.ComputeHash(s)).Replace("-", "").ToLowerInvariant();
                if (got != u.Sha256) throw new Exception("the download doesn't match the release (checksum differs). Try again.");
            }

            var unpack = Path.Combine(work, "files");
            if (OperatingSystem.IsWindows()) ZipFile.ExtractToDirectory(zip, unpack);
            else
            {
                Directory.CreateDirectory(unpack);
                using (var f = File.OpenRead(zip))
                using (var gz = new GZipStream(f, CompressionMode.Decompress))
                    System.Formats.Tar.TarFile.ExtractToDirectory(gz, unpack, false); // keeps the programs' run permission
            }
            // the archive holds one folder, DS-XIV-Desktop
            var exe = "DSXIVDesktop" + Platform.ExeSuffix;
            var root = Directory.GetFiles(unpack, exe, SearchOption.AllDirectories)
                .Select(Path.GetDirectoryName).OrderBy(d => d.Length).FirstOrDefault();
            if (root == null) throw new Exception("the update has no " + exe + " in it.");
            return root;
        }

        /// <summary>
        /// Puts the unpacked files in place of the running copy's. The caller must have stopped Sunshine.
        /// On failure every file is put back and the error is thrown.
        /// </summary>
        public static void Install(string newRoot)
        {
            var app = Paths.AppDir;
            var moved = new List<string>();   // files renamed to .old (to put back on failure)
            var added = new List<string>();   // files copied in
            try
            {
                foreach (var src in Directory.GetFiles(newRoot, "*", SearchOption.AllDirectories))
                {
                    var rel = src.Substring(newRoot.Length).TrimStart('\\', '/');
                    var dst = Path.Combine(app, rel);
                    Directory.CreateDirectory(Path.GetDirectoryName(dst));
                    if (File.Exists(dst))
                    {
                        var old = dst + OldSuffix;
                        if (File.Exists(old)) File.Delete(old);
                        File.Move(dst, old);
                        moved.Add(dst);
                    }
                    File.Copy(src, dst);
                    added.Add(dst);
                }
                Log.I("update: replaced " + added.Count + " files");
            }
            catch (Exception)
            {
                foreach (var f in added) { try { File.Delete(f); } catch (Exception) { } }
                foreach (var f in moved) { try { File.Move(f + OldSuffix, f); } catch (Exception e) { Log.W("update rollback " + f + ": " + e.Message); } }
                throw;
            }
        }

        /// <summary>Starts the new copy, which waits for this process to exit before it takes over.</summary>
        public static void Relaunch(bool showWindow)
        {
            var args = "--wait-pid " + Process.GetCurrentProcess().Id + " --updated" + (showWindow ? "" : " --tray");
            Process.Start(new ProcessStartInfo(Paths.Exe, args) { UseShellExecute = false, WorkingDirectory = Paths.AppDir })?.Dispose();
        }

        /// <summary>Called at start: removes the .old files an update left behind (they were in use until now).</summary>
        public static void CleanUp()
        {
            try
            {
                foreach (var f in Directory.GetFiles(Paths.AppDir, "*" + OldSuffix, SearchOption.AllDirectories))
                {
                    try { File.Delete(f); } catch (Exception e) { Log.W("update cleanup " + f + ": " + e.Message); }
                }
                var work = Path.Combine(Path.GetTempPath(), "DS-XIV-update");
                if (Directory.Exists(work)) Directory.Delete(work, true);
            }
            catch (Exception e) { Log.W("update cleanup: " + e.Message); }
        }
    }
}
