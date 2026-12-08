using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace DsxivDesktop
{
    public static class Program
    {
        [STAThread]
        public static int Main(string[] args)
        {
            // "--event NAME": sent by Sunshine's app commands (stream-start, stream-stop, launch) to the running copy, then exit
            int ev = Array.IndexOf(args, "--event");
            if (ev >= 0) return SendEvent(ev + 1 < args.Length ? args[ev + 1] : "") ? 0 : 1;

            // "--wait-pid N": started by an update; wait for the old copy to exit before taking over
            int wp = Array.IndexOf(args, "--wait-pid");
            if (wp >= 0 && wp + 1 < args.Length && int.TryParse(args[wp + 1], out int oldPid))
            {
                try { using (var old = System.Diagnostics.Process.GetProcessById(oldPid)) old.WaitForExit(60000); }
                catch (ArgumentException) { } // already gone
            }

            using (var single = new Mutex(true, "DSXIV-Desktop-Instance", out bool first))
            {
                if (!first)
                {
                    SendEvent("show");
                    return 0;
                }
                Updater.CleanUp();
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                var core = new Core();
                try { core.Start(); }
                catch (Exception e)
                {
                    Log.W("start: " + e);
                    MessageBox.Show("DS-XIV Desktop couldn't start: " + e.Message, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Error);
                    return 1;
                }
                Application.Run(new TrayContext(core, showWindow: !args.Contains("--tray"), updated: args.Contains("--updated")));
                core.Dispose();
            }
            return 0;
        }

        static bool SendEvent(string name)
        {
            try
            {
                using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(5) })
                {
                    var body = new StringContent(Json.Write(new System.Collections.Generic.Dictionary<string, object> { ["event"] = name }),
                        Encoding.UTF8, "application/json");
                    using (var r = http.PostAsync("http://127.0.0.1:" + BridgeServer.Port + "/api/event", body).GetAwaiter().GetResult())
                        return r.IsSuccessStatusCode;
                }
            }
            catch (Exception) { return false; }
        }
    }

    /// <summary>The tray icon: DS-XIV Desktop keeps running there when its window is closed.</summary>
    public sealed class TrayContext : ApplicationContext
    {
        readonly Core core;
        readonly NotifyIcon tray;
        readonly MainForm form;

        public TrayContext(Core core, bool showWindow, bool updated = false)
        {
            this.core = core;
            form = new MainForm(core);
            form.InstallUpdate += InstallUpdate;
            var menu = new ContextMenuStrip();
            menu.Items.Add("Open DS-XIV Desktop", null, (s, e) => ShowForm());
            menu.Items.Add("Start FFXIV", null, (s, e) => core.Game.Launch());
            menu.Items.Add("Close FFXIV", null, (s, e) => core.Game.Close());
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("Quit (stops streaming)", null, (s, e) => Quit());
            tray = new NotifyIcon { Icon = MakeIcon(), Text = "DS-XIV Desktop", ContextMenuStrip = menu, Visible = true };
            tray.DoubleClick += (s, e) => ShowForm();
            core.ShowRequested += () =>
            {
                try { form.BeginInvoke((Action)ShowForm); } catch (Exception) { }
            };
            // the window's handle must exist for BeginInvoke even while it's hidden
            var _ = form.Handle;
            core.UpdateFound += u =>
            {
                try
                {
                    form.BeginInvoke((Action)(() => tray.ShowBalloonTip(8000, "DS-XIV Desktop " + u.Version + " is available",
                        "Open DS-XIV Desktop and click Update now.", ToolTipIcon.Info)));
                }
                catch (Exception) { }
            };
            tray.BalloonTipClicked += (s, e) => ShowForm();
            if (showWindow) ShowForm();
            if (updated) tray.ShowBalloonTip(6000, "DS-XIV Desktop updated", "Now running version " + Core.Version + ".", ToolTipIcon.Info);
        }

        /// <summary>
        /// The files are already downloaded and checked (in newRoot). Stops everything, swaps the files,
        /// then starts the new copy and exits. If the swap fails the old files are back, and the old copy is started again.
        /// </summary>
        void InstallUpdate(string newRoot)
        {
            bool visible = form.Visible;
            core.Dispose(); // stops Sunshine, the link and discovery so their files and ports are free
            string error = null;
            try { Updater.Install(newRoot); }
            catch (Exception e) { error = e.Message; Log.W("update install: " + e); }
            if (error != null)
                MessageBox.Show("The update couldn't be installed, so DS-XIV Desktop stays at version " + Core.Version + ".\n\n" + error,
                    "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            try { Updater.Relaunch(visible); }
            catch (Exception e)
            {
                Log.W("relaunch: " + e.Message);
                MessageBox.Show("Start DS-XIV Desktop again: " + e.Message, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
            tray.Visible = false;
            tray.Dispose();
            ExitThread();
        }

        void ShowForm()
        {
            form.Show();
            if (form.WindowState == FormWindowState.Minimized) form.WindowState = FormWindowState.Normal;
            form.Activate();
        }

        void Quit()
        {
            tray.Visible = false;
            tray.Dispose();
            core.Dispose();
            ExitThread();
        }

        /// <summary>The app's icon, drawn rather than shipped: a rounded dark square with "XIV".</summary>
        public static Icon MakeIcon()
        {
            using (var bmp = new Bitmap(64, 64))
            {
                using (var g = Graphics.FromImage(bmp))
                {
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAliasGridFit;
                    g.Clear(Color.Transparent);
                    using (var path = new GraphicsPath())
                    {
                        int r = 14;
                        path.AddArc(0, 0, r, r, 180, 90);
                        path.AddArc(63 - r, 0, r, r, 270, 90);
                        path.AddArc(63 - r, 63 - r, r, r, 0, 90);
                        path.AddArc(0, 63 - r, r, r, 90, 90);
                        path.CloseFigure();
                        using (var b = new SolidBrush(Color.FromArgb(28, 40, 78))) g.FillPath(b, path);
                    }
                    using (var f = new Font("Segoe UI", 20f, FontStyle.Bold, GraphicsUnit.Pixel))
                    using (var b = new SolidBrush(Color.FromArgb(235, 210, 140)))
                    {
                        var size = g.MeasureString("XIV", f);
                        g.DrawString("XIV", f, b, (64 - size.Width) / 2, (64 - size.Height) / 2);
                    }
                }
                IntPtr h = bmp.GetHicon();
                try { return (Icon)Icon.FromHandle(h).Clone(); }
                finally { DestroyIcon(h); }
            }
        }

        [DllImport("user32.dll")]
        static extern bool DestroyIcon(IntPtr handle);
    }
}
