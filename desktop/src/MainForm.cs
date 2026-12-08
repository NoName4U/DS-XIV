using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;

namespace DsxivDesktop
{
    /// <summary>The one window: the pairing code, what's running, and the few settings.</summary>
    public sealed class MainForm : Form
    {
        readonly Core core;
        readonly Label code, codeHint, devices;
        readonly Label sunshine, pad, game, away, addresses, bridge;
        readonly LinkLabel padLink;
        readonly ComboBox launch;
        readonly TextBox path;
        readonly Button browse;
        readonly NumericUpDown closeAfter;
        readonly CheckBox awayBox, startBox, updatesBox;
        readonly Label updateLine;
        readonly Button updateNow, checkNow;
        readonly LinkLabel whatsNew;
        bool updating;

        /// <summary>the update is downloaded and unpacked in this folder: stop everything, swap the files and restart</summary>
        public event Action<string> InstallUpdate;
        bool loading;

        static readonly (string Key, string Label)[] LaunchChoices =
        {
            (Settings.LaunchSteam, "Steam (Steam counts your hours; its Launch Options apply)"),
            (Settings.LaunchXivLauncher, "XIVLauncher"),
            (Settings.LaunchOfficial, "The official launcher"),
            (Settings.LaunchNone, "Don't start it (I start FFXIV myself)"),
        };

        public MainForm(Core core)
        {
            this.core = core;
            Text = "DS-XIV Desktop " + Core.Version;
            Icon = TrayContext.MakeIcon();
            Font = new Font("Segoe UI", 9.5f);
            StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.Dpi;
            FormBorderStyle = FormBorderStyle.FixedSingle;
            MaximizeBox = false;
            ClientSize = new Size(560, 780);
            BackColor = Color.White;

            var root = new FlowLayoutPanel
            {
                Dock = DockStyle.Fill,
                FlowDirection = FlowDirection.TopDown,
                WrapContents = false,
                AutoScroll = true,
                Padding = new Padding(14),
            };
            Controls.Add(root);
            int w = 520;

            // ---- pairing ----
            var pairBox = Group("Pair the handheld", w);
            var pair = Stack(pairBox);
            code = new Label { AutoSize = true, Font = new Font("Segoe UI", 30f, FontStyle.Bold), ForeColor = Color.FromArgb(40, 60, 110) };
            codeHint = Text2("", w - 30);
            var codeButtons = Row();
            codeButtons.Controls.Add(Btn("New code", (s, e) => core.NewCode()));
            codeButtons.Controls.Add(Btn("Forget all devices", (s, e) =>
            {
                if (MessageBox.Show(this, "Unpair every device? They'll need a new code to connect again.", "DS-XIV Desktop",
                        MessageBoxButtons.OKCancel, MessageBoxIcon.Question) == DialogResult.OK)
                {
                    core.Settings.ForgetDevices();
                    Refresh2();
                }
            }));
            devices = Text2("", w - 30);
            pair.Controls.Add(Text2("In DS-XIV on the handheld: Settings > DS-XIV companion > DS-XIV Desktop: pair with a code, then type:", w - 30));
            pair.Controls.Add(code);
            pair.Controls.Add(codeHint);
            pair.Controls.Add(codeButtons);
            pair.Controls.Add(devices);
            root.Controls.Add(pairBox);

            // ---- updating ----

        async void DoUpdate()
        {
            var u = core.Update;
            if (u == null || updating) return;
            if (!Updater.CanWriteAppDir(out var err))
            {
                MessageBox.Show(this, err, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                return;
            }
            if (core.Game != null && Game.Running && MessageBox.Show(this,
                    "Updating stops streaming for a moment (FFXIV keeps running). Update now?", "DS-XIV Desktop",
                    MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK)
                return;

            updating = true;
            updateNow.Enabled = checkNow.Enabled = false;
            updateLine.Text = "Downloading version " + u.Version + "...";
            try
            {
                var progress = new Progress<int>(p => updateLine.Text = "Downloading version " + u.Version + "... " + p + "%");
                var root = await Updater.DownloadAsync(u, progress);
                updateLine.Text = "Installing version " + u.Version + ". DS-XIV Desktop restarts by itself.";
                updateLine.Refresh();
                InstallUpdate?.Invoke(root);
            }
            catch (Exception e)
            {
                Log.W("update download: " + e);
                updating = false;
                updateNow.Enabled = checkNow.Enabled = true;
                Refresh2();
                MessageBox.Show(this, "The update couldn't be downloaded: " + e.Message, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
        }

        // ---- status ----
            var statusBox = Group("Status", w);
            var status = Stack(statusBox);
            sunshine = Text2("", w - 30);
            pad = Text2("", w - 30);
            padLink = new LinkLabel { AutoSize = true, Text = "Get the ViGEmBus driver", Visible = false };
            padLink.LinkClicked += (s, e) => Open("https://github.com/nefarius/ViGEmBus/releases/latest");
            game = Text2("", w - 30);
            away = Text2("", w - 30);
            addresses = Text2("", w - 30);
            bridge = Text2("", w - 30);
            foreach (var c in new Control[] { sunshine, pad, padLink, game, away, addresses, bridge }) status.Controls.Add(c);
            root.Controls.Add(statusBox);

            // ---- settings ----
            var setBox = Group("Settings", w);
            var set = Stack(setBox);
            set.Controls.Add(Text2("Start FFXIV with", w - 30));
            launch = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, Width = w - 40 };
            foreach (var c in LaunchChoices) launch.Items.Add(c.Label);
            launch.SelectedIndexChanged += (s, e) => { UpdatePathRow(); Save(false); };
            set.Controls.Add(launch);
            var pathRow = Row();
            path = new TextBox { Width = w - 140 };
            path.Leave += (s, e) => Save(false);
            browse = Btn("Browse...", (s, e) => Browse());
            pathRow.Controls.Add(path);
            pathRow.Controls.Add(browse);
            set.Controls.Add(pathRow);

            var closeRow = Row();
            closeRow.Controls.Add(new Label { AutoSize = true, Text = "Close FFXIV", Margin = new Padding(0, 6, 4, 0) });
            closeAfter = new NumericUpDown { Minimum = 0, Maximum = 240, Width = 60 };
            closeAfter.ValueChanged += (s, e) => Save(false);
            closeRow.Controls.Add(closeAfter);
            closeRow.Controls.Add(new Label { AutoSize = true, Text = "minutes after the stream ends (0 = never)", Margin = new Padding(4, 6, 0, 0) });
            set.Controls.Add(closeRow);

            awayBox = new CheckBox { AutoSize = true, Text = "Play away from home (asks the router to open DS-XIV's ports)" };
            awayBox.CheckedChanged += (s, e) => Save(true);
            set.Controls.Add(awayBox);
            startBox = new CheckBox { AutoSize = true, Text = "Start DS-XIV Desktop with Windows" };
            startBox.CheckedChanged += (s, e) => Save(false);
            set.Controls.Add(startBox);
            root.Controls.Add(setBox);

            // ---- updates ----
            var updBox = Group("Updates", w);
            var upd = Stack(updBox);
            updateLine = Text2("", w - 30);
            upd.Controls.Add(updateLine);
            var updButtons = Row();
            updateNow = Btn("Update now", (s, e) => DoUpdate());
            updateNow.Visible = false;
            checkNow = Btn("Check for updates", (s, e) => core.CheckForUpdates());
            whatsNew = new LinkLabel { AutoSize = true, Text = "What's new", Margin = new Padding(4, 9, 0, 0) };
            whatsNew.LinkClicked += (s, e) => Open(core.Update?.PageUrl ?? Updater.ReleasesPage);
            updButtons.Controls.Add(updateNow);
            updButtons.Controls.Add(checkNow);
            updButtons.Controls.Add(whatsNew);
            upd.Controls.Add(updButtons);
            updatesBox = new CheckBox { AutoSize = true, Text = "Check for updates automatically" };
            updatesBox.CheckedChanged += (s, e) => Save(false);
            upd.Controls.Add(updatesBox);
            upd.Controls.Add(Text2("Updating keeps your settings and paired devices. The phone or handheld app updates from its own Settings.", w - 30));
            root.Controls.Add(updBox);

            var bottom = Row();
            bottom.Controls.Add(Btn("Start FFXIV now", (s, e) => core.Game.Launch()));
            bottom.Controls.Add(Btn("Close FFXIV now", (s, e) => core.Game.Close()));
            bottom.Controls.Add(Btn("Open log folder", (s, e) => Open(Paths.DataDir)));
            root.Controls.Add(bottom);

            LoadSettings();
            Refresh2();
            core.Changed += OnCoreChanged;
            FormClosing += (s, e) =>
            {
                if (e.CloseReason == CloseReason.UserClosing) { e.Cancel = true; Hide(); } // keeps running in the tray
            };
        }

        // ---- layout helpers ----

        static GroupBox Group(string title, int width) =>
            new GroupBox { Text = title, Width = width, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, Padding = new Padding(10), Margin = new Padding(0, 0, 0, 10) };

        static FlowLayoutPanel Stack(Control parent)
        {
            var p = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, Dock = DockStyle.Fill };
            parent.Controls.Add(p);
            return p;
        }

        static FlowLayoutPanel Row() =>
            new FlowLayoutPanel { FlowDirection = FlowDirection.LeftToRight, WrapContents = false, AutoSize = true, Margin = new Padding(0, 2, 0, 2) };

        static Label Text2(string text, int width) =>
            new Label { AutoSize = true, MaximumSize = new Size(width, 0), Text = text, Margin = new Padding(0, 3, 0, 3) };

        static Button Btn(string text, EventHandler click)
        {
            var b = new Button { Text = text, AutoSize = true, Margin = new Padding(0, 4, 8, 4) };
            b.Click += click;
            return b;
        }

        static void Open(string target)
        {
            try { Process.Start(new ProcessStartInfo(target) { UseShellExecute = true })?.Dispose(); }
            catch (Exception) { }
        }

        // ---- settings ----

        void LoadSettings()
        {
            loading = true;
            var s = core.Settings;
            int i = Array.FindIndex(LaunchChoices, c => c.Key == s.LaunchMethod);
            launch.SelectedIndex = i < 0 ? 0 : i;
            closeAfter.Value = Math.Min(240, Math.Max(0, s.CloseAfterMinutes));
            awayBox.Checked = s.AwayFromHome;
            startBox.Checked = s.StartWithWindows;
            updatesBox.Checked = s.CheckForUpdates;
            UpdatePathRow();
            loading = false;
        }

        string SelectedLaunch => LaunchChoices[Math.Max(0, launch.SelectedIndex)].Key;

        void UpdatePathRow()
        {
            var key = SelectedLaunch;
            bool needsPath = key == Settings.LaunchXivLauncher || key == Settings.LaunchOfficial;
            path.Enabled = browse.Enabled = needsPath;
            bool was = loading;
            loading = true;
            path.Text = key == Settings.LaunchXivLauncher ? core.Settings.XivLauncherPath
                      : key == Settings.LaunchOfficial ? core.Settings.OfficialLauncherPath
                      : key == Settings.LaunchSteam ? Settings.SteamUri : "";
            loading = was;
        }

        void Browse()
        {
            using (var d = new OpenFileDialog { Filter = "Programs (*.exe)|*.exe", FileName = path.Text })
            {
                try { if (File.Exists(path.Text)) d.InitialDirectory = Path.GetDirectoryName(path.Text); } catch (Exception) { }
                if (d.ShowDialog(this) == DialogResult.OK) { path.Text = d.FileName; Save(false); }
            }
        }

        void Save(bool awayChanged)
        {
            if (loading) return;
            var s = core.Settings;
            s.LaunchMethod = SelectedLaunch;
            if (s.LaunchMethod == Settings.LaunchXivLauncher && path.Text.Length > 0) s.XivLauncherPath = path.Text.Trim();
            if (s.LaunchMethod == Settings.LaunchOfficial && path.Text.Length > 0) s.OfficialLauncherPath = path.Text.Trim();
            s.CloseAfterMinutes = (int)closeAfter.Value;
            bool restart = awayChanged && s.AwayFromHome != awayBox.Checked;
            s.AwayFromHome = awayBox.Checked;
            s.StartWithWindows = startBox.Checked;
            s.CheckForUpdates = updatesBox.Checked;
            core.SettingsChanged(restart);
        }

        // ---- updating ----

        async void DoUpdate()
        {
            var u = core.Update;
            if (u == null || updating) return;
            if (!Updater.CanWriteAppDir(out var err))
            {
                MessageBox.Show(this, err, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                return;
            }
            if (core.Game != null && Game.Running && MessageBox.Show(this,
                    "Updating stops streaming for a moment (FFXIV keeps running). Update now?", "DS-XIV Desktop",
                    MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK)
                return;

            updating = true;
            updateNow.Enabled = checkNow.Enabled = false;
            updateLine.Text = "Downloading version " + u.Version + "...";
            try
            {
                var progress = new Progress<int>(p => updateLine.Text = "Downloading version " + u.Version + "... " + p + "%");
                var root = await Updater.DownloadAsync(u, progress);
                updateLine.Text = "Installing version " + u.Version + ". DS-XIV Desktop restarts by itself.";
                updateLine.Refresh();
                InstallUpdate?.Invoke(root);
            }
            catch (Exception e)
            {
                Log.W("update download: " + e);
                updating = false;
                updateNow.Enabled = checkNow.Enabled = true;
                Refresh2();
                MessageBox.Show(this, "The update couldn't be downloaded: " + e.Message, "DS-XIV Desktop", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
        }

        // ---- status ----

        void OnCoreChanged()
        {
            if (!IsHandleCreated || IsDisposed) return;
            try { BeginInvoke((Action)Refresh2); } catch (Exception) { }
        }

        void Refresh2()
        {
            var left = core.CodeTimeLeft;
            code.Text = core.PairCode == null ? "------" : core.PairCode.Substring(0, 3) + " " + core.PairCode.Substring(3);
            codeHint.Text = "Changes in " + Math.Max(0, (int)Math.Ceiling(left.TotalMinutes)) + " min, or after a device pairs.";
            int n = core.Settings.Devices.Count;
            devices.Text = n == 0 ? "No devices paired yet."
                : "Paired: " + string.Join(", ", core.Settings.Devices.Select(d => d.Name));

            sunshine.Text = "Streaming (Sunshine, port " + core.SunshinePort + "): " + (core.Sunshine?.Status ?? "-");
            var p = Core.PadDriver;
            pad.Text = "Controller driver (ViGEmBus): " + (p == "ok" ? "installed" : p == "missing"
                ? "MISSING. The handheld's controller won't work in game until it's installed." : "couldn't check");
            padLink.Visible = p == "missing";
            game.Text = "FFXIV: " + (Game.Running ? "running" : "not running")
                      + (string.IsNullOrEmpty(core.Game.Status) ? "" : " (" + core.Game.Status + ")");
            away.Text = "Away from home: " + (core.Settings.AwayFromHome ? core.Upnp.Status : "off");
            var lan = NetInfo.LanAddresses();
            var ts = NetInfo.TailscaleAddress();
            addresses.Text = "This PC: " + (lan.Count > 0 ? string.Join(", ", lan) : "no network")
                           + (ts != null ? "   Tailscale: " + ts : "");
            bridge.Text = "DS-XIV link: " + core.BridgeStatus;

            if (!updating)
            {
                updateLine.Text = "This is version " + Core.Version + ": " + core.UpdateStatus + ".";
                updateNow.Visible = core.Update != null;
                if (core.Update != null) updateNow.Text = "Update to " + core.Update.Version;
            }
        }
    }
}
