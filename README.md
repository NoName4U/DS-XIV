<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/branding/png/lockup-for-dark-bg.png">
    <img alt="DS XIV" src="assets/branding/png/lockup-for-light-bg.png" width="420">
  </picture>
</p>

Play **Final Fantasy XIV** on a dual-screen Android handheld (made with the **Retroid Pocket Duo** in mind): the game streams from your PC to one screen, and a companion with hotbars, map, chat, party and more fills the other. Two programs:

- **DS-XIV** (Android): the stream and the companion, in one app.
- **DS-XIV Desktop** (Windows and Linux): the streaming server, pairing, starting and closing the game, and away-from-home access. On Windows there's nothing else to install for streaming; on Linux it uses your distribution's Sunshine.

```text
PC: DS-XIV Desktop (+ its own Sunshine) ── stream ──▶ DS-XIV: game screen
    FFXIV + XIV Duo plugin ─────────── companion ──▶ DS-XIV: companion screen
```

**[Download the latest release](https://github.com/NoName4U/DS-XIV/releases/latest)**: **DS-XIV-(version).apk** for the handheld or phone, and **DS-XIV-Desktop-(version).zip** for a Windows PC or **DS-XIV-Desktop-Linux-(version).tar.gz** for a Linux PC.

> Unofficial fan project, not affiliated with Square Enix. FINAL FANTASY XIV © Square Enix Co., Ltd.
> The companion needs [XIVLauncher/Dalamud](https://goatcorp.github.io/), a third-party tool that is against the game's terms. Use it at your own risk.

**Status: 0.9.4.1, early but working.** Tested on a phone, a Windows PC and a Steam Deck: one-tap play, the one-time password box, picking and switching monitors, ending the stream, the update buttons, and Play anywhere on mobile data. Not tested yet on the Retroid Pocket Duo itself: reports welcome. What changed in each version: [CHANGELOG.md](CHANGELOG.md) (also in each release's notes).

## Contents

[What it does](#what-it-does) · [What you need](#what-you-need) · [Windows guide](#windows-guide) · [Linux guide](#linux-guide) · [Steam Deck](#steam-deck) · [Set up the handheld](#set-up-the-handheld-or-phone-once) · [Free Trial](#ffxiv-free-trial) · [Updating](#updating) · [Playing away from home](#playing-away-from-home) · [Troubleshooting](#troubleshooting) · [How it works](#how-it-works) · [Building](#building) · [Credits](#credits-and-license)

## What it does

- **One-tap play.** Tap your PC in the app: DS-XIV Desktop starts FFXIV your way and the stream opens.
- **Starts FFXIV your way:** through **Steam** (your Launch Options apply, so XIVLauncher-through-Steam works, and Steam counts your hours), **XIVLauncher**, or the **official launcher**.
- **The companion on the second screen**: the [XIV Duo](https://github.com/NoName4U/XIV-Duo) plugin's hotbars, map, chat, party and more. The controller keeps controlling the game while you tap the companion.
- **Nothing on top of the game.** On two screens, the bar above the companion has **Swap**, **Monitor**, **Keyboard** and **End**, and shows how the connection is doing. On one screen, use your phone's **Back** (button or swipe), swipe in from the right edge, or hold **Select** for a side panel with the same buttons and the companion.
- **One-time password** on the device: when XIVLauncher asks for it, a box pops up on the device; type the 6 digits and XIVLauncher logs you in.
- **Any monitor:** pick which of the PC's monitors to stream with the Monitor button (on the bottom screen or the side panel, the PC monitor tile on the home screen, or DS-XIV Desktop's "Stream this monitor").
- **Play anywhere:** [Tailscale](https://tailscale.com/) is built into both programs, so the stream and the companion work on mobile data or any Wi-Fi with no router settings and no VPN app. Sign in once on each side with the same free Tailscale account. (Asking the router to open the ports, UPnP, is still there as an option.)
- **Closes FFXIV after you stop streaming**, after a delay you pick (5 minutes by default), unless someone is using the PC.
- **Pairing with a 6-digit code**, no PINs to type.
- **Made for each screen:** a dual-screen layout for the Retroid Pocket Duo and AYN Thor (with quick actions on the bottom screen), and layouts for phones (upright and sideways) and tablets. The app picks one by itself.
- **Controller-friendly home:** **A** plays, **X** picks the monitor, **Y** opens Settings.

## What you need

- **A Windows 10 or 11 PC**, or **a Linux PC** (x64, including the **Steam Deck**), with FFXIV installed.
- **An Android device**: a dual-screen handheld like the Retroid Pocket Duo, or any phone (Android 5.0 or newer).
- **For the companion screen:** [XIVLauncher](https://goatcorp.github.io/) with Dalamud and the [XIV Duo](https://github.com/NoName4U/XIV-Duo) plugin. The stream itself works without them.
- **For Play anywhere:** a free [Tailscale](https://tailscale.com/) account (a Google, Microsoft, Apple or GitHub login works).

Everything else (the streaming server, the controller driver) DS-XIV Desktop installs or sets up for you.

<p align="center">
  <img alt="DS-XIV Desktop: the pairing code" src="docs/screenshots/desktop-pairing.png" width="440">
  <img alt="DS-XIV Desktop: Play anywhere" src="docs/screenshots/desktop-play-anywhere.png" width="440">
</p>

## Windows guide

1. Download **DS-XIV-Desktop-(version).zip** from the [latest release](https://github.com/NoName4U/DS-XIV/releases/latest), unzip it somewhere you own (for example `Documents\DS-XIV-Desktop`, not Program Files, so it can update itself), and run **DSXIVDesktop.exe**. Windows may warn because it isn't signed: **More info → Run anyway**.
2. When Windows Firewall asks about **DSXIVDesktop** or **sunshine**, allow **Private networks**. Nothing else to install for the stream: DS-XIV Desktop brings its own Sunshine.
3. **Controller:** if **Home → Status → Controller** is red, click **Install driver**. DS-XIV Desktop downloads **ViGEmBus** (the driver that lets the PC see the handheld's controller as an Xbox controller) and installs it; Windows asks once to allow it. ViGEmBus is retired by its author but still works on Windows 10 and 11, and it's what Sunshine uses.
4. In **Settings**, pick how FFXIV starts (**Steam** is the default; also **Steam: FFXIV Free Trial**, **XIVLauncher** or the **official launcher**) and, if FFXIV opens on a monitor other than your main one, pick it under **Stream this monitor**.
5. **XIVLauncher:** turn on **Log in automatically**. If your account uses a one-time password, also turn on **Enable XL Authenticator app/OTP macro support**.
6. **XIV Duo plugin** (for the companion): install it in game from its plugin repository; see the [XIV Duo README](https://github.com/NoName4U/XIV-Duo#install).
7. Turn on **Settings → Start DS-XIV Desktop with Windows** so it's always ready. It lives in the tray.

Then [set up the handheld](#set-up-the-handheld-or-phone-once).

## Linux guide

Works on desktop Linux (KDE, GNOME, Cinnamon, XFCE...) and the Steam Deck. FFXIV can run through **Steam** (Proton) or **XIVLauncher.Core** (its Flatpak too).

1. Download **DS-XIV-Desktop-Linux-(version).tar.gz** from the [latest release](https://github.com/NoName4U/DS-XIV/releases/latest), extract it somewhere permanent (for example `~/Applications`), and run **DSXIVDesktop**. It adds itself to your app menu.
2. **Sunshine** (the streaming server): click **Install Sunshine** in **Settings → Linux setup**. DS-XIV Desktop installs it as a Flatpak for your user (no password). If you already have Sunshine (distribution package, Flatpak or AppImage), it finds it; just don't set it up, DS-XIV Desktop runs it with its own settings and ports. If it says **Update Sunshine**, click it: that version has a bug that can stop streams from starting.
3. In **Settings → Linux setup**, click **Fix** next to anything red. Each asks for your password once:
   - **Virtual controller** lets the handheld's controller work in game (a udev rule for `/dev/uinput`).
   - **Firewall** opens only DS-XIV's ports, if a firewall (firewalld) is on. With ufw, allow the [ports](#ports) yourself.
   - **Screen capture** lets Sunshine capture the screen, if it can't yet.
4. The first stream may ask to **share your screen** (KDE and GNOME on Wayland): allow it, and tick **remember** if offered so it doesn't ask again.
5. Pick how FFXIV starts in **Settings**: **Steam**, **Steam: FFXIV Free Trial** or **XIVLauncher**. The one-time password box works with XIVLauncher.Core too.
6. Turn on **Settings → Start DS-XIV Desktop with Linux**. The tray icon needs a desktop with a tray (KDE, Cinnamon, XFCE; GNOME needs the AppIndicator extension); without one, closing the window quits.

Then [set up the handheld](#set-up-the-handheld-or-phone-once).

### Steam Deck

The Linux guide above, plus:

- Use **Desktop Mode** (Steam button → Power → Switch to Desktop): that's where DS-XIV Desktop runs and has been tested.
- The **Fix** buttons need a password. The Deck has none until you set one: open **Konsole** and type `passwd`.
- Keep the Deck plugged in while it streams. For the best stream, use a dock with Ethernet, or 5 GHz Wi-Fi.

## Set up the handheld or phone (once)

1. Download **DS-XIV-(version).apk** from the same release and install it (allow "Install unknown apps").
2. Open DS-XIV. It offers to **pair with DS-XIV Desktop**: on the same Wi-Fi as the PC, pick your PC and type the 6-digit code DS-XIV Desktop shows on its Home page. (Later: **Settings → DS-XIV Desktop → Manage**.)
3. Tap your PC in the list. FFXIV starts and the stream opens.
4. The first time the companion opens, type the XIV Duo pairing key that `/xivduo` shows in game.
5. **Play anywhere** (optional): at home, click **Set up** in DS-XIV Desktop's **Play anywhere** page and sign in with a free Tailscale account. On the handheld, open **Settings → Play anywhere**, tap **Set up**, then **Sign in on the PC**, with the same account. When it says **Ready**, the app reaches the PC from any network by itself.

**More than one PC** (say a Windows PC and a Steam Deck): pair with each. **Settings → DS-XIV Desktop → Manage** lists every paired PC with its own **Unpair** button, and DS-XIV Desktop's Home lists every paired device with **Forget**.

## FFXIV Free Trial

The Free Trial works like the full game. On Steam it's a separate game, so pick **Steam: FFXIV Free Trial** in DS-XIV Desktop's **Settings**. With XIVLauncher, tick **Free Trial account** on its login screen (and **Use Steam service account** if the trial is on Steam), and pick **XIVLauncher** in DS-XIV Desktop. The XIV Duo plugin and the companion work with the trial too.

## Updating

No uninstalling or unzipping again:

- **DS-XIV Desktop:** when a new version is out, it shows a tray notification and an **Update to x.y.z** button in its **Updates** page. Click it: it downloads, swaps its files and restarts by itself. Settings and paired devices are kept. Keep the DS-XIV-Desktop folder somewhere you own (not Program Files) so it can update itself.
- **DS-XIV on the handheld:** it offers the update when you open it, or use **Settings > About > Check**. It installs over the old version and keeps your settings. The first time, Android asks you to allow DS-XIV to install apps.

Update both together: each release has both programs with the same version number. Every version stays on the [releases page](https://github.com/NoName4U/DS-XIV/releases), with what it changed.

## Playing away from home

**Play anywhere** is [Tailscale](https://tailscale.com/), built into both programs. Your handheld and PC join a private network that only your own devices are on, and the stream goes straight between them, encrypted end to end. There's no router to configure, no ports opened to the internet, and no VPN app or VPN icon on the handheld: only DS-XIV's own traffic uses it.

- **Set it up once, at home** (steps above). After that there's nothing to do: at home the app streams over Wi-Fi as usual, and away from home it finds the PC through Tailscale by itself.
- **Direct or relayed:** **Settings → Play anywhere** shows whether the connection is direct (best) or goes through a Tailscale relay (works, but slower). If Windows Firewall asks about **dsxiv-net**, allow it: that helps it connect directly.
- **Mobile data use** depends on the stream's bitrate (in the app's settings): about **9 GB an hour at 20 Mbps**, 4.5 GB at 10 Mbps, 2.2 GB at 5 Mbps. On a handheld screen, 8 to 10 Mbps still looks good.
- **Without Tailscale:** DS-XIV Desktop can instead ask your router to open its ports (UPnP). That depends on the router and the internet provider, and many don't allow it.

## Troubleshooting

| What you see | What to do |
|---|---|
| "Couldn't reach DS-XIV Desktop" | Make sure DS-XIV Desktop is running (tray icon) and the device is on the same Wi-Fi, or Play anywhere says **Ready**. If Windows Firewall asked about DSXIVDesktop or sunshine, allow it. On Linux, click **Fix** next to Firewall. |
| "This device isn't paired with ..." or FFXIV doesn't start but the stream does | The phone's pairing with that PC was removed (on the PC with Forget, or a reinstall). Pair again: **Settings → DS-XIV Desktop → Manage**, then type the PC's code. |
| "Stream server restarting" | A setting changed on the PC (or DS-XIV Desktop just started), so its Sunshine restarts. The app waits and starts the stream again by itself. |
| The controller doesn't work in game | Windows: **Install driver** next to Controller in DS-XIV Desktop. Linux: **Fix** next to Virtual controller. |
| The stream shows the wrong monitor | Tap **Monitor** in the stream (or the PC monitor tile on the home screen) and pick the one FFXIV is on. |
| A monitor is missing from the list | Wait a few seconds after DS-XIV Desktop starts and try again: Sunshine lists the monitors once it's up. |
| Linux: the stream doesn't start, Sunshine log says "Hang detected" | Click **Update Sunshine** in **Settings → Linux setup** (a Sunshine bug, fixed in the version it installs). |
| Linux: black screen or no stream | Allow the screen-sharing prompt on the PC, or click **Fix** next to Screen capture. |
| The companion screen stays empty | It tells you why: DS-XIV Desktop checks the PC for the XIV Duo plugin (also on its Home page, under Companion). If it's not installed, follow **XIV Duo setup guide**; if it's installed, it starts with FFXIV. |
| XIVLauncher waits for a one-time password | Type it in the box that pops up on the device. If no box appears, turn on **Enable XL Authenticator app/OTP macro support** in XIVLauncher. |
| FFXIV doesn't close | If XIVLauncher or Steam runs as administrator, Windows won't let DS-XIV Desktop close the game. Run them normally. |
| DS-XIV Desktop warns that another PC also uses UPnP | Two PCs at home both ask the router to open DS-XIV's ports; the router opens each port for one PC only, so away from home only one answers. Use Play anywhere (it works for every PC), or turn UPnP off on one of them. At home both work either way. |
| Stutters or blocky video away from home | Lower the **video bitrate** in the app's settings, and check whether Play anywhere says direct or relay. |
| Anything else | DS-XIV Desktop's **Open log folder** button opens its log. [Open an issue](https://github.com/NoName4U/DS-XIV/issues) with what happened and the log. |

## Testing without the Duo

- **Any Android phone** works. On one screen, use Back (or swipe in from the right edge) during the stream for the companion and End.
- **Two screens on a normal phone:** Developer options → **Simulate secondary displays** (e.g. 720p). Android adds a floating "second screen" and the companion goes there, like on the Duo. The Swap button works there too.
- **Away from home:** pair and set up Play anywhere at home, then turn off the phone's Wi-Fi and use mobile data.

## Settings in the app

The gear on the home screen (or **Y** on a controller).

| Section | Setting | What it does |
|---|---|---|
| PCs | Paired PCs | Pairs with DS-XIV Desktop with a code, and lists the paired PCs, each with Unpair. |
| PCs | Play anywhere | Sets up the built-in Tailscale connection for away from home. |
| PCs | PC monitor | Which of the PC's monitors to stream. |
| PCs | Start FFXIV by itself | Starts FFXIV when you open the PC. Only once per app launch, so quitting a stream returns to the list. |
| Video and audio | Video | Resolution, frame rate, bitrate, codec, HDR, frame pacing, the stats overlay. |
| Video and audio | Audio | Stereo or surround, and whether the PC plays sound too. |
| Controls | Controller | Deadzone, button layout, rumble, mouse from the controller, motion, USB controllers. |
| Controls | Touch and mouse | Touchscreen as a trackpad, mouse buttons, on-screen controls. |
| Companion | Show the companion | On the second screen, or the side panel on one screen. The side panel's Monitor, Keyboard and End work either way. |
| Companion | Game on the second screen | Swaps the screens (two screens only). The Swap button does the same. |
| Companion | Connection | The XIV Duo plugin's address (empty = the PC you stream from) and port (default `11436`). |
| App | Updates | Shows the version and checks GitHub for a newer one. |
| App | Language and display | Language, picture-in-picture, warning messages, small box art. |
| App | Every setting | All the video, audio, control, companion and app settings in one list. |

## How it works

```text
          PC                                               Handheld
 ┌──────────────────────────────┐                ┌────────────────────────────┐
 │ DS-XIV Desktop               │   pairing,     │ DS-XIV (Moonlight-based)   │
 │  ├ its own Sunshine ─────────┼── stream ─────▶│  ├ game screen             │
 │  ├ starts/closes FFXIV       │◀─ controller ──┤  │                         │
 │  ├ one-time password relay   │◀── link ──────▶│  │                         │
 │  └ dsxiv-net (Tailscale) ····┼··· anywhere ···│  └ companion screen        │
 │ FFXIV + XIV Duo plugin ──────┼── companion ──▶│     (hotbars, map, chat)   │
 └──────────────────────────────┘                └────────────────────────────┘
```

- **The stream** is [Sunshine](https://github.com/LizardByte/Sunshine) on the PC and a [Moonlight](https://github.com/moonlight-stream/moonlight-android)-based player on the handheld. DS-XIV Desktop runs its own private copy of Sunshine (it doesn't touch one you may already have installed) and configures it for you.
- **The link** (port 11438) is how the app talks to DS-XIV Desktop: pairing, starting and closing FFXIV, the one-time password, switching monitors.
- **The companion** is the XIV Duo plugin's web app, shown on the second screen.
- **Play anywhere** opens the same ports through Tailscale (see Ports below).

## Ports

DS-XIV Desktop uses TCP 11438 (the app's link) and UDP 11439 (finding the PC on Wi-Fi). Its Sunshine uses base port 50989 (TCP 50984, 50989, 50990, 51010; UDP 50998-51000), or the next free base if that's taken, away from the ports a separately installed Sunshine or Apollo uses. A new install also skips the base another DS-XIV PC on the home network uses; a PC keeps its base after that, since the handhelds paired with it know it. The XIV Duo plugin uses 11436. With the router (UPnP) option on, the router is asked to forward these. **Play anywhere** needs no open ports: its helper (`dsxiv-net`) makes these same ports reachable on your tailnet only, and the app opens them on the handheld's 127.0.0.1.

## Building

GitHub Actions builds both programs on every push (`.github/workflows/build.yml`); each run keeps its build as a download on the run's page. On `main`, each version (the app's `versionName`) gets its own release, **DS-XIV x.y.z**, made the first time that version is built and never deleted. Release notes come from that version's section of [CHANGELOG.md](CHANGELOG.md).

```bash
# Android: JDK 21 and the Android SDK (platform 37, NDK 29.0.14206865)
cd android && ./gradlew assembleNonRootRelease
```

```bash
# DS-XIV Desktop: the .NET 10 SDK, on Windows or Linux. One self-contained program per platform:
dotnet publish desktop/DsxivDesktop.csproj -c Release -r win-x64 -o build/win
dotnet publish desktop/DsxivDesktop.csproj -c Release -r linux-x64 -o build/linux
```

```bash
# Play anywhere (Go, net/): tests, the PC helper, and the Android library the app needs in android/app/libs
cd net && go test ./...
GOOS=windows GOARCH=amd64 go build -tags ts_omit_logtail -ldflags "-H windowsgui -s -w" -o dsxiv-net.exe ./cmd/dsxiv-net
GOOS=linux GOARCH=amd64 go build -tags ts_omit_logtail -ldflags "-s -w" -o dsxiv-net ./cmd/dsxiv-net
gomobile bind -target=android/arm64,android/arm,android/amd64 -androidapi 21 -javapkg com.limelight.dsxiv \
  -tags ts_omit_logtail -o ../android/app/libs/dsxivnet.aar ./dsxivnet
```

Release APKs are signed with `android/app/dsxiv-test.keystore` (password `dsxivtest`). It's public on purpose: it only makes each new build install over the last one.

## Logo

The DS XIV logo (the two screens, the aetheryte and the hotbar) and its files are in [assets/branding](assets/branding): app icons, SVGs, the wordmark and its colors.

## Credits and license

DS-XIV is licensed under the **GNU GPL v3.0** (see [LICENSE](LICENSE)).

- [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) (GPL-3.0), the base of the Android app, with moonlight-common-c, ENet, nanors, OpenSSL and Opus.
- [Sunshine](https://github.com/LizardByte/Sunshine) (GPL-3.0), bundled unmodified with DS-XIV Desktop for Windows; on Linux, the distribution's.
- [Avalonia](https://github.com/AvaloniaUI/Avalonia) (MIT), DS-XIV Desktop's window on both platforms, and the [Inter](https://github.com/rsms/inter) font (OFL).
- [DS Forever](https://github.com/Jreese702/DS-Forever) (GPL-3.0), the WoW Forever app that inspired DS-XIV; DS-XIV Desktop runs its private Sunshine the way DS Forever Desktop does.
- [Tailscale](https://github.com/tailscale/tailscale) (BSD-3-Clause), built into both programs for Play anywhere (tsnet). Tailscale is a trademark of Tailscale Inc.; DS-XIV isn't affiliated with it.
- [XIV Duo](https://github.com/NoName4U/XIV-Duo) (MIT), whose plugin and web app the companion shows, itself based on [Thor XIV Companion](https://github.com/PhyroPhyro/thor-xiv-companion) by phyro.
