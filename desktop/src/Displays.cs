using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using System.Windows.Forms;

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

        /// <summary>"Monitor 2", from "\\.\DISPLAY2"</summary>
        public string ShortName
        {
            get
            {
                var m = Regex.Match(DisplayName ?? "", @"DISPLAY(\d+)$", RegexOptions.IgnoreCase);
                return m.Success ? "Monitor " + m.Groups[1].Value : (DisplayName ?? "Monitor");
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
            const string marker = "Currently available display devices:";
            int at = log.LastIndexOf(marker, StringComparison.Ordinal);
            if (at < 0) return res;
            var lines = log.Substring(at + marker.Length).Replace("\r", "").Split('\n').Skip(1);
            // the JSON runs until the next log line ("[2026-12-08 13:40:39.300]: ...")
            var json = string.Join("\n", lines.TakeWhile(l => !Regex.IsMatch(l, @"^\[\d{4}-\d\d-\d\d ")));
            object parsed;
            try { parsed = new System.Web.Script.Serialization.JavaScriptSerializer().DeserializeObject(json.Trim()); }
            catch (Exception) { return res; }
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

        /// <summary>"\\.\DISPLAYn" of the monitor FFXIV's window is on, or null if it isn't open</summary>
        public static string GameMonitor()
        {
            try
            {
                foreach (var p in Process.GetProcessesByName(Game.ProcessName))
                {
                    using (p)
                    {
                        var h = p.MainWindowHandle;
                        if (h != IntPtr.Zero) return Screen.FromHandle(h).DeviceName;
                    }
                }
            }
            catch (Exception) { }
            return null;
        }
    }
}
