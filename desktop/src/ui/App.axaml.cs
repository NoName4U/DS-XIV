using System;
using System.Linq;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Markup.Xaml;
using Avalonia.Platform;
using Avalonia.Threading;

namespace DsxivDesktop.Ui
{
    /// <summary>The app: DS-XIV Desktop's core, its window, and the tray icon it keeps running in.</summary>
    public partial class App : Application
    {
        Core core;
        MainWindow window;
        TrayIcon tray;
        IClassicDesktopStyleApplicationLifetime life;

        public override void Initialize() => AvaloniaXamlLoader.Load(this);

        public static WindowIcon Icon() => new WindowIcon(AssetLoader.Open(new Uri("avares://DSXIVDesktop/assets/dsxiv.ico")));

        public override void OnFrameworkInitializationCompleted()
        {
            life = ApplicationLifetime as IClassicDesktopStyleApplicationLifetime;
            core = new Core();
            try { core.Start(); }
            catch (Exception e)
            {
                Log.W("start: " + e);
                var w = Dialogs.Message("DS-XIV Desktop couldn't start", e.Message);
                w.Closed += (s, a) => life?.Shutdown(1);
                w.Show();
                base.OnFrameworkInitializationCompleted();
                return;
            }
            Platform.InstallMenuEntry(() => AssetLoader.Open(new Uri("avares://DSXIVDesktop/assets/logo-mark.png")));

            window = new MainWindow(core);
            window.InstallUpdate += InstallUpdate;
            MakeTray();

            // the desktop session ends (log out, restart, shut down): quit instead of hiding in the tray
            if (life != null) life.ShutdownRequested += (s, e) => EndingSession();
            AppDomain.CurrentDomain.ProcessExit += (s, e) => { try { core.Dispose(); } catch (Exception) { } };
            core.ShowRequested += () => Dispatcher.UIThread.Post(ShowWindow);
            core.UpdateFound += u => Dispatcher.UIThread.Post(() =>
            {
                if (tray != null) tray.ToolTipText = "DS-XIV Desktop: version " + u.Version + " is available";
            });
            if (!Program.Args.Contains("--tray")) ShowWindow();
            if (Program.Args.Contains("--updated")) window.Notice("Updated: now running version " + Core.Version + ".");
            base.OnFrameworkInitializationCompleted();
        }

        void MakeTray()
        {
            var menu = new NativeMenu();
            void Item(string text, Action a)
            {
                var i = new NativeMenuItem(text);
                i.Click += (s, e) => a();
                menu.Add(i);
            }
            Item("Open DS-XIV Desktop", ShowWindow);
            Item("Start FFXIV", () => core.Game.Launch());
            Item("Close FFXIV", () => core.Game.Close());
            menu.Add(new NativeMenuItemSeparator());
            Item("Quit (stops streaming)", Quit);
            try
            {
                tray = new TrayIcon { Icon = Icon(), ToolTipText = "DS-XIV Desktop", Menu = menu, IsVisible = true };
                tray.Clicked += (s, e) => ShowWindow();
                TrayIcon.SetIcons(this, new TrayIcons { tray });
            }
            catch (Exception e)
            {
                // some Linux desktops have no tray: the window then stays the way in
                Log.W("tray: " + e.Message);
                tray = null;
            }
        }

        void ShowWindow()
        {
            if (window == null) return;
            window.Show();
            if (window.WindowState == WindowState.Minimized) window.WindowState = WindowState.Normal;
            window.Activate();
        }

        /// <summary>The window's close button hides it when there is a tray to come back from; without one it quits.</summary>
        public bool HasTray => tray != null;

        /// <summary>set once DS-XIV Desktop is on its way out, so the window's close doesn't hide it or quit twice</summary>
        public bool Quitting { get; private set; }

        /// <summary>the computer is logging out or shutting down: stop everything now and let the session close us</summary>
        public void EndingSession()
        {
            if (Quitting) return;
            Log.I("the session is ending: quitting");
            Quitting = true;
            if (tray != null) tray.IsVisible = false;
            try { core.Dispose(); } catch (Exception e) { Log.W("quit: " + e.Message); }
            Dispatcher.UIThread.Post(() => life?.Shutdown(0));
        }

        public void Quit()
        {
            if (Quitting) return;
            Quitting = true;
            if (tray != null) tray.IsVisible = false;
            core.Dispose();
            life?.Shutdown(0);
        }

        /// <summary>
        /// The files are already downloaded and checked (in newRoot). Stops everything, swaps the files,
        /// then starts the new copy and exits. If the swap fails the old files are back, and the old copy is started again.
        /// </summary>
        async void InstallUpdate(string newRoot)
        {
            bool visible = window.IsVisible;
            core.Dispose(); // stops Sunshine, the link and discovery so their files and ports are free
            string error = null;
            try { Updater.Install(newRoot); }
            catch (Exception e) { error = e.Message; Log.W("update install: " + e); }
            if (error != null)
                await Dialogs.Alert(window, "The update couldn't be installed",
                    "DS-XIV Desktop stays at version " + Core.Version + ".\n\n" + error);
            try { Updater.Relaunch(visible); }
            catch (Exception e)
            {
                Log.W("relaunch: " + e.Message);
                await Dialogs.Alert(window, "Start DS-XIV Desktop again", e.Message);
            }
            Quitting = true;
            if (tray != null) tray.IsVisible = false;
            life?.Shutdown(0);
        }
    }
}
