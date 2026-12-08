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
using System.Web.Script.Serialization;

namespace DsxivDesktop
{
    /// <summary>JSON through .NET Framework's own serializer: objects come back as Dictionary&lt;string, object&gt;, arrays as object[].</summary>
    public static class Json
    {
        static readonly JavaScriptSerializer S = new JavaScriptSerializer { MaxJsonLength = 16 * 1024 * 1024 };

        public static string Write(object o) => S.Serialize(o);

        public static Dictionary<string, object> Obj(string text)
        {
            if (string.IsNullOrWhiteSpace(text)) return null;
            try { return S.DeserializeObject(text) as Dictionary<string, object>; }
            catch (Exception) { return null; }
        }

        public static T Read<T>(string text) where T : class
        {
            try { return S.Deserialize<T>(text); }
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
        /// <summary>%LOCALAPPDATA%\DS-XIV: settings, log, and the private Sunshine's files</summary>
        public static string DataDir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DS-XIV");

        public static string AppDir => AppDomain.CurrentDomain.BaseDirectory;

        public static string Exe => System.Reflection.Assembly.GetExecutingAssembly().Location;

        /// <summary>the folder holding the bundled sunshine.exe (sunshine\Sunshine\sunshine.exe in the release zip), or null</summary>
        public static string SunshineDir()
        {
            var root = Path.Combine(AppDir, "sunshine");
            if (!Directory.Exists(root)) return null;
            if (System.IO.File.Exists(Path.Combine(root, "sunshine.exe"))) return root;
            try
            {
                var hit = Directory.GetFiles(root, "sunshine.exe", SearchOption.AllDirectories).FirstOrDefault();
                return hit == null ? null : Path.GetDirectoryName(hit);
            }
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

        public static string Protect(string plain)
        {
            if (string.IsNullOrEmpty(plain)) return "";
            var data = ProtectedData.Protect(Encoding.UTF8.GetBytes(plain), null, DataProtectionScope.CurrentUser);
            return Convert.ToBase64String(data);
        }

        public static string Unprotect(string stored)
        {
            if (string.IsNullOrEmpty(stored)) return "";
            try { return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(stored), null, DataProtectionScope.CurrentUser)); }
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
