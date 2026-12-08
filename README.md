# DS-XIV

Play **Final Fantasy XIV** on a dual-screen Android handheld (made with the **Retroid Pocket Duo** in mind): the game streams from your PC to the top screen, and a companion with hotbars, map, chat, party and more runs on the bottom screen. It's one app; you don't juggle Moonlight and a separate companion.

```text
PC: FFXIV + XIV Duo plugin + Sunshine/Apollo ──stream──▶ DS-XIV top screen (the game)
                     └──────────────companion──────────▶ DS-XIV bottom screen (XIV Duo)
```

> Unofficial fan project, not affiliated with Square Enix. FINAL FANTASY XIV © Square Enix Co., Ltd.
> The companion needs [XIVLauncher/Dalamud](https://goatcorp.github.io/), a third-party tool that is against the game's terms. Use it at your own risk.

**Status: first test version (0.1.0).** It hasn't been tried on a real device yet.

## What's in this version

- **Streaming** with Moonlight's engine (DS-XIV is built on [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android)), so it works with [Sunshine](https://github.com/LizardByte/Sunshine) or [Apollo](https://github.com/ClassicOldSong/Apollo) on the PC.
- **The companion on the second screen.** While a stream runs, the other screen shows the [XIV Duo](https://github.com/NoName4U/XIV-Duo) plugin's companion, loaded from the same PC. The controller keeps controlling the game while you tap the bottom screen; it only switches to typing while a text box (chat, the pairing key) is open.
- **Works away from home the same way the stream does.** The companion uses the address the stream uses, so if you stream over a VPN such as Tailscale, the bottom screen works there too.
- **Single-screen phones:** an **XIV** button at the top of the stream opens the companion as a side panel.
- **Auto-start:** set an app name (like `FINAL FANTASY XIV`) and it starts as soon as you open your PC in the app.

Coming later: a DS-XIV program for the PC that sets Sunshine up for you, pairing with a short code, built-in away-from-home connection (no separate VPN app), a screen-swap button, and closing the game after you stop streaming.

## Set up the PC (once)

1. **XIV Duo plugin.** Install it in game from XIV Duo's plugin repository (see the [XIV Duo README](https://github.com/NoName4U/XIV-Duo#install)). If you already use XIV Duo, nothing to do.
2. **Sunshine or Apollo.** Install one of them on the PC and open its web page (Sunshine: `https://localhost:47990`).
3. **Add FFXIV as an app** in its **Applications** page. Pick the line that matches how you start the game, and put it under **Detached Commands**:

   | You start FFXIV with | Detached command |
   |---|---|
   | Steam (including Steam with XIVLauncher in its Launch Options) | `steam://rungameid/39210` |
   | XIVLauncher directly | the full path to `XIVLauncher.exe`, usually `C:\Users\<you>\AppData\Local\XIVLauncher\XIVLauncher.exe` |

   Name the app **FINAL FANTASY XIV**. Starting through Steam runs the game exactly like pressing Play in Steam: your Launch Options apply and Steam counts your hours.
4. **XIVLauncher auto-login.** In XIVLauncher, tick **Log in automatically**, so the game starts with no clicks on the PC. If your account uses a one-time password, XIVLauncher asks for it on the PC (a way to enter it from the handheld is planned).
5. **Firewall.** When Windows asks, allow FFXIV and Sunshine/Apollo on **Private networks**.

## Set up the handheld or phone (once)

1. Download the newest APK from the **[test build](../../releases/tag/test-build)** release (or a numbered release once there is one) and install it. Allow "Install unknown apps" when asked.
2. Open **DS-XIV**, tap your PC (or **+** to type its address) and pair: it shows a PIN to type into Sunshine/Apollo's **PIN** page.
3. Optional: in **Settings → DS-XIV companion**, set **Start this app by itself** to `FINAL FANTASY XIV`.
4. Start FFXIV from the app list. The first time the companion opens, type the XIV Duo **pairing key** that `/xivduo` shows in game.

## Testing without the Duo

- **Any Android phone or tablet** works for streaming and the companion. On one screen, tap **XIV** at the top of the stream to open the companion beside it.
- **Two-screen behaviour on a normal phone:** turn on Developer options, then **Settings → Developer options → Simulate secondary displays** and pick a size (for example 720p). Android adds a small floating "second screen"; DS-XIV puts the companion there, like on the Duo.
- **Away from home:** install [Tailscale](https://tailscale.com/) on the PC and the phone, add the PC in DS-XIV by its Tailscale address (100.x.x.x), and turn off the phone's Wi-Fi.

## Known limits of this version

- **No screen swap yet.** The stream opens on whichever screen DS-XIV was started on, and the companion takes the other one. If they end up the wrong way round on the Duo, start DS-XIV from the top screen (or use the Duo's own setting for which screen an app opens on).
- **Starting from the PC side:** Sunshine/Apollo starts FFXIV, but nothing closes it when you stop streaming; quit the game as usual.
- **The companion needs the XIV Duo plugin**, so it needs XIVLauncher. Without it you still get the stream; the bottom screen just waits for the plugin.

## Settings (Settings → DS-XIV companion)

| Setting | What it does |
|---|---|
| Show the companion | On the second screen while streaming, or the side panel on one screen. |
| Start this app by itself | App name to start when you open the PC. Empty = off. Only once per app launch, so quitting a stream returns to the list. |
| Side panel button | The **XIV** button on single-screen devices. |
| Plugin port | XIV Duo's port, default `11436`. |
| Companion address | Empty = the PC you stream from. Set it if the plugin runs on a different machine, or enter a full `http://` link. |

## Building

GitHub Actions builds the APK on every push (`.github/workflows/android.yml`) and puts it in the **test-build** pre-release; tags `v*` make a normal release. To build yourself you need JDK 21 and the Android SDK with platform 37 and NDK 29.0.14206865:

```bash
cd android
./gradlew assembleNonRootRelease
```

Release builds are signed with `android/app/dsxiv-test.keystore` (password `dsxivtest`). The key is public on purpose: it only makes each new build install over the last one.

## Credits and license

DS-XIV is licensed under the **GNU GPL v3.0** (see [LICENSE](LICENSE)).

- [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android) (GPL-3.0), the base of the Android app, with moonlight-common-c, ENet, nanors, OpenSSL and Opus (licenses in `android/`).
- [XIV Duo](https://github.com/NoName4U/XIV-Duo) (MIT), whose plugin and companion web app the bottom screen shows, itself based on [Thor XIV Companion](https://github.com/PhyroPhyro/thor-xiv-companion) by phyro.
- [DS Forever](https://github.com/Jreese702/DS-Forever), the WoW Forever app that inspired the idea.
