# Changelog

Each release's notes on GitHub come from its section here.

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
