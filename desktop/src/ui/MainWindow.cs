using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Shapes;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Platform.Storage;
using Avalonia.Threading;

namespace DsxivDesktop.Ui
{
    /// <summary>
    /// DS-XIV Desktop's window: a sidebar with the logo and four pages (Home: pairing and status; Play anywhere; Settings;
    /// Updates). It only shows <see cref="Core"/>'s state and passes on what's clicked.
    /// </summary>
    public sealed class MainWindow : Window
    {
        readonly Core core;
        /// <summary>the update is downloaded and unpacked in this folder: stop everything, swap the files and restart</summary>
        public event Action<string> InstallUpdate;

        readonly Dictionary<string, Control> pages = new Dictionary<string, Control>();
        readonly Dictionary<string, Button> navButtons = new Dictionary<string, Button>();
        readonly ContentControl pageHost = new ContentControl();
        readonly Border notice = new Border { IsVisible = false, CornerRadius = new CornerRadius(10), Padding = new Thickness(16, 10), Margin = new Thickness(0, 0, 0, 16) };
        readonly TextBlock noticeText = new TextBlock { FontSize = 13 };
        string currentPage;
        bool loading, updating, refreshQueued;

        static IBrush R(string key) => Application.Current.TryGetResource(key, Application.Current.ActualThemeVariant, out var v) ? (IBrush)v : Brushes.White;

        public MainWindow(Core core)
        {
            this.core = core;
            Title = "DS-XIV Desktop";
            Icon = App.Icon();
            Width = 1000;
            Height = 700;
            MinWidth = 820;
            MinHeight = 560;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;

            var root = new Grid { ColumnDefinitions = new ColumnDefinitions("232,*") };
            root.Children.Add(Sidebar());
            var right = new DockPanel { Margin = new Thickness(36, 30, 36, 0) };
            notice.Child = noticeText;
            DockPanel.SetDock(notice, Dock.Top);
            right.Children.Add(notice);
            pageHost.Margin = new Thickness(0, 0, 18, 30);
            right.Children.Add(new ScrollViewer { Content = pageHost });
            Grid.SetColumn(right, 1);
            root.Children.Add(right);
            Content = root;

            pages["home"] = HomePage();
            pages["anywhere"] = AnywherePage();
            pages["settings"] = SettingsPage();
            pages["updates"] = UpdatesPage();
            Show("home");

            LoadSettings();
            Refresh();
            core.Changed += QueueRefresh;
            DispatcherTimer.Run(() => { Refresh(); return true; }, TimeSpan.FromSeconds(1));

            Closing += (s, e) =>
            {
                // closing the window keeps DS-XIV Desktop running in the tray, where there is one
                if (!(Application.Current is App app) || app.Quitting) return;
                // logging out or shutting down: never stand in the way (KDE says "logout canceled by DS-XIV Desktop")
                if (e.CloseReason == WindowCloseReason.OSShutdown || e.CloseReason == WindowCloseReason.ApplicationShutdown)
                {
                    app.EndingSession();
                    return;
                }
                if (app.HasTray) { e.Cancel = true; Hide(); }
                else app.Quit();
            };
        }

        void QueueRefresh()
        {
            if (refreshQueued) return;
            refreshQueued = true;
            Dispatcher.UIThread.Post(() => { refreshQueued = false; Refresh(); });
        }

        /// <summary>a line at the top of the window (an update finished, say)</summary>
        public void Notice(string text, bool warn = false)
        {
            noticeText.Text = text;
            notice.Background = warn ? new SolidColorBrush(Color.Parse("#2A2010")) : new SolidColorBrush(Color.Parse("#0F2433"));
            notice.BorderBrush = warn ? R("Warn") : R("AccentDeep");
            notice.BorderThickness = new Thickness(1);
            notice.IsVisible = true;
        }

        // ---------------------------------------------------------------- layout helpers

        static TextBlock T(string text, string cls = null, double size = 0)
        {
            var t = new TextBlock { Text = text };
            if (cls != null) foreach (var c in cls.Split(' ')) t.Classes.Add(c);
            if (size > 0) t.FontSize = size;
            return t;
        }

        static Border Card(params Control[] children)
        {
            var s = new StackPanel { Spacing = 10 };
            foreach (var c in children) if (c != null) s.Children.Add(c);
            return new Border { Classes = { "card" }, Child = s };
        }

        static StackPanel Row(double spacing = 10, params Control[] children)
        {
            var s = new StackPanel { Orientation = Orientation.Horizontal, Spacing = spacing };
            foreach (var c in children) if (c != null) s.Children.Add(c);
            return s;
        }

        static Button B(string text, Action click, string cls = null)
        {
            var b = new Button { Content = text };
            if (cls != null) foreach (var c in cls.Split(' ')) b.Classes.Add(c);
            b.Click += (s, e) => click();
            return b;
        }

        static Control PageHeader(string title, string subtitle, Control right = null)
        {
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(0, 0, 0, 22) };
            var left = new StackPanel { Spacing = 4 };
            left.Children.Add(T(title, "h1"));
            if (subtitle != null) left.Children.Add(T(subtitle, "muted", 14));
            g.Children.Add(left);
            if (right != null)
            {
                right.VerticalAlignment = VerticalAlignment.Center;
                Grid.SetColumn(right, 1);
                g.Children.Add(right);
            }
            return g;
        }

        /// <summary>a status line: a colored dot, a title, a detail, and room for a button</summary>
        sealed class StatusLine
        {
            public readonly Grid View = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), Margin = new Thickness(0, 4) };
            readonly Ellipse dot = new Ellipse { Width = 10, Height = 10, Margin = new Thickness(2, 5, 14, 0), VerticalAlignment = VerticalAlignment.Top };
            readonly TextBlock detail = T("", "muted");
            public readonly StackPanel Actions = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) };

            public StatusLine(string title)
            {
                View.Children.Add(dot);
                var text = new StackPanel { Spacing = 2 };
                text.Children.Add(T(title, null, 14));
                text.Children.Add(detail);
                Grid.SetColumn(text, 1);
                View.Children.Add(text);
                Grid.SetColumn(Actions, 2);
                View.Children.Add(Actions);
            }

            /// <summary>state: "good", "warn", "bad" or "off"</summary>
            public void Set(string state, string text)
            {
                dot.Fill = state == "good" ? R("Good") : state == "warn" ? R("Warn") : state == "bad" ? R("Bad") : new SolidColorBrush(Color.Parse("#3A4654"));
                detail.Text = text;
            }
        }

        static Control Divider() => new Border { Height = 1, Background = R("CardEdge"), Margin = new Thickness(0, 4) };

        // ---------------------------------------------------------------- sidebar

        Control Sidebar()
        {
            var side = new DockPanel { Background = R("Side") };
            var top = new StackPanel { Margin = new Thickness(20, 26, 20, 0), Spacing = 4 };
            using (var s = AssetLoader.Open(new Uri("avares://DSXIVDesktop/assets/lockup.png")))
                top.Children.Add(new Image { Source = new Bitmap(s), Width = 168, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(4, 0, 0, 6) });
            top.Children.Add(T("DESKTOP", "label", 10));
            var nav = new StackPanel { Spacing = 4, Margin = new Thickness(0, 26, 0, 0) };
            foreach (var (key, text) in new[] { ("home", "Home"), ("anywhere", "Play anywhere"), ("settings", "Settings"), ("updates", "Updates") })
            {
                var b = B(text, () => Show(key), "nav");
                navButtons[key] = b;
                nav.Children.Add(b);
            }
            top.Children.Add(nav);
            DockPanel.SetDock(top, Dock.Top);
            side.Children.Add(top);

            var bottom = new StackPanel { Margin = new Thickness(20, 0, 20, 22), Spacing = 8, VerticalAlignment = VerticalAlignment.Bottom };
            bottom.Children.Add(T("Version " + Core.Version + " · " + Platform.Name, "muted", 12));
            var logs = B("Open log folder", () => Platform.Open(Paths.DataDir), "nav");
            logs.Padding = new Thickness(0, 4);
            logs.FontSize = 12;
            bottom.Children.Add(logs);
            DockPanel.SetDock(bottom, Dock.Bottom);
            side.Children.Add(bottom);
            side.Children.Add(new Panel());
            return side;
        }

        void Show(string key)
        {
            currentPage = key;
            pageHost.Content = pages[key];
            foreach (var kv in navButtons)
            {
                if (kv.Key == key) kv.Value.Classes.Add("on");
                else kv.Value.Classes.Remove("on");
            }
            Refresh();
        }

        // ---------------------------------------------------------------- home

        TextBlock code, codeHint;
        StackPanel devices;
        string devicesShown;
        ProgressBar codeBar;
        StatusLine stStream, stPad, stGame, stAnywhere, stLink, stOtp, stMonitor, stDuo;
        Button duoHow;
        Button padFix, linkFix;
        Border hint;
        TextBlock hintText;

        Control HomePage()
        {
            var page = new StackPanel { Spacing = 16 };
            page.Children.Add(PageHeader("Home", "DS-XIV Desktop streams FFXIV from this PC to the DS-XIV app.",
                Row(10, B("Start FFXIV", () => core.Game.Launch(), "primary"), B("Close FFXIV", () => core.Game.Close()))));

            hintText = new TextBlock { FontSize = 13 };
            hint = new Border { IsVisible = false, CornerRadius = new CornerRadius(10), Padding = new Thickness(16, 12), Background = new SolidColorBrush(Color.Parse("#2A2010")), BorderBrush = R("Warn"), BorderThickness = new Thickness(1), Child = hintText };
            page.Children.Add(hint);

            var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("5*,16,6*") };

            // pairing
            code = new TextBlock { FontSize = 52, FontWeight = FontWeight.Bold, Foreground = R("Accent"), LetterSpacing = 4, Margin = new Thickness(0, 6, 0, 0) };
            codeHint = T("", "muted");
            codeBar = new ProgressBar { Minimum = 0, Maximum = 600 };
            devices = new StackPanel { Spacing = 8 };
            var pair = Card(
                T("PAIR A DEVICE", "label"),
                T("In the DS-XIV app: Settings → DS-XIV Desktop → Pair, on the same Wi-Fi as this PC. Type:", "muted"),
                code, codeBar, codeHint,
                Row(10, B("New code", () => core.NewCode()), B("Forget all devices", ForgetDevices, "danger")),
                Divider(),
                devices);
            pair.VerticalAlignment = VerticalAlignment.Top;
            grid.Children.Add(pair);

            // status
            stStream = new StatusLine("Stream server");
            stPad = new StatusLine("Controller");
            stGame = new StatusLine("FFXIV");
            stAnywhere = new StatusLine("Play anywhere");
            stLink = new StatusLine("DS-XIV link");
            stOtp = new StatusLine("One-time password");
            stMonitor = new StatusLine("Monitor");
            stDuo = new StatusLine("Companion (XIV Duo plugin)");
            duoHow = B("How to set up", () => Platform.Open(XivDuo.GuideUrl), "primary");
            duoHow.IsVisible = false;
            stDuo.Actions.Children.Add(duoHow);
            padFix = B(Platform.IsWindows ? "Install driver" : "Fix", FixPad, "primary");
            linkFix = B("Fix", FixFirewall, "primary");
            linkFix.IsVisible = false;
            stLink.Actions.Children.Add(linkFix);
            padFix.IsVisible = false;
            stPad.Actions.Children.Add(padFix);
            var status = Card(T("STATUS", "label"), stStream.View, stPad.View, stGame.View, stDuo.View, stAnywhere.View, stMonitor.View, stOtp.View, stLink.View);
            Grid.SetColumn(status, 2);
            grid.Children.Add(status);
            page.Children.Add(grid);
            return page;
        }

        /// <summary>the paired devices, each with when it was last used and a Forget button (rebuilt only when they change)</summary>
        void RefreshDevices()
        {
            var list = core.Settings.DeviceList();
            var shown = string.Join("|", list.Select(d => d.TokenHash + d.LastSeen));
            if (shown == devicesShown) return;
            devicesShown = shown;
            devices.Children.Clear();
            if (list.Count == 0) { devices.Children.Add(T("No devices paired yet.", "muted")); return; }
            devices.Children.Add(T("PAIRED", "label"));
            foreach (var d in list)
            {
                var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
                var info = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
                info.Children.Add(T(d.Name, null, 14));
                info.Children.Add(T(string.IsNullOrEmpty(d.LastSeen) ? "Paired " + When(d.Added) + ", not used since"
                    : "Last used " + When(d.LastSeen), "muted", 12));
                g.Children.Add(info);
                var dev = d;
                var forget = B("Forget", () => ForgetDevice(dev));
                Grid.SetColumn(forget, 1);
                g.Children.Add(forget);
                devices.Children.Add(g);
            }
        }

        static string When(string stamp)
        {
            if (!DateTime.TryParse(stamp, out var t)) return "some time ago";
            var days = (DateTime.Today - t.Date).Days;
            return days == 0 ? "today " + t.ToString("HH:mm") : days == 1 ? "yesterday" : days < 7 ? days + " days ago" : t.ToString("yyyy-MM-dd");
        }

        async void ForgetDevice(PairedDevice d)
        {
            if (await Dialogs.Confirm(this, "Forget " + d.Name + "?", d.Name + " will need a new code to connect again.", "Forget", danger: true))
            {
                await core.ForgetDevice(d);
                Refresh();
            }
        }

        async void ForgetDevices()
        {
            if (await Dialogs.Confirm(this, "Forget all devices?", "Every paired device will need a new code to connect again.", "Forget all", danger: true))
            {
                await core.ForgetAllDevices();
                Refresh();
            }
        }

        async void FixFirewall()
        {
            linkFix.IsEnabled = false;
            if (lxFirewallFix != null) lxFirewallFix.IsEnabled = false;
            var err = await core.FixFirewall();
            linkFix.IsEnabled = true;
            if (lxFirewallFix != null) lxFirewallFix.IsEnabled = true;
            if (err != null) await Dialogs.Alert(this, "The firewall couldn't be opened", err
                + "\n\nOn the Steam Deck, set a password first: open Konsole and type passwd.");
            Refresh();
        }

        async void FixPad()
        {
            if (Platform.IsWindows) { InstallControllerDriver(); return; }
            padFix.IsEnabled = false;
            var err = await Core.FixController();
            padFix.IsEnabled = true;
            if (err != null) await Dialogs.Alert(this, "The controller couldn't be set up", err);
            Refresh();
        }

        /// <summary>Windows: downloads and installs ViGEmBus (Windows asks for permission once), then restarts Sunshine</summary>
        async void InstallControllerDriver()
        {
            padFix.IsEnabled = false;
            var progress = new Progress<string>(t => padFix.Content = t.Length > 40 ? "Installing..." : t);
            var res = await core.InstallControllerDriver(progress);
            padFix.Content = "Install driver";
            padFix.IsEnabled = true;
            Refresh();
            if (res == "restart")
                await Dialogs.Alert(this, "Controller driver installed", "Windows wants a restart to finish installing it. Restart the PC when it suits you; the handheld's controls work in game after that.");
            else if (res != null)
                await Dialogs.Alert(this, "The controller driver couldn't be installed", res);
        }

        void RefreshHome()
        {
            var left = core.CodeTimeLeft;
            code.Text = core.PairCode == null ? "--- ---" : core.PairCode.Substring(0, 3) + " " + core.PairCode.Substring(3);
            codeBar.Value = Math.Max(0, Math.Min(600, left.TotalSeconds));
            codeHint.Text = "Changes in " + Math.Max(0, (int)Math.Ceiling(left.TotalMinutes)) + " min, or once a device pairs.";
            RefreshDevices();

            var sun = core.Sunshine;
            bool sunOk = sun != null && sun.Running;
            var capture = core.CaptureProblem();
            bool update = capture == null && core.SunshineNeedsUpdate;
            stStream.Set(capture != null || update ? "bad" : sunOk ? "good" : sun != null && !sun.Available ? "bad" : "warn",
                capture != null ? "Can't capture the screen: fix it in Settings → Linux setup."
                : update ? "Sunshine needs an update for streams to start reliably: Settings → Linux setup → Update Sunshine."
                : sun != null && !sun.Available ? (Platform.IsLinux ? "Sunshine isn't installed: see Settings → Linux setup." : "Sunshine's files are missing: download DS-XIV Desktop again.")
                : "Sunshine, port " + core.SunshinePort + ": " + (sun?.Status ?? "-")
                    + (core.SunshineRestartPending ? " · restarts with the new settings when the stream ends" : ""));

            var p = Core.PadDriver;
            stPad.Set(p == "ok" ? "good" : p == "missing" ? "bad" : "warn",
                p == "ok" ? (Platform.IsWindows ? "The ViGEmBus driver is installed." : "Virtual controllers are allowed.")
                : p == "missing" ? (Platform.IsWindows ? "The ViGEmBus driver is missing: the handheld's controller won't work in game."
                    : "This PC doesn't allow virtual controllers yet: the handheld's controller won't work in game.")
                : "Couldn't check.");
            padFix.IsVisible = p == "missing";

            stGame.Set(Game.Running ? "good" : "off", (Game.Running ? "Running" : "Not running") + (string.IsNullOrEmpty(core.Game.Status) ? "" : " · " + core.Game.Status));

            var duo = core.CompanionStatus();
            stDuo.Set(duo.State == "running" ? "good" : duo.State == "installed" ? "off" : "warn", duo.Text);
            duoHow.IsVisible = duo.State == "missing" || duo.State == "no-xivlauncher";

            var t = core.Tunnel;
            stAnywhere.Set(!core.Settings.PlayAnywhere ? "off" : t.Running ? "good" : t.State == "NeedsLogin" ? "warn" : t.State == "Missing" || t.State == "Error" ? "bad" : "warn",
                core.Settings.PlayAnywhere ? t.Describe() : "Off. Set it up to play on mobile data or other Wi-Fi.");

            var lan = NetInfo.LanAddresses();
            var closed = Platform.IsLinux ? core.FirewallClosed : null;
            bool blocked = closed != null && closed.Count > 0;
            linkFix.IsVisible = blocked;
            if (blocked)
                stLink.Set("bad", "The firewall blocks the handheld: it can't find or pair with this PC. Click Fix (asks for your password once).");
            else stLink.Set(core.BridgeStatus.StartsWith("listening") ? "good" : "bad",
                core.BridgeStatus + ". This PC: " + (lan.Count > 0 ? string.Join(", ", lan) : "no network") + (t.Running ? " · Tailscale " + t.Ip : ""));

            var otp = Game.OtpServerEnabled();
            stOtp.Set(otp == true ? "good" : otp == false ? "warn" : "off",
                otp == true ? "The handheld can type it for XIVLauncher."
                : otp == false ? "Off. In XIVLauncher's settings, turn on \"Enable XL Authenticator app/OTP macro support\"."
                : "XIVLauncher's settings weren't found (only needed if XIVLauncher starts FFXIV).");

            var shown = ShownMonitor(out var list);
            stMonitor.Set(list.Count == 0 ? "off" : "good", list.Count == 0 ? "The main monitor" : "Streaming " + (shown != null ? Label(shown) : "the main monitor"));

            var mh = core.MonitorHint();
            var problem = capture ?? core.UnpairedDeviceHint() ?? (mh != null ? mh + " Pick the monitor in Settings, or from the handheld (▣ in the stream)." : null);
            hint.IsVisible = problem != null;
            hintText.Text = problem ?? "";
        }

        StreamDisplay ShownMonitor(out List<StreamDisplay> list)
        {
            list = core.StreamDisplays().Where(d => d.Active).ToList();
            var saved = core.Settings.StreamDisplay ?? "";
            return list.FirstOrDefault(d => saved != "" ? string.Equals(d.DeviceId, saved, StringComparison.OrdinalIgnoreCase) : d.Primary);
        }

        static string Label(StreamDisplay d) => d.ShortName + (string.IsNullOrWhiteSpace(d.Friendly) ? "" : ": " + d.Friendly);

        // ---------------------------------------------------------------- play anywhere

        TextBlock anyState, anyDetail;
        Button anyOn, anySignIn, anySignOut;
        StackPanel peers;
        bool openSignIn;

        Control AnywherePage()
        {
            var page = new StackPanel { Spacing = 16 };
            page.Children.Add(PageHeader("Play anywhere",
                "Reach this PC from the handheld on mobile data or any Wi-Fi: no router settings, no VPN app."));

            anyState = T("", "h2", 20);
            anyDetail = T("", "muted");
            anyOn = B("Set up", ToggleAnywhere, "primary");
            anySignIn = B("Sign in", () => { if (core.Tunnel.AuthUrl != null) Platform.Open(core.Tunnel.AuthUrl); }, "primary");
            anySignOut = B("Sign out", SignOut, "danger");
            page.Children.Add(Card(T("THIS PC", "label"), anyState, anyDetail, Row(10, anySignIn, anyOn, anySignOut)));

            peers = new StackPanel { Spacing = 6 };
            page.Children.Add(Card(T("YOUR DEVICES", "label"), peers));

            page.Children.Add(Card(
                T("HOW IT WORKS", "label"),
                T("DS-XIV has Tailscale built in. Sign in here and in the DS-XIV app (Settings → Play anywhere) "
                  + "with the same free Tailscale account; a Google, Microsoft, Apple or GitHub login works. Your devices then form a "
                  + "private network that only they are on, and the stream goes straight between them, encrypted. At home the app "
                  + "still streams over Wi-Fi; away from home it finds this PC through Tailscale by itself.", "muted"),
                T("If " + (Platform.IsWindows ? "Windows Firewall" : "a firewall") + " asks about dsxiv-net, allow it: that lets your devices connect directly instead of through a relay.", "muted")));
            return page;
        }

        void ToggleAnywhere()
        {
            bool on = !core.Settings.PlayAnywhere;
            openSignIn = on; // the sign-in page opens by itself once Tailscale hands one out
            Task.Run(() => core.SetPlayAnywhere(on));
        }

        async void SignOut()
        {
            if (!await Dialogs.Confirm(this, "Sign this PC out of Tailscale?", "The handheld can't connect away from home until you sign in again.", "Sign out", danger: true))
                return;
            openSignIn = false;
            _ = Task.Run(() => core.Tunnel.SignOut());
        }

        void RefreshAnywhere()
        {
            var t = core.Tunnel;
            bool on = core.Settings.PlayAnywhere;
            anyOn.Content = on ? "Turn off" : "Set up";
            anyOn.Classes.Set("primary", !on);
            anySignIn.IsVisible = on && t.State == "NeedsLogin" && t.AuthUrl != null;
            anySignOut.IsVisible = on && t.Running;
            if (openSignIn && t.State == "NeedsLogin" && t.AuthUrl != null) { openSignIn = false; Platform.Open(t.AuthUrl); }
            if (t.Running) openSignIn = false;

            if (!on) { anyState.Text = "Off"; anyDetail.Text = "Set up opens Tailscale's sign-in page in your browser."; }
            else switch (t.State)
            {
                case "Running":
                    anyState.Text = "On";
                    anyDetail.Text = "Signed in as " + (t.Account ?? "your Tailscale account") + ". This PC is " + t.Name + " (" + t.Ip + ") on your Tailscale network.";
                    break;
                case "NeedsLogin":
                    anyState.Text = "Sign in to finish";
                    anyDetail.Text = t.AuthUrl == null ? "Waiting for Tailscale's sign-in page..." : "Sign in opens Tailscale's page in your browser.";
                    break;
                default:
                    anyState.Text = t.State == "Missing" || t.State == "Error" ? "Not working" : "Connecting...";
                    anyDetail.Text = t.Describe();
                    break;
            }

            var key = string.Join("|", t.Peers.Select(x => x.Name + x.Online + x.Direct + x.Ip));
            if ((string)peers.Tag == key) return;
            peers.Tag = key;
            peers.Children.Clear();
            if (t.Peers.Count == 0)
            {
                peers.Children.Add(T(t.Running ? "No other devices yet. Sign in in the DS-XIV app with the same account." : "Your other devices show up here once this PC is signed in.", "muted"));
                return;
            }
            foreach (var p in t.Peers)
            {
                var g = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), Margin = new Thickness(0, 3) };
                g.Children.Add(new Ellipse { Width = 9, Height = 9, Fill = p.Online ? R("Good") : new SolidColorBrush(Color.Parse("#3A4654")), Margin = new Thickness(2, 0, 14, 0), VerticalAlignment = VerticalAlignment.Center });
                var name = new StackPanel { Spacing = 1 };
                name.Children.Add(T(p.Name, null, 14));
                name.Children.Add(T(p.Ip + (string.IsNullOrEmpty(p.Os) ? "" : " · " + p.Os), "muted", 12));
                Grid.SetColumn(name, 1);
                g.Children.Add(name);
                var tag = T(!p.Online ? "offline" : p.Direct ? "direct" : "through a relay", "muted", 12);
                tag.VerticalAlignment = VerticalAlignment.Center;
                Grid.SetColumn(tag, 2);
                g.Children.Add(tag);
                peers.Children.Add(g);
            }
        }

        // ---------------------------------------------------------------- settings

        static readonly (string Key, string Label)[] LaunchChoicesWindows =
        {
            (Settings.LaunchSteam, "Steam (its Launch Options apply, and it counts your hours)"),
            (Settings.LaunchSteamTrial, "Steam: FFXIV Free Trial"),
            (Settings.LaunchXivLauncher, "XIVLauncher"),
            (Settings.LaunchOfficial, "The official launcher"),
            (Settings.LaunchNone, "Don't start it (I start FFXIV myself)"),
        };
        static readonly (string Key, string Label)[] LaunchChoicesLinux =
        {
            (Settings.LaunchSteam, "Steam (Proton; its Launch Options apply)"),
            (Settings.LaunchSteamTrial, "Steam: FFXIV Free Trial (Proton)"),
            (Settings.LaunchXivLauncher, "XIVLauncher (XIVLauncher.Core)"),
            (Settings.LaunchNone, "Don't start it (I start FFXIV myself)"),
        };
        static (string Key, string Label)[] LaunchChoices => Platform.IsWindows ? LaunchChoicesWindows : LaunchChoicesLinux;

        ComboBox launch, screenBox;
        TextBox path;
        Button browse;
        StackPanel pathRow;
        NumericUpDown closeAfter;
        ToggleSwitch startBox, upnpBox, updatesBox;
        TextBlock upnpClash;
        List<string> screenIds = new List<string>();
        string screenKey;
        StatusLine lxSunshine, lxPad, lxCapture, lxFirewall;
        Button lxFirewallFix;
        Button lxPadFix, lxCaptureFix, lxInstall, lxUpdate;
        string installing; // the Sunshine install's progress, while it runs

        static Control SettingRow(string title, string detail, Control control)
        {
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
            var text = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
            text.Children.Add(T(title, null, 14));
            if (detail != null) text.Children.Add(T(detail, "muted", 12));
            g.Children.Add(text);
            control.VerticalAlignment = VerticalAlignment.Center;
            Grid.SetColumn(control, 1);
            g.Children.Add(control);
            return g;
        }

        Control SettingsPage()
        {
            var page = new StackPanel { Spacing = 16 };
            page.Children.Add(PageHeader("Settings", null));

            launch = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch, ItemsSource = LaunchChoices.Select(c => c.Label).ToList() };
            launch.SelectionChanged += (s, e) => { UpdatePathRow(); Save(false); };
            path = new TextBox { Width = 440 };
            path.LostFocus += (s, e) => Save(false);
            browse = B("Browse...", Browse);
            pathRow = new StackPanel { Spacing = 6 };
            pathRow.Children.Add(Row(10, path, browse));
            if (Platform.IsLinux) pathRow.Children.Add(T("For XIVLauncher's Flatpak, the path is " + Settings.XivLauncherFlatpak + ".", "muted", 12));
            page.Children.Add(Card(T("STARTING FFXIV", "label"), T("Start FFXIV with", null, 14), launch, pathRow));

            screenBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
            screenBox.SelectionChanged += (s, e) => ScreenPicked();
            screenBox.DropDownOpened += (s, e) => RefreshScreens(force: true);
            closeAfter = new NumericUpDown { Minimum = 0, Maximum = 240, Increment = 1, FormatString = "0", Width = 130 };
            closeAfter.ValueChanged += (s, e) => Save(false);
            page.Children.Add(Card(T("STREAM", "label"),
                T("Stream this monitor (the one FFXIV is on)", null, 14), screenBox,
                Divider(),
                SettingRow("Close FFXIV after the stream ends", "Minutes to wait (0 = never). It stays open if someone uses the PC.", closeAfter)));

            startBox = new ToggleSwitch();
            startBox.IsCheckedChanged += (s, e) => Save(false);
            upnpBox = new ToggleSwitch();
            upnpBox.IsCheckedChanged += (s, e) => Save(true);
            page.Children.Add(Card(T("THIS COMPUTER", "label"),
                SettingRow("Start DS-XIV Desktop with " + Platform.Name, "It starts in the " + (Platform.IsWindows ? "tray" : "background") + ", ready for the handheld.", startBox),
                Divider(),
                SettingRow("Ask the router to open DS-XIV's ports (UPnP)", "Another way to play away from home. Not needed with Play anywhere.", upnpBox),
                upnpClash = new TextBlock { FontSize = 13, TextWrapping = TextWrapping.Wrap, Foreground = R("Warn"), IsVisible = false, Margin = new Thickness(0, 4, 0, 0) }));

            if (Platform.IsLinux)
            {
                lxSunshine = new StatusLine("Stream server (Sunshine)");
                lxInstall = B("Install Sunshine", InstallSunshine, "primary");
                lxSunshine.Actions.Children.Add(lxInstall);
                lxUpdate = B("Update Sunshine", UpdateSunshine, "primary");
                lxUpdate.IsVisible = false;
                lxSunshine.Actions.Children.Add(lxUpdate);
                lxSunshine.Actions.Children.Add(B("Search", SearchSunshine));
                lxSunshine.Actions.Children.Add(B("Choose...", ChooseSunshine));
                lxPad = new StatusLine("Virtual controller");
                lxPadFix = B("Fix", FixPad, "primary");
                lxPad.Actions.Children.Add(lxPadFix);
                lxFirewall = new StatusLine("Firewall");
                lxFirewallFix = B("Fix", FixFirewall, "primary");
                lxFirewall.Actions.Children.Add(lxFirewallFix);
                lxCapture = new StatusLine("Screen capture");
                lxCaptureFix = B("Fix", FixCapture, "primary");
                lxCapture.Actions.Children.Add(lxCaptureFix);
                page.Children.Add(Card(T("LINUX SETUP", "label"),
                    T("DS-XIV Desktop runs your installed Sunshine with its own settings and ports. The Fix buttons ask for your password once.", "muted"),
                    lxSunshine.View, lxPad.View, lxFirewall.View, lxCapture.View));
            }
            return page;
        }

        void LoadSettings()
        {
            loading = true;
            var s = core.Settings;
            int i = Array.FindIndex(LaunchChoices, c => c.Key == s.LaunchMethod);
            launch.SelectedIndex = i < 0 ? 0 : i;
            closeAfter.Value = Math.Min(240, Math.Max(0, s.CloseAfterMinutes));
            upnpBox.IsChecked = s.AwayFromHome;
            startBox.IsChecked = s.StartWithWindows;
            updatesBox.IsChecked = s.CheckForUpdates;
            UpdatePathRow();
            loading = false;
        }

        string SelectedLaunch => LaunchChoices[Math.Max(0, launch.SelectedIndex)].Key;

        void UpdatePathRow()
        {
            var key = SelectedLaunch;
            pathRow.IsVisible = key == Settings.LaunchXivLauncher || key == Settings.LaunchOfficial;
            bool was = loading;
            loading = true;
            path.Text = key == Settings.LaunchXivLauncher ? core.Settings.XivLauncherPath
                      : key == Settings.LaunchOfficial ? core.Settings.OfficialLauncherPath : "";
            loading = was;
        }

        async void Browse()
        {
            var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = "Choose the launcher",
                AllowMultiple = false,
                FileTypeFilter = Platform.IsWindows ? new[] { new FilePickerFileType("Programs") { Patterns = new[] { "*.exe" } } } : null,
            });
            var f = files.FirstOrDefault()?.TryGetLocalPath();
            if (f == null) return;
            path.Text = f;
            Save(false);
        }

        async void ChooseSunshine()
        {
            var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Choose Sunshine (its program or AppImage)", AllowMultiple = false });
            var f = files.FirstOrDefault()?.TryGetLocalPath();
            if (f == null) return;
            await Task.Run(() => core.UseSunshine(f));
            RefreshSettings();
        }

        /// <summary>looks for Sunshine in the usual places (the package, the Flatpak, AppImages) and uses the best one</summary>
        async void SearchSunshine()
        {
            var found = await Task.Run(() => Paths.FindSunshine());
            if (found.Count == 0)
            {
                await Dialogs.Alert(this, "Sunshine wasn't found",
                    "It isn't installed as a package or Flatpak, and there's no Sunshine AppImage in your home folder, Downloads, "
                    + "Desktop or Applications. Install it (Install Sunshine shows how), or use Choose... to pick its program.");
                return;
            }
            var pick = found[0];
            if (pick != core.Files.Exe || !core.Sunshine.Running) await Task.Run(() => core.UseSunshine(pick));
            RefreshSettings();
            await Dialogs.Alert(this, "Sunshine found",
                "Using " + Paths.SunshineLabel(pick) + "."
                + (found.Count > 1 ? "\n\nAlso found: " + string.Join(", ", found.Skip(1).Select(Paths.SunshineLabel)) + ". Use Choose... for one of those." : ""));
        }

        /// <summary>downloads and installs Sunshine (Flathub, else its AppImage) and starts it: no steps for the player</summary>
        async void InstallSunshine()
        {
            if (installing != null) return;
            installing = "Installing Sunshine...";
            lxInstall.IsEnabled = false;
            RefreshSettings();
            var progress = new Progress<string>(t => { installing = t; RefreshSettings(); });
            var err = await core.InstallSunshine(progress);
            installing = null;
            lxInstall.IsEnabled = true;
            RefreshSettings();
            if (err != null)
                await Dialogs.Alert(this, "Sunshine couldn't be installed", err + "\n\nCheck the internet connection and try again.");
        }

        /// <summary>installs Sunshine's fixed build (see SunshineInstall.FixedBuild) and restarts Sunshine on it</summary>
        async void UpdateSunshine()
        {
            if (installing != null) return;
            installing = "Updating Sunshine...";
            lxUpdate.IsEnabled = false;
            RefreshSettings();
            var progress = new Progress<string>(t => { installing = t; RefreshSettings(); });
            var err = await core.UpdateSunshine(progress);
            installing = null;
            lxUpdate.IsEnabled = true;
            Refresh();
            if (err != null)
                await Dialogs.Alert(this, "Sunshine couldn't be updated", err + "\n\nCheck the internet connection and try again.");
        }

        async void FixCapture()
        {
            lxCaptureFix.IsEnabled = false;
            var err = await core.FixCapture();
            lxCaptureFix.IsEnabled = true;
            if (err != null) await Dialogs.Alert(this, "Screen capture couldn't be set up", err);
            Refresh();
        }

        void Save(bool upnpChanged)
        {
            if (loading) return;
            var s = core.Settings;
            s.LaunchMethod = SelectedLaunch;
            var p = (path.Text ?? "").Trim();
            if (s.LaunchMethod == Settings.LaunchXivLauncher && p.Length > 0) s.XivLauncherPath = p;
            if (s.LaunchMethod == Settings.LaunchOfficial && p.Length > 0) s.OfficialLauncherPath = p;
            s.CloseAfterMinutes = (int)(closeAfter.Value ?? 0);
            bool restart = upnpChanged && s.AwayFromHome != (upnpBox.IsChecked == true);
            s.AwayFromHome = upnpBox.IsChecked == true;
            s.StartWithWindows = startBox.IsChecked == true;
            s.CheckForUpdates = updatesBox.IsChecked == true;
            Task.Run(() => core.SettingsChanged(restart));
        }

        /// <summary>Fills the monitor list from Sunshine's (only when it changed, so an open list isn't disturbed).</summary>
        void RefreshScreens(bool force)
        {
            if (screenBox.IsDropDownOpen && !force) return;
            var list = core.StreamDisplays().Where(d => d.Active).ToList();
            var gameOn = Displays.GameMonitor();
            var saved = core.Settings.StreamDisplay ?? "";
            var key = string.Join("|", list.Select(d => d.DeviceId + d.Primary)) + "|" + gameOn + "|" + saved;
            if (key == screenKey) return;
            screenKey = key;
            bool was = loading;
            loading = true;
            try
            {
                var items = new List<string> { "The main monitor" };
                screenIds = new List<string> { "" };
                foreach (var d in list)
                {
                    items.Add(Label(d) + (d.Primary ? " (main)" : "")
                              + (string.Equals(d.DisplayName, gameOn, StringComparison.OrdinalIgnoreCase) ? "   ← FFXIV is here" : ""));
                    screenIds.Add(d.DeviceId);
                }
                if (saved != "" && !screenIds.Contains(saved, StringComparer.OrdinalIgnoreCase))
                {
                    items.Add("The monitor picked before (not connected now)");
                    screenIds.Add(saved);
                }
                screenBox.ItemsSource = items;
                int at = screenIds.FindIndex(x => string.Equals(x, saved, StringComparison.OrdinalIgnoreCase));
                screenBox.SelectedIndex = Math.Max(0, at);
            }
            finally { loading = was; }
        }

        void ScreenPicked()
        {
            if (loading || screenBox.SelectedIndex < 0 || screenBox.SelectedIndex >= screenIds.Count) return;
            var id = screenIds[screenBox.SelectedIndex];
            if (string.Equals(id, core.Settings.StreamDisplay ?? "", StringComparison.OrdinalIgnoreCase)) return;
            Log.I("stream monitor: " + (id == "" ? "main" : id));
            screenKey = null;
            Task.Run(() => core.SwitchDisplay(id)); // restarts the stream server with it
        }

        void RefreshSettings()
        {
            RefreshScreens(force: false);
            var clash = core.UpnpClash;
            upnpClash.IsVisible = clash != null;
            if (clash != null)
                upnpClash.Text = clash + " on this network also has DS-XIV's UPnP on. The router opens each port for one PC only, "
                    + "so away from home only one of them answers. Use Play anywhere instead (it works for every PC), "
                    + "or turn this off on one of them. At home both work either way.";
            if (!Platform.IsLinux) return;
            var sun = core.Sunshine;
            bool have = sun != null && sun.Available;
            bool needsUpdate = have && core.SunshineNeedsUpdate;
            lxInstall.IsVisible = !have || (installing != null && !needsUpdate);
            lxUpdate.IsVisible = needsUpdate;
            if (installing != null) lxSunshine.Set("warn", installing);
            else if (needsUpdate) lxSunshine.Set("bad", Paths.SunshineLabel(core.Files.Exe) + " " + core.SunshineVersion()
                + " has a bug that can stop streams from starting. Click Update Sunshine (" + SunshineInstall.FixedBuild + ", fixed).");
            else lxSunshine.Set(have ? (sun.Running ? "good" : "warn") : "bad",
                have ? Paths.SunshineLabel(core.Files.Exe) + " · " + sun.Status : "Not installed. Click Install Sunshine: DS-XIV Desktop downloads and sets it up.");
            var p = Core.PadDriver;
            lxPad.Set(p == "ok" ? "good" : "bad", p == "ok" ? "Allowed (/dev/uinput)." : "Not allowed yet: the handheld's controller won't work in game.");
            lxPadFix.IsVisible = p != "ok";
            var fw = core.FirewallClosed;
            lxFirewall.Set(fw == null ? "off" : fw.Count == 0 ? "good" : "bad",
                fw == null ? "No firewall in the way (firewalld isn't running)."
                : fw.Count == 0 ? "The handheld's ports are open."
                : "Blocks the handheld (ports " + string.Join(", ", fw) + "): it can't find or pair with this PC.");
            lxFirewallFix.IsVisible = fw != null && fw.Count > 0;
            var cap = core.CaptureProblem();
            lxCapture.Set(cap == null ? (have && sun.Running ? "good" : "off") : "bad", cap ?? (have ? "No problem reported." : "-"));
            lxCaptureFix.IsVisible = cap != null;
            lxCaptureFix.Content = core.CaptureFixable ? "Fix" : "Try again";
        }

        // ---------------------------------------------------------------- updates

        TextBlock updateVersion, updateLine;
        ProgressBar updateBar;
        Button updateNow, checkNow;

        Control UpdatesPage()
        {
            var page = new StackPanel { Spacing = 16 };
            page.Children.Add(PageHeader("Updates", "Updating keeps your settings and paired devices. The handheld app updates from its own Settings."));
            updateVersion = T("Version " + Core.Version, "h2", 20);
            updateLine = T("", "muted");
            updateBar = new ProgressBar { Minimum = 0, Maximum = 100, IsVisible = false };
            updateNow = B("Update now", DoUpdate, "primary");
            checkNow = B("Check for updates", () => core.CheckForUpdates());
            var whatsNew = B("What's new", () => Platform.Open(core.Update?.PageUrl ?? Updater.ReleasesPage));
            updatesBox = new ToggleSwitch();
            updatesBox.IsCheckedChanged += (s, e) => Save(false);
            page.Children.Add(Card(T("DS-XIV DESKTOP", "label"), updateVersion, updateLine, updateBar, Row(10, updateNow, checkNow, whatsNew),
                Divider(), SettingRow("Check for updates automatically", "At start and every few hours.", updatesBox)));
            return page;
        }

        void RefreshUpdates()
        {
            if (updating) return;
            updateLine.Text = core.UpdateStatus.Length > 0 ? char.ToUpper(core.UpdateStatus[0]) + core.UpdateStatus.Substring(1) + "." : "";
            updateNow.IsVisible = core.Update != null;
            if (core.Update != null) updateNow.Content = "Update to " + core.Update.Version;
            navButtons["updates"].Content = core.Update != null ? "Updates  •" : "Updates";
        }

        async void DoUpdate()
        {
            var u = core.Update;
            if (u == null || updating) return;
            if (!Updater.CanWriteAppDir(out var err)) { await Dialogs.Alert(this, "Can't update here", err); return; }
            if (Game.Running && !await Dialogs.Confirm(this, "Update now?", "Updating stops streaming for a moment (FFXIV keeps running).", "Update"))
                return;
            updating = true;
            updateNow.IsEnabled = checkNow.IsEnabled = false;
            updateBar.IsVisible = true;
            updateLine.Text = "Downloading version " + u.Version + "...";
            try
            {
                var progress = new Progress<int>(p => { updateBar.Value = p; updateLine.Text = "Downloading version " + u.Version + "... " + p + "%"; });
                var root = await Updater.DownloadAsync(u, progress);
                updateLine.Text = "Installing version " + u.Version + ". DS-XIV Desktop restarts by itself.";
                InstallUpdate?.Invoke(root);
            }
            catch (Exception e)
            {
                Log.W("update download: " + e);
                updating = false;
                updateBar.IsVisible = false;
                updateNow.IsEnabled = checkNow.IsEnabled = true;
                Refresh();
                await Dialogs.Alert(this, "The update couldn't be downloaded", e.Message);
            }
        }

        // ----------------------------------------------------------------

        void Refresh()
        {
            try
            {
                switch (currentPage)
                {
                    case "home": RefreshHome(); break;
                    case "anywhere": RefreshAnywhere(); break;
                    case "settings": RefreshSettings(); break;
                }
                RefreshUpdates();
            }
            catch (Exception e) { Log.W("window: " + e.Message); }
        }
    }
}
