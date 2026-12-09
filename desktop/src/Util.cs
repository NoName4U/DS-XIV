using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace DsxivDesktop
{
    /// <summary>JSON with System.Text.Json: objects come back as Dictionary&lt;string, object&gt;, arrays as object[],
    /// whole numbers as long (the shapes the rest of the app reads).</summary>
    public static class Json
    {
        static readonly JsonSerializerOptions ReadOptions = new JsonSerializerOptions { PropertyNameCaseInsensitive = true };

        public static string Write(object o) => JsonSerializer.Serialize(o);

        /// <summary>any JSON value as plain objects, or null if it isn't JSON</summary>
        public static object Parse(string text)
        {
            if (string.IsNullOrWhiteSpace(text)) return null;
            try
            {
                using (var doc = JsonDocument.Parse(text, new JsonDocumentOptions { AllowTrailingCommas = true }))
                    return Plain(doc.RootElement);
            }
            catch (Exception) { return null; }
        }

        static object Plain(JsonElement e)
        {
            switch (e.ValueKind)
            {
                case JsonValueKind.Object:
                    var d = new Dictionary<string, object>();
                    foreach (var p in e.EnumerateObject()) d[p.Name] = Plain(p.Value);
                    return d;
                case JsonValueKind.Array:
                    return e.EnumerateArray().Select(Plain).ToArray();
                case JsonValueKind.String: return e.GetString();
                case JsonValueKind.Number: return e.TryGetInt64(out var l) ? (object)l : e.GetDouble();
                case JsonValueKind.True: return true;
                case JsonValueKind.False: return false;
                default: return null;
            }
        }

        public static Dictionary<string, object> Obj(string text) => Parse(text) as Dictionary<string, object>;

        public static T Read<T>(string text) where T : class
        {
            try { return JsonSerializer.Deserialize<T>(text, ReadOptions); }
            catch (Exception) { return null; }
        }

        public static string Str(this Dictionary<string, object> d, string key)
        {
            if (d == null || !d.TryGetValue(key, out var v) || v == null) return null;
            return Convert.ToString(v, CultureInfo.InvariantCulture);
        }

        public static bool Bool(this Dictionary<string, object> d, string key)
        {
            if (d == null || !d.TryGetValue(key, out var v) || v == null) return false;
            if (v is bool b) return b;
            return string.Equals(Convert.ToString(v, CultureInfo.InvariantCulture), "true", StringComparison.OrdinalIgnoreCase);
        }
    }

    public static class Log
    {
        static readonly object Gate = new object();

        public static string File => Path.Combine(Paths.DataDir, "desktop.log");

        public static void I(string msg) => Write("I", msg);
        public static void W(string msg) => Write("W", msg);

        static void Write(string level, string msg)
        {
            try
            {
                lock (Gate)
                {
                    Directory.CreateDirectory(Paths.DataDir);
                    var fi = new FileInfo(File);
                    if (fi.Exists && fi.Length > 1024 * 1024)
                    {
                        var old = File + ".old";
                        if (System.IO.File.Exists(old)) System.IO.File.Delete(old);
                        System.IO.File.Move(File, old);
                    }
                    System.IO.File.AppendAllText(File, DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + " " + level + " " + msg + Environment.NewLine);
                }
            }
            catch (Exception) { /* logging never breaks the app */ }
        }
    }

    public static class Paths
    {
        /// <summary>Windows: %LOCALAPPDATA%\DS-XIV. Linux: ~/.local/share/DS-XIV. Settings, log, and the private Sunshine's files.</summary>
        public static string DataDir { get; } = FindDataDir();

        static string FindDataDir()
        {
            var d = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            // never a folder relative to wherever it was started from (an empty answer happens without a home folder)
            if (string.IsNullOrEmpty(d) || !Path.IsPathRooted(d))
            {
                var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
                d = !string.IsNullOrEmpty(home) ? Path.Combine(home, ".local", "share") : Path.Combine(Path.GetTempPath(), "dsxiv-" + Environment.UserName);
            }
            return Path.Combine(d, "DS-XIV");
        }

        public static string AppDir => AppContext.BaseDirectory;

        /// <summary>this program's file (DSXIVDesktop.exe, or DSXIVDesktop on Linux)</summary>
        public static string Exe => Environment.ProcessPath;

        /// <summary>
        /// The stream server to run, or null. Windows: the bundled sunshine.exe (sunshine\Sunshine\sunshine.exe in the
        /// release zip). Linux: the one picked in Settings, else Sunshine installed by the distribution's package (on PATH),
        /// else one in a "sunshine" folder next to DS-XIV Desktop.
        /// </summary>
        public static string SunshineExe(string custom)
        {
            var name = "sunshine" + Platform.ExeSuffix;
            if (!OperatingSystem.IsWindows())
            {
                if (!string.IsNullOrWhiteSpace(custom) && System.IO.File.Exists(custom)) return custom;
                var installed = Platform.FindOnPath("sunshine");
                if (installed != null) return installed;
            }
            var root = Path.Combine(AppDir, "sunshine");
            if (!Directory.Exists(root)) return null;
            if (System.IO.File.Exists(Path.Combine(root, name))) return Path.Combine(root, name);
            try { return Directory.GetFiles(root, name, SearchOption.AllDirectories).FirstOrDefault(); }
            catch (Exception) { return null; }
        }
    }

    public static class Crypto
    {
        static readonly RandomNumberGenerator Rng = RandomNumberGenerator.Create();

        public static string RandomHex(int bytes)
        {
            var b = new byte[bytes];
            Rng.GetBytes(b);
            return string.Concat(b.Select(x => x.ToString("x2")));
        }

        public static int RandomInt(int maxExclusive)
        {
            var b = new byte[4];
            Rng.GetBytes(b);
            return (int)(BitConverter.ToUInt32(b, 0) % (uint)maxExclusive);
        }

        public static string Sha256(string s)
        {
            using (var h = SHA256.Create())
                return string.Concat(h.ComputeHash(Encoding.UTF8.GetBytes(s)).Select(x => x.ToString("x2")));
        }

        /// <summary>constant-time compare, so a token can't be guessed byte by byte from timing</summary>
        public static bool Same(string a, string b)
        {
            if (a == null || b == null || a.Length != b.Length) return false;
            int diff = 0;
            for (int i = 0; i < a.Length; i++) diff |= a[i] ^ b[i];
            return diff == 0;
        }

        // Windows: DPAPI (only this Windows account can read it). Linux has no such store for a background program, so the
        // value is kept as is, marked "plain:", in settings.json, which only this user can read (see Settings.Save).
        // It's the login of the private stream server's web page, which only answers this PC.
        const string PlainPrefix = "plain:";

        public static string Protect(string plain)
        {
            if (string.IsNullOrEmpty(plain)) return "";
            if (!OperatingSystem.IsWindows()) return PlainPrefix + Convert.ToBase64String(Encoding.UTF8.GetBytes(plain));
            var data = ProtectedData.Protect(Encoding.UTF8.GetBytes(plain), null, DataProtectionScope.CurrentUser);
            return Convert.ToBase64String(data);
        }

        public static string Unprotect(string stored)
        {
            if (string.IsNullOrEmpty(stored)) return "";
            try
            {
                if (stored.StartsWith(PlainPrefix, StringComparison.Ordinal))
                    return Encoding.UTF8.GetString(Convert.FromBase64String(stored.Substring(PlainPrefix.Length)));
                if (!OperatingSystem.IsWindows()) return "";
                return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(stored), null, DataProtectionScope.CurrentUser));
            }
            catch (Exception) { return ""; }
        }
    }

    public static class NetInfo
    {
        /// <summary>IPv4 addresses of the network adapters that have a gateway (the home network), skipping virtual switches</summary>
        public static List<string> LanAddresses()
        {
            var res = new List<string>();
            try
            {
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback || ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel) continue;
                    var props = ni.GetIPProperties();
                    if (!props.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any))) continue;
                    foreach (var a in props.UnicastAddresses)
                    {
                        if (a.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                        if (IsPrivate(a.Address) && !IsTailscale(a.Address)) res.Add(a.Address.ToString());
                    }
                }
            }
            catch (Exception e) { Log.W("LAN addresses: " + e.Message); }
            return res.Distinct().ToList();
        }

        /// <summary>this PC's Tailscale address (100.64.0.0/10), or null when Tailscale isn't running here</summary>
        public static string TailscaleAddress()
        {
            try
            {
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    foreach (var a in ni.GetIPProperties().UnicastAddresses)
                        if (a.Address.AddressFamily == AddressFamily.InterNetwork && IsTailscale(a.Address)) return a.Address.ToString();
                }
            }
            catch (Exception) { }
            return null;
        }

        public static bool IsTailscale(IPAddress a)
        {
            var b = a.GetAddressBytes();
            return b.Length == 4 && b[0] == 100 && (b[1] & 0xC0) == 64;
        }

        public static bool IsPrivate(IPAddress a)
        {
            if (IPAddress.IsLoopback(a)) return true;
            if (a.IsIPv4MappedToIPv6) a = a.MapToIPv4();
            var b = a.GetAddressBytes();
            if (b.Length == 4)
            {
                return b[0] == 10
                    || (b[0] == 172 && b[1] >= 16 && b[1] <= 31)
                    || (b[0] == 192 && b[1] == 168)
                    || (b[0] == 169 && b[1] == 254)
                    || IsTailscale(a);
            }
            return a.IsIPv6LinkLocal || a.IsIPv6SiteLocal || (b[0] & 0xFE) == 0xFC;
        }
    }
}
