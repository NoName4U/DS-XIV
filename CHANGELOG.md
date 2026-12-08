# Changelog

Each release's notes on GitHub come from its section here.

## [0.3.1] - 2026-12-08

### Fixed
- **"Failed to start FINAL FANTASY XIV (error -1)" when tapping the game.** DS-XIV Desktop's streaming server (the portable Sunshine) isn't allowed to start other programs, so the helper command it ran at stream start failed and Sunshine refused to start the stream. Sunshine no longer runs any commands. Instead, the DS-XIV app tells DS-XIV Desktop directly when the stream connects, and DS-XIV Desktop starts FFXIV your way (Steam, XIVLauncher or the official launcher).

### Changed
- **Closing FFXIV after the stream** is driven by the app too. It reports the stream's end, plus a heartbeat every minute while you play. If the heartbeat stops for 3 minutes (the connection dropped or the handheld turned off), DS-XIV Desktop treats the stream as ended and its countdown to close FFXIV starts.
- Update both programs: DS-XIV Desktop 0.3.1 needs DS-XIV 0.3.1 on the handheld to start the game.

## [0.3.0] - 2026-12-08

Updates with one button, on both sides. From this version on, you never need to uninstall or unzip again.

### DS-XIV Desktop
- **Update button.** A new **Updates** section shows your version and whether a newer one is out. **Update to x.y.z** downloads it, checks it against the release's checksum, swaps the files, and restarts DS-XIV Desktop by itself. Settings, paired devices and the stream's pairing are kept.
- **Checks by itself** when it starts and every 6 hours, and shows a tray notification when there's an update. You can turn this off (**Check for updates automatically**).
- **Safe if something goes wrong.** If the files can't be swapped, the old ones are put back and the old version starts again. If DS-XIV Desktop is in a folder it can't change (like Program Files), it tells you instead of half-updating.
- **What's new** link to the release notes.
- Fixed: the pairing instructions pointed to a menu that doesn't exist. They now say Settings > DS-XIV companion > DS-XIV Desktop: pair with a code.

### DS-XIV (Android)
- **Update prompt.** When the PC list opens (at most every 12 hours), DS-XIV checks for a newer version and offers **Update now**, **What's new** or **Later**.
- **Settings > DS-XIV companion > Check for updates** checks right away and shows your version.
- **Installs over the old version**, keeping all settings and your paired PC. The download is checked against the release's checksum first. Android asks once to allow DS-XIV to install apps, then asks you to confirm each update.

### Releases
- Every version now keeps its own release, which is never deleted. Only **test-build** is replaced on each build.
- The build stops if the Android app and DS-XIV Desktop have different version numbers, since each finds its updates by version.

## [0.2.0] - 2026-12-08

The first full build: the Android app and the new Windows program, DS-XIV Desktop, work together. Not yet tested on a real device.

### New: DS-XIV Desktop (Windows)
- **Its own streaming server.** Bundles and runs a private copy of Sunshine with its own ports and settings, so there's nothing to install or configure, and a Sunshine or Apollo you already have is left alone.
- **Pairing with a 6-digit code.** The code changes every 10 minutes and after each use. DS-XIV Desktop types the stream's pairing PIN into Sunshine for you.
- **Starts FFXIV your way:** through Steam (Launch Options apply and Steam counts your hours), XIVLauncher, the official launcher, or not at all. It won't start a second copy if the game is already running.
- **Closes FFXIV after you stop streaming,** after a delay you choose (5 minutes by default, 0 = never). It leaves the game open if someone is using the PC.
- **Passes your one-time password to XIVLauncher** when you type it on the handheld.
- **Away from home without a VPN:** asks the router (UPnP) to open the streaming, companion and DS-XIV ports, and shows your public address. It tells you if your internet provider makes that impossible (CGNAT).
- **Warns if the ViGEmBus controller driver is missing,** with a link to it. Without it the handheld's controller doesn't work in game.
- Runs in the tray, with an option to start with Windows.

### New in the Android app
- **Pair with DS-XIV Desktop** (offered on first launch, and in Settings > DS-XIV companion): finds the PC on your Wi-Fi, takes the code, adds the PC and pairs the stream in one go.
- **Swap screens:** a Swap button on the companion screen moves the game to the other screen and the companion to this one. Also in Settings as "Game on the second screen".
- **One-time password box** on the companion screen while the game is starting.
- **Auto-start** now defaults to FINAL FANTASY XIV, so tapping your PC starts the game.
- Tells DS-XIV Desktop when a stream starts and ends.

## [0.1.0] - 2026-12-08

First test version of the Android app.

- Streaming based on Moonlight for Android 12.2, with its own app name and ID so it installs next to Moonlight.
- The XIV Duo companion on the second screen while streaming. The controller stays on the game while you tap the companion; the companion takes the keyboard only while a text box is open.
- On a single-screen phone, an XIV button opens the companion as a side panel.
- The companion uses the same address as the stream, so it works wherever the stream works.
- Optional auto-start of an app by name when you open a PC.
