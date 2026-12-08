# DS-XIV

Play **Final Fantasy XIV** on a dual-screen Android handheld (made with the **Retroid Pocket Duo** in mind): the game streams from your PC to one screen, and a companion with hotbars, map, chat, party and more fills the other. Two programs:

- **DS-XIV** (Android): the stream and the companion, in one app.
- **DS-XIV Desktop** (Windows): the streaming server, pairing, starting and closing the game, and away-from-home access. Nothing else to install or configure for streaming.

```text
PC: DS-XIV Desktop (+ its own Sunshine) ── stream ──▶ DS-XIV: game screen
    FFXIV + XIV Duo plugin ─────────── companion ──▶ DS-XIV: companion screen
```

> Unofficial fan project, not affiliated with Square Enix. FINAL FANTASY XIV © Square Enix Co., Ltd.
> The companion needs [XIVLauncher/Dalamud](https://goatcorp.github.io/), a third-party tool that is against the game's terms. Use it at your own risk.

**Status: 0.5.1. Tested: starting the game from the handheld, the monitor choice, the one-time password box and the End button. New in 0.5.0: picking the monitor from the handheld, and closing FFXIV past its "exit?" question.** What changed in each version: [CHANGELOG.md](CHANGELOG.md) (also in each release's notes).

## What it does

- **One-tap play.** Tap your PC in the app: DS-XIV Desktop starts FFXIV your way and the stream opens.
- **Starts FFXIV your way:** through **Steam** (your Launch Options apply, so XIVLauncher-through-Steam works, and Steam counts your hours), **XIVLauncher**, or the **official launcher**.
- **The companion on the second screen**: the [XIV Duo](https://github.com/NoName4U/XIV-Duo) plugin's hotbars, map, chat, party and more. The controller keeps controlling the game while you tap the companion.
- **Swap screens** with the Swap button on the companion, and **end the stream** with the End button beside it (or the ✕ on the stream on one screen).
- **One-time password** on the device: when XIVLauncher asks for it, a box pops up on the device; type the 6 digits and XIVLauncher logs you in.
- **Any monitor:** pick which of the PC's monitors to stream with the Monitor button in the stream (or Settings in the app, or DS-XIV Desktop's "Stream this monitor").
- **Away from home without a VPN:** DS-XIV Desktop asks your router to open its ports (UPnP), so the stream and the companion work from other networks. If your internet provider makes that impossible (CGNAT), it tells you; [Tailscale](https://tailscale.com/) is the fallback then.
- **Closes FFXIV after you stop streaming**, after a delay you pick (5 minutes by default), unless someone is using the PC.
- **Pairing with a 6-digit code**, no PINs to type.
- **Single-screen phones** work too: an **XIV** button opens the companion beside the stream.

## Set up the PC (once)

1. Download **DS-XIV-Desktop-(version).zip** from the [latest release](../../releases) (or the [test build](../../releases/tag/test-build)), unzip it somewhere permanent, and run **DSXIVDesktop.exe**. Windows may warn because it isn't signed: **More info → Run anyway**.
2. When Windows Firewall asks about **DSXIVDesktop** or **sunshine**, allow **Private networks**.
3. In DS-XIV Desktop's **Settings**, pick how FFXIV starts (**Steam** is the default) and, if FFXIV opens on a monitor other than your main one, pick that monitor under **Stream this monitor**.
4. If DS-XIV Desktop says the **ViGEmBus** controller driver is missing, install it from its link. Without it the controller doesn't work in game.
5. **XIVLauncher:** turn on **Log in automatically**. If your account uses a one-time password, also turn on **Enable XL Authenticator app/OTP macro support**.
6. **XIV Duo plugin** (for the companion): install it in game from its plugin repository; see the [XIV Duo README](https://github.com/NoName4U/XIV-Duo#install).

DS-XIV Desktop lives in the tray. Tick **Start DS-XIV Desktop with Windows** so it's always ready.

## Updating

No uninstalling or unzipping again:

- **DS-XIV Desktop:** when a new version is out, it shows a tray notification and an **Update to x.y.z** button in its **Updates** section. Click it: it downloads, swaps its files and restarts by itself. Settings and paired devices are kept. Keep the DS-XIV-Desktop folder somewhere you own (not Program Files) so it can update itself.
- **DS-XIV on the handheld:** it offers the update when you open it, or use **Settings > DS-XIV companion > Check for updates**. It installs over the old version and keeps your settings. The first time, Android asks you to allow DS-XIV to install apps.

Update both together: each release has both programs with the same version number.

## Set up the handheld or phone (once)

1. Download **DS-XIV-(version).apk** from the same release and install it (allow "Install unknown apps").
2. Open DS-XIV. It offers to **pair with DS-XIV Desktop**: on the same Wi-Fi as the PC, pick your PC and type the 6-digit code DS-XIV Desktop shows. (Later: **Settings → DS-XIV companion → DS-XIV Desktop: pair with a code**.)
3. Tap your PC in the list. FFXIV starts and the stream opens.
4. The first time the companion opens, type the XIV Duo pairing key that `/xivduo` shows in game.

## Testing without the Duo

- **Any Android phone** works. On one screen, tap **XIV** at the top of the stream for the companion.
- **Two screens on a normal phone:** Developer options → **Simulate secondary displays** (e.g. 720p). Android adds a floating "second screen" and the companion goes there, like on the Duo. The Swap button works there too.
- **Away from home:** pair at home first, then turn off the phone's Wi-Fi and use mobile data.

## Settings in the app (Settings → DS-XIV companion)

| Setting | What it does |
|---|---|
| DS-XIV Desktop: pair with a code | Pairs with DS-XIV Desktop (or unpairs). |
| Game on the second screen | Swaps the screens. The Swap button does the same. |
| Show the companion | On the second screen, or the side panel on one screen. |
| Start this app by itself | Starts when you open the PC. Default **FINAL FANTASY XIV**; empty = choose by hand. Only once per app launch, so quitting a stream returns to the list. |
| Side panel button | The **XIV** button on single-screen devices. |
| Plugin port | XIV Duo's port, default `11436`. |
| Companion address | Empty = the PC you stream from. |

## Ports

DS-XIV Desktop uses TCP 11438 (the app's link) and UDP 11439 (finding the PC on Wi-Fi). Its Sunshine uses base port 50989 (TCP 50984, 50989, 50990, 51010; UDP 50998-51000), or the next free base if that's taken, away from the ports a separately installed Sunshine or Apollo uses. The XIV Duo plugin uses 11436. With **Play away from home** on, the router is asked to forward these.

## Building

GitHub Actions builds both programs on every push (`.github/workflows/build.yml`). Each version (the app's `versionName`) gets its own release, **DS-XIV x.y.z**, made the first time that version is built and never deleted. The **test-build** pre-release is replaced on every push, so it always holds the newest build. Release notes come from that version's section of [CHANGELOG.md](CHANGELOG.md).

```bash
# Android: JDK 21 and the Android SDK (platform 37, NDK 29.0.14206865)
cd android && ./gradlew assembleNonRootRelease
```

```bash
# DS-XIV Desktop: any .NET SDK 6+ (Linux works too)
dotnet build desktop/DsxivDesktop.csproj -c Release
```

Release APKs are signed with `android/app/dsxiv-test.keystore` (password `dsxivtest`). It's public on purpose: it only makes each new build install over the last one.

## Credits and license

DS-XIV is licensed under the **GNU GPL v3.0** (see [LICENSE](LICENSE)).

- [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) (GPL-3.0), the base of the Android app, with moonlight-common-c, ENet, nanors, OpenSSL and Opus.
- [Sunshine](https://github.com/LizardByte/Sunshine) (GPL-3.0), bundled unmodified with DS-XIV Desktop.
- [DS Forever](https://github.com/Jreese702/DS-Forever) (GPL-3.0), the WoW Forever app that inspired DS-XIV; DS-XIV Desktop runs its private Sunshine the way DS Forever Desktop does.
- [XIV Duo](https://github.com/NoName4U/XIV-Duo) (MIT), whose plugin and web app the companion shows, itself based on [Thor XIV Companion](https://github.com/PhyroPhyro/thor-xiv-companion) by phyro.
