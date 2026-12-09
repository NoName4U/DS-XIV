using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;

namespace DsxivDesktop
{
    /// <summary>One monitor as Sunshine knows it.</summary>
    public sealed class StreamDisplay
    {
        /// <summary>"{632454dc-...}": what Sunshine's output_name takes</summary>
        public string DeviceId;
        /// <summary>"\\.\DISPLAY2": what Windows calls it</summary>
        public string DisplayName;
        /// <summary>the monitor's own name, e.g. "DELL U2719D" (may be empty)</summary>
        public string Friendly;
        public bool Primary;
        /// <summary>switched on and part of the desktop</summary>
        public bool Active;

        /// <summary>"Monitor 2", from "\\.\DISPLAY2" (Windows) or Sunshine's monitor number 1 and "DP-1" (Linux)</summary>
        public string ShortName
        {
            get
            {
                var m = Regex.Match(DisplayName ?? "", @"DISPLAY(\d+)$", RegexOptions.IgnoreCase);
                if (m.Success) return "Monitor " + m.Groups[1].Value;
                if (int.TryParse(DeviceId, out int n)) return "Monitor " + (n + 1) + (string.IsNullOrEmpty(DisplayName) ? "" : " (" + DisplayName + ")");
                return DisplayName ?? "Monitor";
            }
        }
    }

    /// <summary>
    /// Which monitor the stream shows. Sunshine streams Windows' main monitor unless output_name names a display device id.
    /// It lists every display with its id when it starts ("Currently available display devices:" in its log), which is
    /// where the ids come from (the way DS Forever Desktop does it).
    /// </summary>
    public static class Displays
    {
        /// <summary>the monitors in the newest display list of Sunshine's log; empty until Sunshine has written one</summary>
        public static List<StreamDisplay> FromSunshineLog(string logFile)
        {
            try
            {
                if (!File.Exists(logFile)) return new List<StreamDisplay>();
                using (var fs = new FileStream(logFile, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                using (var r = new StreamReader(fs))
                    return Parse(r.ReadToEnd());
            }
            catch (Exception e)
            {
                Log.W("displays: " + e.Message);
                return new List<StreamDisplay>();
            }
        }

        public static List<StreamDisplay> Parse(string log)
        {
            var res = new List<StreamDisplay>();
            if (string.IsNullOrEmpty(log)) return res;
            if (!log.Contains("Currently available display devices:")) return ParseLinux(log);
            const string marker = "Currently available display devices:";
            int at = log.LastIndexOf(marker, StringComparison.Ordinal);
            if (at < 0) return res;
            var lines = log.Substring(at + marker.Length).Replace("\r", "").Split('\n').Skip(1);
            // the JSON runs until the next log line ("[2026-12-08 13:40:39.300]: ...")
            var json = string.Join("\n", lines.TakeWhile(l => !Regex.IsMatch(l, @"^\[\d{4}-\d\d-\d\d ")));
            var parsed = Json.Parse(json.Trim());
            if (!(parsed is object[] arr)) return res;
            foreach (var d in arr.OfType<Dictionary<string, object>>())
            {
                var info = d.TryGetValue("info", out var i) ? i as Dictionary<string, object> : null;
                var id = d.Str("device_id");
                if (string.IsNullOrEmpty(id)) continue;
                res.Add(new StreamDisplay
                {
                    DeviceId = id,
                    DisplayName = d.Str("display_name"),
                    Friendly = d.Str("friendly_name"),
                    Primary = info != null && info.Bool("primary"),
                    Active = info != null,
                });
            }
            return res;
        }

        /// <summary>
        /// Sunshine on Linux lists monitors by number, which is what output_name takes there: KMS capture writes
        /// "Monitor 0 is HDMI-A-1: ..." between "Start of KMS monitor list" and "End of KMS monitor list"; X11 capture writes
        /// "Detected display: DP-1 (id: 0) connected: true". Sunshine streams monitor 0 when none is picked.
        /// </summary>
        static List<StreamDisplay> ParseLinux(string log)
        {
            var res = new List<StreamDisplay>();
            string block = null;
            int start = log.LastIndexOf("Start of KMS monitor list", StringComparison.Ordinal);
            if (start >= 0)
            {
                int end = log.IndexOf("End of KMS monitor list", start, StringComparison.Ordinal);
                block = end > start ? log.Substring(start, end - start) : log.Substring(start);
                foreach (Match m in Regex.Matches(block, @"Monitor (\d+) is ([^\s:]+):?[ \t]*([^\r\n]*)"))
                    Add(res, m.Groups[1].Value, m.Groups[2].Value, m.Groups[3].Value.Trim());
            }
            if (res.Count == 0)
            {
                int det = log.LastIndexOf("Detecting displays", StringComparison.Ordinal);
                var part = det >= 0 ? log.Substring(det) : log;
                foreach (Match m in Regex.Matches(part, @"Detected display: ([^\s(]+) \(id: (\d+)\)[^\r\n]*connected: (true|false)"))
                    if (m.Groups[3].Value == "true") Add(res, m.Groups[2].Value, m.Groups[1].Value, "");
            }
            return res;
        }

        static void Add(List<StreamDisplay> res, string id, string name, string friendly)
        {
            if (res.Any(d => d.DeviceId == id)) return;
            res.Add(new StreamDisplay { DeviceId = id, DisplayName = name, Friendly = friendly, Primary = id == "0", Active = true });
        }

        /// <summary>"\\.\DISPLAYn" of the monitor FFXIV's window is on, or null if it isn't open (or on Linux, where it isn't known)</summary>
        public static string GameMonitor()
        {
            if (!OperatingSystem.IsWindows()) return null;
            try
            {
                foreach (var p in Process.GetProcessesByName(Game.ProcessName))
                {
                    using (p)
                    {
                        var h = p.MainWindowHandle;
                        if (h != IntPtr.Zero) return MonitorName(h);
                    }
                }
            }
            catch (Exception) { }
            return null;
        }

        // the monitor a window is on, without Windows Forms
        static string MonitorName(IntPtr hwnd)
        {
            var mon = MonitorFromWindow(hwnd, 2 /* MONITOR_DEFAULTTONEAREST */);
            var info = new MONITORINFOEX { cbSize = System.Runtime.InteropServices.Marshal.SizeOf<MONITORINFOEX>() };
            return GetMonitorInfo(mon, ref info) ? info.szDevice : null;
        }

        [System.Runtime.InteropServices.DllImport("user32.dll")]
        static extern IntPtr MonitorFromWindow(IntPtr hwnd, uint flags);

        [System.Runtime.InteropServices.DllImport("user32.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
        static extern bool GetMonitorInfo(IntPtr monitor, ref MONITORINFOEX info);

        [System.Runtime.InteropServices.StructLayout(System.Runtime.InteropServices.LayoutKind.Sequential, CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
        struct MONITORINFOEX
        {
            public int cbSize;
            public RECT rcMonitor, rcWork;
            public uint dwFlags;
            [System.Runtime.InteropServices.MarshalAs(System.Runtime.InteropServices.UnmanagedType.ByValTStr, SizeConst = 32)]
            public string szDevice;
        }

        [System.Runtime.InteropServices.StructLayout(System.Runtime.InteropServices.LayoutKind.Sequential)]
        struct RECT { public int Left, Top, Right, Bottom; }
    }
}
