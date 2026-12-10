using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

namespace DsxivDesktop
{
    public sealed class PairedDevice
    {
        public string Name { get; set; }
        /// <summary>SHA-256 of the device's token; the token itself only lives on the device</summary>
        public string TokenHash { get; set; }
        public string Added { get; set; }
        /// <summary>when the device last talked to DS-XIV Desktop (saved at most every half hour)</summary>
        public string LastSeen { get; set; }
    }

    /// <summary>%LOCALAPPDATA%\DS-XIV\settings.json</summary>
    public sealed class Settings
    {
        public const string LaunchSteam = "steam";
        /// <summary>Steam's FFXIV Free Trial: a separate Steam app from the full game</summary>
        public const string LaunchSteamTrial = "steam-trial";
        public const string LaunchXivLauncher = "xivlauncher";
        public const string LaunchOfficial = "official";
        public const string LaunchNone = "none";

        /// <summary>FFXIV's Steam app id: launching it runs whatever Steam's Launch Options say (XIVLauncher included)</summary>
        public const string SteamUri = "steam://rungameid/39210";
        public const string SteamTrialUri = "steam://rungameid/312060";

        public string LaunchMethod { get; set; } = LaunchSteam;
        public string XivLauncherPath { get; set; } = DefaultXivLauncher;
        public string OfficialLauncherPath { get; set; } = DefaultOfficial;
        /// <summary>close FFXIV this many minutes after the last stream ends (0 = never)</summary>
        public int CloseAfterMinutes { get; set; } = 5;
        /// <summary>ask the router to open the ports for streaming from outside the home network (UPnP)</summary>
        public bool AwayFromHome { get; set; } = true;
        /// <summary>"Play anywhere": the embedded Tailscale device (dsxiv-net.exe), so the handheld connects from any network</summary>
        public bool PlayAnywhere { get; set; }
        /// <summary>start DS-XIV Desktop (in the tray) when the computer starts (the name is from when it was Windows-only)</summary>
        public bool StartWithWindows { get; set; }
        /// <summary>Linux: the stream server to run, if not the one on PATH (an AppImage, say). Empty = find it.</summary>
        public string SunshinePath { get; set; } = "";
        /// <summary>look for a newer DS-XIV Desktop on GitHub at start and every few hours</summary>
        public bool CheckForUpdates { get; set; } = true;
        /// <summary>the monitor to stream: a Sunshine display device id, empty = Windows' main monitor</summary>
        public string StreamDisplay { get; set; } = "";
        /// <summary>the private Sunshine's base port (0 = pick one)</summary>
        public int SunshinePort { get; set; }
        public string SunshineUser { get; set; } = "";
        /// <summary>DPAPI-protected (this Windows account only)</summary>
        public string SunshinePassProtected { get; set; } = "";
        /// <summary>the XIV Duo plugin's port, opened on the router with the others so the companion works away from home</summary>
        public int CompanionPort { get; set; } = 11436;
        public List<PairedDevice> Devices { get; set; } = new List<PairedDevice>();

        /// <summary>on Linux, a "flatpak:" path runs that Flatpak (XIVLauncher's recommended install there)</summary>
        public const string FlatpakPrefix = "flatpak:";
        public const string XivLauncherFlatpak = FlatpakPrefix + "dev.goats.xivlauncher";

        public static string DefaultXivLauncher => OperatingSystem.IsWindows()
            ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "XIVLauncher", "XIVLauncher.exe")
            : (Platform.FindOnPath("xivlauncher-core") ?? Platform.FindOnPath("xivlauncher") ?? XivLauncherFlatpak);

        public static string DefaultOfficial => Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
            "SquareEnix", "FINAL FANTASY XIV - A Realm Reborn", "boot", "ffxivboot.exe");

        static string FilePath => Path.Combine(Paths.DataDir, "settings.json");
        static readonly object Gate = new object();

        public static Settings Load()
        {
            Settings s = null;
            try
            {
                if (File.Exists(FilePath)) s = Json.Read<Settings>(File.ReadAllText(FilePath));
            }
            catch (Exception e) { Log.W("settings: " + e.Message); }
            s ??= new Settings();
            s.Devices ??= new List<PairedDevice>();
            if (string.IsNullOrEmpty(s.LaunchMethod) || (s.LaunchMethod == LaunchOfficial && !OperatingSystem.IsWindows())) s.LaunchMethod = LaunchSteam;
            s.SunshinePath ??= "";
            if (string.IsNullOrEmpty(s.XivLauncherPath)) s.XivLauncherPath = DefaultXivLauncher;
            if (string.IsNullOrEmpty(s.OfficialLauncherPath)) s.OfficialLauncherPath = DefaultOfficial;
            if (s.CompanionPort <= 0) s.CompanionPort = 11436;
            if (s.CloseAfterMinutes < 0) s.CloseAfterMinutes = 0;
            return s;
        }

        public void Save()
        {
            lock (Gate)
            {
                try
                {
                    Directory.CreateDirectory(Paths.DataDir);
                    var tmp = FilePath + ".tmp";
                    File.WriteAllText(tmp, Json.Write(this));
                    // Linux: only this user may read it (it holds the stream server's login)
                    if (!OperatingSystem.IsWindows()) File.SetUnixFileMode(tmp, UnixFileMode.UserRead | UnixFileMode.UserWrite);
                    if (File.Exists(FilePath)) File.Replace(tmp, FilePath, null);
                    else File.Move(tmp, FilePath);
                }
                catch (Exception e) { Log.W("settings save: " + e.Message); }
            }
        }

        public bool IsDeviceToken(string token)
        {
            if (string.IsNullOrEmpty(token)) return false;
            var h = Crypto.Sha256(token);
            lock (Gate) return Devices.Any(d => Crypto.Same(d.TokenHash, h));
        }

        /// <summary>a copy of the paired devices, for showing</summary>
        public List<PairedDevice> DeviceList() { lock (Gate) return Devices.ToList(); }

        public PairedDevice DeviceFor(string token)
        {
            if (string.IsNullOrEmpty(token)) return null;
            var h = Crypto.Sha256(token);
            lock (Gate) return Devices.FirstOrDefault(d => Crypto.Same(d.TokenHash, h));
        }

        /// <summary>notes that this device just talked to DS-XIV Desktop</summary>
        public void Seen(string token)
        {
            var d = DeviceFor(token);
            if (d == null) return;
            bool save;
            lock (Gate)
            {
                save = !DateTime.TryParse(d.LastSeen, out var last) || DateTime.Now - last > TimeSpan.FromMinutes(30);
                d.LastSeen = DateTime.Now.ToString("yyyy-MM-dd HH:mm");
            }
            if (save) Save();
        }

        /// <summary>A device pairing again (or another device with the same name) replaces the old entry, so the list shows
        /// each device once: its old token stops working, as its old Sunshine pairing does (see SunshineApi.SubmitPin).</summary>
        public void AddDevice(string name, string token)
        {
            name = string.IsNullOrWhiteSpace(name) ? "Device" : name.Trim();
            lock (Gate)
            {
                int removed = Devices.RemoveAll(d => string.Equals(d.Name, name, StringComparison.OrdinalIgnoreCase));
                if (removed > 0) Log.I(name + " paired again: replaced its old entry");
                Devices.Add(new PairedDevice
                {
                    Name = name,
                    TokenHash = Crypto.Sha256(token),
                    Added = DateTime.Now.ToString("yyyy-MM-dd HH:mm"),
                });
            }
            Save();
        }

        public bool ForgetDevice(PairedDevice device)
        {
            bool removed;
            lock (Gate) removed = Devices.Remove(device);
            if (removed) Save();
            return removed;
        }

        public void ForgetDevices()
        {
            lock (Gate) Devices.Clear();
            Save();
        }

        public void ApplyStartWithWindows() => Platform.ApplyAutostart(StartWithWindows);
    }
}
