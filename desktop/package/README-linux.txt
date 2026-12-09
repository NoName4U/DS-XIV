DS-XIV Desktop for Linux
========================

The PC half of DS-XIV: it streams FFXIV to the DS-XIV app on your handheld or phone.

1. Install Sunshine (the stream server) from your distribution or from
   https://github.com/LizardByte/Sunshine/releases (its .deb, .rpm, Arch package or Flatpak).
   You don't need to set it up or start it: DS-XIV Desktop runs its own copy, with its own settings and ports,
   and leaves your Sunshine settings alone. (An AppImage works too: pick it in Settings > Linux setup > Choose.)
2. Keep this folder together and put it somewhere permanent, for example ~/Applications/DS-XIV-Desktop.
3. Run ./DSXIVDesktop (or double-click it). It adds itself to your app menu the first time.
4. In Settings > Linux setup, click Fix next to anything red. Each asks for your password once:
   - Virtual controller: lets the handheld's controller work in game (a udev rule for /dev/uinput).
   - Screen capture: lets Sunshine capture the screen (only shown if it can't).
5. In the DS-XIV app: Settings > DS-XIV companion > "DS-XIV Desktop: pair with a code",
   and type the 6-digit code DS-XIV Desktop shows.
6. Choose how FFXIV starts (Steam with Proton, or XIVLauncher.Core) in Settings.

To send your one-time password from the handheld, turn on
"Enable XL Authenticator app/OTP macro support" in XIVLauncher's settings.

The bottom screen (the companion) needs the XIV Duo plugin in game:
https://github.com/NoName4U/XIV-Duo

Play anywhere (away from home, no router settings): on the "Play anywhere" page click "Set up" and sign
in with a free Tailscale account. Then in the app: Settings > DS-XIV companion > Play anywhere, with the
same account. dsxiv-net (next to DSXIVDesktop) is the built-in Tailscale; keep it in the folder.

Updating: when a new version is out, the "Updates" page shows an "Update to x.y.z" button.
It downloads the update, swaps the files and restarts by itself; settings and paired devices are kept.

Closing the window keeps DS-XIV Desktop running in the tray, if your desktop has one
(GNOME needs the "AppIndicator" extension). Quit from the tray stops it, and streaming with it.

Firewall: if you use one (ufw, firewalld), allow DS-XIV's ports from your home network:
TCP 11438 and the stream ports shown on the Home page (Stream server line), or just turn on Play anywhere.

Settings and logs: ~/.local/share/DS-XIV
More: https://github.com/NoName4U/DS-XIV
