DS-XIV Desktop
==============

The PC half of DS-XIV: it streams FFXIV to the DS-XIV app on your handheld or phone.

1. Keep this folder together (DSXIVDesktop.exe needs the "sunshine" folder next to it).
   Put it somewhere permanent, for example C:\Users\<you>\DS-XIV-Desktop.
2. Run DSXIVDesktop.exe. Windows may warn because the program isn't signed:
   click "More info", then "Run anyway".
3. When Windows Firewall asks about DSXIVDesktop or sunshine, allow "Private networks".
4. In the DS-XIV app: Settings > DS-XIV companion > "DS-XIV Desktop: pair with a code",
   and type the 6-digit code this window shows.
5. Choose how FFXIV starts (Steam, XIVLauncher or the official launcher) in the Settings section.

For the handheld's controller to work in game, the PC needs the ViGEmBus driver:
https://github.com/nefarius/ViGEmBus/releases/latest (DS-XIV Desktop tells you if it's missing).

To send your one-time password from the handheld, turn on
"Enable XL Authenticator app/OTP macro support" in XIVLauncher's settings.

The bottom screen (the companion) needs the XIV Duo plugin in game:
https://github.com/NoName4U/XIV-Duo

Play anywhere (away from home, no router settings): in the "Play anywhere" section click "Set up" and sign
in with a free Tailscale account. Then in the app: Settings > DS-XIV companion > Play anywhere, with the
same account. dsxiv-net.exe (next to DSXIVDesktop.exe) is the built-in Tailscale; keep it in the folder.

Updating: when a new version is out, the "Updates" section shows an "Update to x.y.z" button.
It downloads the update, swaps the files and restarts by itself; settings and paired devices are kept.
(This folder must be one you can change, so not Program Files.)

Closing the window keeps DS-XIV Desktop running in the tray (bottom right).
Right-click the tray icon > Quit stops it, and streaming with it.

Settings and logs: %LOCALAPPDATA%\DS-XIV
More: https://github.com/NoName4U/DS-XIV
