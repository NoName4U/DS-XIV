# Changelog

Each release's notes on GitHub come from its section here.

## [0.9.5.1] - 2026-12-18

### On the handheld
- **The game list (Desktop / FINAL FANTASY XIV) has the new look too:** big glossy tiles in the middle of the screen, a green "Running" badge, and the teal ring around the selected game. A card under them names the selected game and says what A does.
- **Fixed: the companion page could close the whole app.** The page runs in its own process; when that process crashed (for example while changing XIV Duo's look), Android closed DS-XIV with it, stream and all. Now DS-XIV loads the page again and the stream carries on.
- **New: Settings → App → Last problem report.** It shows up after DS-XIV closes on an error or the companion page crashes, with a Share button, so the report can be sent along. It holds only the error and where it happened: no addresses, keys or passwords.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.5] - 2026-12-18

### On the handheld
- **A new look.** A navy-to-plum background with glass cards, glossy colored tiles and a teal ring around whatever the controller has selected. The home screens (both screens on the Retroid Pocket Duo), Settings, the game list, the bottom-screen keyboard and the one-time password popup all use it.
- **OLED black.** Settings → App → OLED black switches every screen to true black, with near-black cards and thin outlines. It saves power on OLED screens, and the companion page is told about it too.
- **The one-time password popup is new:** a card with six boxes for the digits, and Send / Not now buttons. With two screens the number pad still opens on the bottom screen.
- **The keyboard has colored keys:** teal Enter, red ⌫, purple ?123, gray Hide and orange Full/Half, with glass letter keys (black on OLED).
- **XIV Duo pairs by itself.** DS-XIV Desktop reads XIV Duo's pairing key from the plugin's settings on the PC and passes it to the paired handheld, which opens the companion with it. No key to type. It only goes to handhelds paired with DS-XIV Desktop, and it's never written to a log.
- **Ready for XIV Duo's DS-XIV mode.** The companion page now knows it runs inside DS-XIV, on which screen, and in which look. A newer XIV Duo can show its own DS-XIV button: it opens a stream menu with what's playing, the connection, and Keyboard, Swap, Monitor and End (plus Close panel on a phone). It also gets the connection numbers every second. Once XIV Duo shows its button, DS-XIV's own bar over the page goes away, and it comes back if the page drops. With an older XIV Duo, nothing changes.
- Back closes the stream menu first.

### DS-XIV Desktop
- Sends XIV Duo's pairing key and port to paired handhelds. It reads `xivduo.json` from the plugin's newest version folder, or else from XIVLauncher's folder (`%AppData%\XIVLauncher` on Windows, `~/.xlcore` or the Flatpak folder on Linux). There's no key to send when XIV Duo is set not to need one.

## [0.9.4.3] - 2026-12-17

### On the handheld
- **Fixed: the a–l row was missing from the keyboard when typing into the companion** (like XIV Duo's pairing key). The 0.9.4.1 fix for the stretched row squashed that row to nothing in the smaller keyboard.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.4.2] - 2026-12-17

### On the handheld
- **Swap now moves the companion to the top screen too.** With the game on the second screen (Swap, or "Game on the second screen"), the companion opens on the main screen instead of leaving the app's own screen there. Android only lets the companion's usual window go on a second screen, so on the main screen it opens as its own screen. It still never takes the controller, which keeps playing the game.
- If the companion can't be shown on the other screen at all, the stream's buttons (End, Swap, Monitor, Keyboard) move to the slide-in panel on the game's screen, so you're never left without them.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.4.1] - 2026-12-17

### On the handheld
- **Fixed: the bottom-screen keyboard's middle row stretched down the whole screen.** The gaps at each end of the a–l row grew to fill all the room they were given.
- **A stream that can't start on the second screen no longer blocks every stream.** If the last stream opened on the second screen (Swap, or "Game on the second screen") closed or crashed before it got going, the next one opens on the main screen again and says so.
- If the companion can't be shown on the other screen, the stream carries on without it instead of closing.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.4] - 2026-12-17

### On the handheld
- **Typing on two screens (Retroid Pocket Duo, AYN Thor).** Android's keyboard always opened on the top screen and typed into the game, even when you'd tapped a box in the companion. DS-XIV now has its own keyboard on the bottom screen, with a line saying where it types:
  - Tapping a text box in the companion (like XIV Duo's pairing key) types into that box.
  - The Keyboard button types into the game, and the game stays in view on the top screen.
  - The one-time password box stays on the top screen, with a number pad on the bottom screen.
  - When it types into the top screen (the game, the one-time password), the keyboard fills the whole bottom screen for bigger keys. Tap **Half** for the smaller one that leaves the companion in view, or **Full** to go back; it remembers your choice.
- On one screen, nothing changes: Android's keyboard is used as before.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.3] - 2026-12-17

### On the handheld
- **Pairing uses your Wi-Fi when the PC is on it.** If Play anywhere is on and the PC also shows up on the same Wi-Fi, Pair now goes over the Wi-Fi. Before, it could go through Play anywhere instead, and fail when the PC had Play anywhere turned off (the 6-digit code went through, the stream pairing didn't). If you tap the Play anywhere entry yourself, that's still what's used.
- **Play anywhere as a fallback.** If pairing over the Wi-Fi fails and the PC is also listed through Play anywhere, the app tries once more that way by itself. On Wi-Fi that keeps devices apart (hotels, work, school), the PC doesn't show up on the Wi-Fi at all, so Play anywhere is used straight away, as before.

### DS-XIV Desktop
- No changes, only the version number.

## [0.9.2] - 2026-12-10

### DS-XIV Desktop
- **FFXIV Free Trial on Steam.** **Settings → Start FFXIV with** has a new choice, **Steam: FFXIV Free Trial**. On Steam, the trial is a separate game from the full one, so the Steam choice couldn't start it. XIVLauncher and the official launcher already work with trial accounts (in XIVLauncher, tick **Free Trial account**). The README has a short Free Trial section.

### On the handheld
- No changes, only the version number.

## [0.9.1.1] - 2026-12-10

A small fix on top of 0.9.1.

### On the handheld
- **The companion screen no longer shows the plugin's web address.** The top of the Companion screen shows the PC's name instead of `http://(address):11436/`, and the waiting message doesn't repeat it. The address only mattered when something was wrong, and the message already says what to check.

### DS-XIV Desktop
- Shows and compares a fourth version number (like 0.9.1.1), so a hotfix is offered once and not again after it's installed.

## [0.9.1] - 2026-12-10

### On the handheld
- **The companion screen explains what's missing.** While it waits, it asks DS-XIV Desktop whether the XIV Duo plugin is set up on the PC, and says what to do: it's installed and starts with FFXIV; it isn't installed yet (with the in-game steps, skipping the repository step if it's already added); FFXIV runs but the plugin doesn't answer (check `/xlplugins`); XIVLauncher wasn't found; or the plugin runs but this device can't reach it. An **XIV Duo setup guide** button opens the plugin's install steps.
- The Companion button on the home screen uses the paired PC when no PC is picked yet, instead of "No PC yet".
- **Settings, reorganized.** The Settings screen now has five sections: **PCs** (paired PCs, Play anywhere, PC monitor, start FFXIV by itself), **Video and audio**, **Controls** (controller; touch and mouse), **Companion** (show it, game on the second screen, its connection) and **App** (updates, language and display, setup guide). Each **Change** opens only its own settings, in groups (for video: Quality, Smoothness, Picture, Stats). Before, almost everything was behind **Stream → Controls and advanced**, one long list that also had the updates and the DS-XIV options. **App → Every setting** still opens everything in one list, grouped the same way.
- **The settings pages look like the Settings screen.** Each page has the same header (a back button and its title), its settings in rounded cards on the DS-XIV background, switches instead of checkboxes, and the same text styles. Before, they were Android's plain list.

### DS-XIV Desktop
- **Home shows whether the companion is set up.** A new **Companion (XIV Duo plugin)** line checks the PC for the plugin, even with FFXIV closed: running, installed (it starts with FFXIV), not installed (with a **How to set up** button), or XIVLauncher not found. It also warns when FFXIV starts with the official launcher, which doesn't load plugins.

## [0.9.0] - 2026-12-10

### Everywhere
- **A new logo: the Aetheryte.** The two screens now show an aetheryte crystal with its ring on top and a hotbar below. It's the new app icon (with a themed-icon layer for Android 13 and newer), the Android TV banner, DS-XIV Desktop's window, taskbar and app-menu icon, the README header and GitHub's social preview. The logo files are in `assets/branding`.

### On the handheld
- **Every paired PC in one list.** **Settings → DS-XIV Desktop → Manage** lists each PC this device is paired with (say a Windows PC and a Steam Deck), each with its own **Unpair**. Settings shows their names too.
- **The stream starts again by itself after the PC's stream server restarts.** When a stream fails because Sunshine is restarting on the PC (a setting changed, or DS-XIV Desktop just started), the app waits for it, up to a minute, and starts the stream again, instead of asking you to try again. Twice at most.
- Menu paths in messages now match the Settings screen (**Settings → DS-XIV Desktop**, **Settings → Play anywhere**).

### DS-XIV Desktop
- **A new install picks stream ports no other DS-XIV PC at home uses.** It asks the home network which ports other DS-XIV PCs use and takes a different set. A PC that already has its ports keeps them, so phones paired with it keep working.
- **A warning when two PCs at home use UPnP.** If another DS-XIV PC on the network also asks the router to open its ports, Settings says so: the router opens each port for one PC only, so away from home only one answers. Play anywhere works for every PC. At home both work either way.
- The pairing hint says where to pair in the app (**Settings → DS-XIV Desktop → Pair**).

### Docs
- The README has a **Windows guide**, a **Linux guide** and **Steam Deck** notes, screenshots of DS-XIV Desktop, and more troubleshooting (re-pairing, the stream server restarting, a missing monitor, Sunshine's "Hang detected", UPnP on two PCs).

## [0.8.16] - 2026-12-10

### DS-XIV Desktop on Windows
- **Install driver installs the controller driver for you.** When the handheld's controls can't reach games (the ViGEmBus driver is missing), Home's **Install driver** button now downloads ViGEmBus 1.22.0, checks the download, and installs it with a progress bar; Windows asks for permission once. DS-XIV Desktop then restarts its stream server so it uses the driver (after the stream, if one is running). Before, the button only opened the driver's download page.
- ViGEmBus is retired but still works on Windows 10 and 11, and FFXIV needs nothing more than the Xbox controller it provides. Sunshine's newer Virtual HID Driver is a paid alternative; if you license it, Sunshine uses it on its own.

### On the handheld
- No changes, only the version number.

## [0.8.15] - 2026-12-10

### DS-XIV Desktop
- **Settings that restart the stream server no longer get in the way of a stream.** After a change like the UPnP switch, DS-XIV Desktop waits 3 seconds: quick flips make one restart, and none if you end where you started. If a stream is running, the restart waits until it ends (Home says "restarts with the new settings when the stream ends"). Before, five quick flips restarted Sunshine five times, and a stream starting in between failed with "error 0".

### On the handheld
- **A clearer message while the PC's stream server restarts.** If a stream fails to start because Sunshine is restarting on the PC, the app now says so ("Try again in a few seconds") instead of "Failed to start (error 0)" and a list of ports.

## [0.8.14] - 2026-12-10

### On the handheld
- **The app now says why FFXIV didn't start.** When a PC streams fine but its DS-XIV Desktop doesn't know this device (it was paired with another PC since, or forgotten there), starting FFXIV shows: "FFXIV can't start by itself: DS-XIV Desktop on this PC doesn't know this device", with where to pair. Before, it just streamed the desktop without a word.

### DS-XIV Desktop
- **Home says when an unpaired device knocks:** "SM-S942U tried to connect, but it isn't paired with this PC", with what to do. The log notes it too.
- **Fixed: the second monitor could disappear from the app's monitor list** for a few seconds after a setting restarted the stream server (turning UPnP on or off, say). Sunshine lists the monitors a few seconds after it starts; until then DS-XIV Desktop now keeps the list it had.

## [0.8.13] - 2026-12-10

### On the handheld
- **Fixed: FFXIV didn't start on one PC after pairing with another.** The app kept the DS-XIV pairing of only one PC, so pairing with a second PC (a Steam Deck, say) replaced the first one's. Streaming the first PC then showed only its desktop: the app asked it to start FFXIV with the other PC's pairing, and it said no. The app now keeps a pairing for each PC and uses the right one for the PC you stream. Pair once more with any PC whose pairing was replaced (Settings → DS-XIV companion → pair with a code); after that, each PC keeps its own.
- Unpairing or deleting one PC forgets only that PC's pairing.

### DS-XIV Desktop
- No changes, only the version number.

## [0.8.12] - 2026-12-10

### DS-XIV Desktop
- **The paired list is now accurate.** Each device shows when it was last used and has its own **Forget** button. A device that pairs again replaces its old entry instead of being listed twice.
- **Forget all devices also clears Sunshine's pairings,** so every device really has to pair again. Forgetting one device removes its Sunshine pairing too.

### DS-XIV Desktop on Linux
- **Install Sunshine now installs the fixed Sunshine straight away** (Flathub's, plus Sunshine's own 2026.1209.32134 build with the screen capture fix from 0.8.10), so a new PC doesn't need Update Sunshine afterwards.
- Once Flathub ships a Sunshine at least as new as the fixed build, DS-XIV Desktop goes back to Flathub's by itself.

### On the handheld
- **Unpairing tells the PC.** Unpair DS-XIV Desktop (Settings → DS-XIV companion), Unpair, or deleting the PC from the list now also asks DS-XIV Desktop to forget this device, so the PC no longer says it's paired. If the PC is off, use Forget in DS-XIV Desktop.

## [0.8.11] - 2026-12-10

### DS-XIV Desktop
- **Auto uses HEVC on the Steam Deck again.** Since 0.8.4, a handheld with its codec set to Auto picked H.264 for Linux PCs with AMD graphics, after HEVC looked blocky on a hotel connection. With the fixed Sunshine from 0.8.10, HEVC streams cleanly on home Wi-Fi and feels the same as H.264, and it gives a sharper picture at the same bitrate. Choosing H.264 in the handheld's settings still works as before.

### On the handheld
- No changes, only the version number. It follows DS-XIV Desktop's choice from the next stream.

## [0.8.10] - 2026-12-09

### DS-XIV Desktop on Linux
- **Found the real cause of streams failing on the Steam Deck** ("No video received from host", "Failed to start FINAL FANTASY XIV (error 0)", then Sunshine crashing with "Hang detected"). It's a bug in Flathub's Sunshine (2026.914): Sunshine asks the desktop for the screen and only then starts listening for the answer. Since 0.8.6, KDE answers right away (no prompt), so the answer can come before Sunshine listens, and Sunshine then waits forever. That's why it failed at random, sometimes on the first stream. Sunshine fixed this in November, but Flathub doesn't have that version yet.
- **New: Update Sunshine.** When DS-XIV Desktop sees a Sunshine with this bug, Home says so, and Settings → Linux setup has an **Update Sunshine** button. It installs Sunshine's own build 2026.1209.32134 (which has the fix) for your user, with no password, and DS-XIV Desktop uses it from then on. Flathub's Sunshine stays installed and untouched. Your pairing and settings carry over.
- With the fixed Sunshine, DS-XIV Desktop no longer restarts Sunshine after each stream (the 0.8.8 workaround, which didn't fix this).

### On the handheld
- No changes, only the version number.

## [0.8.9] - 2026-12-09

### On the handheld
- **Ending a stream now really ends it.** Before, End only disconnected the handheld and left the stream's session open on the PC, so the app offered "Resume". On a Steam Deck, resuming failed ("Failed to start FINAL FANTASY XIV (error 0)"). Now the session on the PC ends with the stream, and the next tap starts a fresh one. FFXIV itself keeps running on the PC as before (DS-XIV Desktop closes it a few minutes later, or use "End and close FFXIV").

### DS-XIV Desktop
- No changes, only the version number.

## [0.8.8] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: on a Steam Deck, every second stream failed** ("No video received from host" or "Failed to start FINAL FANTASY XIV"), and Sunshine crashed. This Sunshine gets the screen from the desktop only once per start: the next stream waited forever for it, and Sunshine gave up ("Hang detected"). DS-XIV Desktop now starts Sunshine fresh a few seconds after each stream ends, so every stream is a first one. This only happens on Linux PCs where Sunshine captures the screen through the desktop's screen sharing (Sunshine from Discover, or the AppImage).

### On the handheld
- No changes, only the version number.

## [0.8.7] - 2026-12-09

### On the handheld
- **On a phone (one screen), Back now opens the side panel** with End, Monitor, Keyboard and the companion, instead of dropping the stream. Use the Back button or your phone's back swipe; Back again closes the panel. End in the panel ends the stream properly. The edge swipe and holding Select still work, and the hint about it shows again for the next few streams.

### DS-XIV Desktop
- No changes, only the version number.

## [0.8.6] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: on a Steam Deck (KDE Plasma), only the first stream worked.** Each new stream asked again on the PC to share the screen. With nobody there to allow it, the handheld gave up, Sunshine hung and restarted ("Hang detected"), and the handheld then said it couldn't start FINAL FANTASY XIV. DS-XIV Desktop now gives Sunshine from Discover (Flatpak) KDE's permission to share the screen without asking each time, the same permission KDE's own settings can give.

### On the handheld
- No changes, only the version number.

## [0.8.5] - 2026-12-09

### DS-XIV Desktop
- **Fixed: pairing again failed with "The client is not authorized. Certificate verification failed (401)"** or "A pairing session with this uniqueid already exists (409)". Each time a handheld paired again, Sunshine added it to its list once more, and this Sunshine refuses a device it lists more than once. DS-XIV Desktop now removes a device's old Sunshine pairing before it pairs again, and cleans up devices listed more than once when Sunshine starts.
- **Fixed on Linux: opening DS-XIV Desktop while it was already running started a second copy.** The two kept stopping each other's Sunshine ("stopped unexpectedly (code 137)" over and over). Now the second one just shows the running window.

### On the handheld
- No changes, only the version number.

## [0.8.4] - 2026-12-09

### Streaming from a Linux PC with AMD graphics (Steam Deck)
- **Your codec choice wins again.** 0.8.3 turned HEVC off on these PCs altogether. Now DS-XIV Desktop offers it again, and the handheld uses H.264 for these PCs only while **Change codec settings** is on Auto (the default). Pick HEVC (or AV1) there and the stream uses it. Windows and other PCs are unchanged.

**Update both apps.**

## [0.8.3] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: blocky, colorful patches in the video from a Steam Deck** (or another Linux PC with AMD graphics). Its HEVC video broke up on the phone, and H.264 was clean, so DS-XIV Desktop now has Sunshine send H.264 on these PCs. No setting to change on the handheld. Windows and NVIDIA PCs are unchanged.

### On the handheld
- No changes, only the version number.

## [0.8.2] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: broken, blocky, colorful video when streaming from a Steam Deck** (and possibly other AMD Linux PCs). Newer Sunshine encodes the video with its new Vulkan encoder first, which on the Steam Deck streams broken pictures. DS-XIV Desktop now has Sunshine use VA-API, the proven encoder that Steam Remote Play uses on the Deck. If VA-API doesn't work on a PC (NVIDIA, say), Sunshine picks its own encoder like before.

### On the handheld
- No changes, only the version number.

## [0.8.1] - 2026-12-09

### Play anywhere
- **Fixed: scrambled, colorful blocks instead of the game when Play anywhere goes through a Tailscale relay.** When the handheld and the PC can't reach each other directly (hotel or work Wi-Fi that keeps devices apart, some mobile networks), Tailscale passes the stream through one of its relay servers. On the way there it holds only 32 packets at a time and drops the rest, and each full frame of video is hundreds of packets sent at once. DS-XIV Desktop now sends those packets at a pace the relay keeps up with, and adjusts the pace when Tailscale reports drops. In a test with a slow relay, a full frame went from losing about 9 in 10 packets to arriving nearly whole.
- **The handheld lowers the stream's bitrate through a relay** (to 8 Mbps, if yours is higher) and says so when the stream starts. A relay has much less room than a direct connection. Direct connections and home Wi-Fi are unchanged.

**Update both apps:** the fix for the picture is in DS-XIV Desktop.

## [0.8.0] - 2026-12-09

### On the handheld
- **Pair through Play anywhere.** When the handheld can't reach the PC on the Wi-Fi (hotels, guest networks, school or work Wi-Fi that keeps devices apart), the pair screen now has **Pair through Play anywhere**. Set up Play anywhere in DS-XIV Desktop first (Play anywhere → Set up → sign in). Then on the handheld, tap the button, sign in to the same Tailscale account, pick your PC, enter the code shown in DS-XIV Desktop and tap Pair. The handheld finds the PC and pairs with it over the internet instead.

### DS-XIV Desktop
- No changes, only the version number.

## [0.7.9] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: the handheld couldn't find or pair with a PC whose firewall is on** (firewalld, which some Steam Decks and Fedora have running). DS-XIV Desktop now checks the firewall. If it blocks the handheld, the DS-XIV link line on Home turns red with a **Fix** button, and there's a new **Firewall** line in Settings → Linux setup. Fix opens only DS-XIV's ports (the link, discovery, the XIV Duo plugin and the stream), asking for your password once.

### On the handheld
- No changes, only the version number.

## [0.7.8] - 2026-12-09

### DS-XIV Desktop on Linux
- **Fixed: Sunshine from Discover (Flatpak) kept stopping and starting.** Stopping or restarting it left the real Sunshine running in the background, holding its ports, so the next start failed ("stopped unexpectedly (code 0)"). Its ports could also change, which confuses pairing. DS-XIV Desktop now ends its own Sunshine properly, and cleans up one left over from before when it starts. A Sunshine you run yourself is left alone.

### On the handheld
- **Pairing says why it can't reach the PC:** the PC answered but DS-XIV Desktop didn't; the PC can't be reached at all (not the same Wi-Fi, a guest network, a router that keeps Wi-Fi devices apart, or a firewall); or the address isn't one.

### Builds
- Releases build once instead of twice, and reuse the Play anywhere library when it hasn't changed, so they're out sooner.

## [0.7.7] - 2026-12-09

### DS-XIV Desktop on Linux
- **Install Sunshine now installs it for you.** One click downloads Sunshine and starts it, with nothing to look up: from Flathub (the same Sunshine Discover installs), or Sunshine's AppImage if the PC has no Flatpak.
- **Fixed: "can't capture the screen" when the screen capture worked.** Sunshine tries a few ways to capture the screen and notes the ones that fail before it settles on one that works. DS-XIV Desktop read those notes as a failure. Now it only reports a problem when Sunshine really has none that works.
- **Sunshine from Discover (Flatpak) or an AppImage on a Wayland desktop now uses the desktop's screen sharing.** The first time, the desktop asks which screen to share. Before, it could stream a black screen.
- **The Screen capture line's button now says Try again** for a Flatpak or AppImage Sunshine. It restarts Sunshine instead of explaining why there's no fix.

### On the handheld
- No changes, only the version number.

## [0.7.6] - 2026-12-09

### DS-XIV Desktop on Linux
- **Finds Sunshine from Discover (the Steam Deck's app store) and other Flatpak installs.** Before, it only looked for Sunshine installed by the distribution.
- **A new Search button** in Settings → Linux setup looks for Sunshine everywhere it usually is: the distribution's package, the Flatpak, Homebrew, and Sunshine AppImages in your home folder, Downloads, Desktop or Applications. It starts using the one it finds right away, with no restart. **Choose...** also takes effect right away now.
- **An AppImage you downloaded doesn't need its "run" permission set by hand** anymore: DS-XIV Desktop sets it.
- **Fixed: DS-XIV Desktop stopped the computer from logging out, restarting or shutting down** ("Logout canceled by DS-XIV Desktop"). It now quits when the session ends.

### On the handheld
- No changes, only the version number.

## [0.7.5] - 2026-12-09

### A redesigned app on the handheld
- **A new home screen** in DS-XIV's dark colors: your PC up front with a big **Play** button and whether it's online, plus tiles for **Play anywhere**, **PC monitor**, **Companion** and **Controller**. Other PCs are listed under it. The PC you play is remembered.
- **Made for each device, picked by itself:** a dual-screen layout on the Retroid Pocket Duo and AYN Thor (and a phone with a TV), with **quick actions on the bottom screen**; a phone layout upright and a sideways one; and tablet layouts, upright and sideways.
- **Controller shortcuts on the home screen:** **A** plays, **X** picks the PC monitor, **Y** opens Settings.
- **A new Settings screen** with everything DS-XIV in one place: DS-XIV Desktop, Play anywhere, PC monitor, starting FFXIV by itself, the companion, the stream's quality and the app's version with an update check. Moonlight's full settings are still there under **Controls and advanced**.
- **The companion outside a stream:** the Companion tile opens it on its own page.
- **Adding a PC** asks whether to pair with DS-XIV Desktop or add one by address.

### Nothing on top of the game
- **The XIV, Monitor and ✕ buttons are gone from the stream.**
- **On two screens,** a bar above the companion has **Swap**, **Monitor**, **Keyboard** and **End**, and shows the connection: home network or Play anywhere, the delay and the frame rate. It turns amber when the connection struggles.
- **On one screen,** swipe in from the right edge of the stream (or **hold Select** on the controller) for a side panel with the same buttons and the companion. The first few streams show a short hint about it. The panel works even with the companion turned off.
- The **Side panel button** setting is gone, since there's no button anymore.

### DS-XIV Desktop
- No changes, only the version number, so both programs keep matching versions. If DS-XIV Desktop offers 0.7.5, updating is optional.

## [0.7.0] - 2026-12-09

### DS-XIV Desktop for Linux
- **DS-XIV Desktop now runs on Linux too:** download **DS-XIV-Desktop-Linux-0.7.0.tar.gz**, extract it and run **DSXIVDesktop**. It does the same things as on Windows: pairing, starting and closing FFXIV, picking the monitor, the one-time password, Play anywhere and self-updating.
- **It uses the Sunshine your distribution installs** (or an AppImage you pick) and runs its own copy, with its own settings and ports. Your own Sunshine setup is left alone.
- **A new Linux setup card** in Settings checks what streaming needs and fixes it with one click and your password: the virtual controller (a udev rule for `/dev/uinput`) and screen capture.
- **FFXIV starts through Steam (Proton) or XIVLauncher.Core**, including its Flatpak. The one-time password works with XIVLauncher.Core like on Windows.

### A new window, on both Windows and Linux
- **DS-XIV Desktop has been redesigned:** a dark window in DS-XIV's colors, with the logo, a sidebar and four pages: **Home** (the pairing code and a status list with colored lights), **Play anywhere**, **Settings** and **Updates**.
- Problems now show a **Fix** or **Get the driver** button right next to them.

### Under the hood
- **DS-XIV Desktop moved to .NET 10** (supported with security fixes until November 2028) and the cross-platform Avalonia toolkit. Each download now carries its own runtime, so there's still nothing extra to install. The download is bigger as a result (about 40 MB).
- **Updating from 0.6 works as usual:** click **Update to 0.7.0**. Settings and paired devices are kept.

## [0.6.2] - 2026-12-09

### New logo
- **DS-XIV has its own icon:** the two screens with the crystal cluster. On the handheld it replaces Moonlight's icon, as a normal and a round icon, and themed icons on Android 13 and newer. It also replaces the Android TV banner and channel logo.
- **DS-XIV Desktop** uses it for its program file, window and tray icon. The tray uses a version with thicker lines, so it stays clear at small sizes.
- The GitHub page shows the logo, and the logo files are in `assets/branding`.

## [0.6.1] - 2026-12-08

### Fixed: smeared, broken video now and then with Play anywhere
- **The tunnel dropped most of each burst of video.** The PC sends a keyframe as hundreds of packets at once. The tunnel read them only as fast as it could pass them on, so Windows' small socket buffer overflowed and most of the burst was lost. Each loss showed as a smeared, colorful picture until the next full frame. The tunnel now takes packets in as fast as they arrive and queues them, with bigger socket buffers. In a test, a 600-packet burst lost 496 packets before and none now.
- **Recovering from a lost packet no longer smears.** Mobile networks still drop a packet now and then. Through the tunnel, the app now asks the PC for a fresh full frame. Before, it asked the PC to patch around the missing frame, and some handheld chips show that patch as broken video. A lost packet is now a short hitch.

## [0.6.0] - 2026-12-08

### Play anywhere: away from home with no router settings
- **Tailscale is built into both programs.** The stream, the DS-XIV link and the companion reach the PC from mobile data or any other Wi-Fi without opening router ports and without installing a VPN app. There's no VPN icon on the handheld, and only DS-XIV's own traffic goes through it.
- **It needs a free Tailscale account, signed in once on each side.** A Google, Microsoft, Apple or GitHub login works. Use the same account on the PC and the handheld. Tailscale sees only that the two devices connect; the stream itself is end-to-end encrypted between them.
- **On the PC:** DS-XIV Desktop's new **Play anywhere** section: **Set up**, then sign in on the page that opens. It shows who's signed in and which of your devices are online.
- **On the handheld:** **Settings > DS-XIV companion > Play anywhere**, at home. It turns Play anywhere on in DS-XIV Desktop too. **Sign in on the PC** opens the handheld's sign-in page in the PC's browser, so there's no typing a password on the handheld (**Sign in on this device instead** also works). Once both are signed in, it finds the PC and says **Ready**.
- **After that, nothing to do.** At home the app streams straight over Wi-Fi as before. Away from home, the app finds the PC through Tailscale by itself, using smaller stream packets suited to mobile networks. A direct connection is used when the networks allow it, otherwise Tailscale's relays.
- If Windows Firewall asks about **dsxiv-net**, allow it: that's the built-in Tailscale, and allowing it lets the devices connect directly instead of through a relay.
- The router (UPnP) option is still there, now worded as optional. Play anywhere doesn't need it.

### For developers
- New `net/` folder (Go): the shared tunnel code on Tailscale's tsnet, tested end to end with Tailscale's own test server. It's built as `dsxiv-net.exe` for DS-XIV Desktop and as an Android library for the app, both in CI.

## [0.5.3] - 2026-12-08

### Changed
- **The monitor-switching screen says how long it takes:** "usually about 20 s" the first time (what it took in testing), then how long the last switch took on this device.

## [0.5.2] - 2026-12-08

### Switching monitors: faster, and you can see it working
- **A "Switching the stream to Monitor 2" screen** replaces the stream while it switches. It shows each step (closing the stream, the PC restarting its stream server, waiting until it's ready, reconnecting) with a timer, and opens the stream by itself once the PC is ready. **Cancel** goes back to the app list; if the PC takes too long, **Connect now** tries again.
- **The app waits for the PC to actually be ready.** It used to reconnect too early and get "Failed to start FINAL FANTASY XIV (error 0)". It now keeps asking DS-XIV Desktop (up to 2½ minutes) until the stream server says it's ready.
- **Faster on the PC.** DS-XIV Desktop waits for the old stream server's ports to close before starting the new one, so the new one doesn't fail to start. If it does fail, it retries after 2 seconds. Before, the wait between retries kept growing with every switch, up to a minute. That's why it took about a minute in testing.
- DS-XIV Desktop's log records how long each switch took.

## [0.5.1] - 2026-12-08

### Fixed
- **Switching the monitor during a stream left you without a stream until DS-XIV was closed completely.** The PC restarted its stream server while the old stream was still closing, which left that closing stuck on the handheld, and DS-XIV starts no new stream until the old one has closed. Now:
  - the app waits until the old stream has fully closed before asking the PC to switch;
  - DS-XIV Desktop also waits for the app to report the stream's end before restarting its stream server;
  - DS-XIV Desktop answers once the stream server says it's ready (not just when its port opens), and the app then reconnects by itself;
  - if the old stream still doesn't close within 15 seconds, the app says to close and reopen DS-XIV instead of leaving you waiting.

## [0.5.0] - 2026-12-08

### Pick the PC monitor from the handheld
- **Monitor button in the stream.** On two screens it sits between End and Swap on the companion; on one screen it's the ▣ next to the ✕ at the top right. It lists the PC's monitors (marking the main one and the one FFXIV is on). Pick one and the stream ends, the PC switches, and the stream reconnects by itself a few seconds later.
- **"FFXIV is on another monitor"** now has a **Switch** button that does the same in one tap.
- **Settings > DS-XIV companion > PC monitor to stream** picks it outside a stream too.
- The choice is the same one as DS-XIV Desktop's "Stream this monitor", so the PC window shows it as well.

### Closing FFXIV
- **Handles FFXIV's "exit the game?" question.** Closing the window makes FFXIV ask that, and nobody at the PC answers it. DS-XIV Desktop now waits 4 seconds for FFXIV to exit, then ends the game itself (it used to wait 15 seconds). That's the same as answering yes, though FFXIV doesn't get to save anything it hasn't saved yet. This applies to every way of closing it: **End and close FFXIV**, the PC window's button, the tray, and the timer after a stream.
- **Says what happened.** **End and close FFXIV** now shows "FFXIV closed." or why it didn't. If FFXIV runs as administrator (XIVLauncher or Steam started as administrator), Windows won't let DS-XIV Desktop close it, and it now says so instead of failing silently.

## [0.4.0] - 2026-12-08

From the first real test: the stream showed the wrong monitor, the one-time password couldn't be typed, and there was no way to leave the stream.

### Pick the monitor to stream
- **DS-XIV Desktop > Settings > "Stream this monitor"** lists your monitors by number and name. It marks Windows' main one with "(main)" and the one FFXIV is on with "<- FFXIV is here". Picking one restarts the stream server with that monitor. The default is still the main monitor.
- **Status** shows which monitor the stream shows, and says so if FFXIV is on a different one.
- **The handheld says so too:** if FFXIV opens on a monitor the stream doesn't show, a message tells you which one to pick on the PC.

### One-time password on the device
- **It pops up by itself.** While the game starts, DS-XIV asks DS-XIV Desktop every 2 seconds whether XIVLauncher is waiting for a one-time password. When it is, a box appears on the device with the number keyboard open. Type the 6 digits and it sends them by itself; XIVLauncher logs you in. If a code is rejected and XIVLauncher asks again, the box comes back.
- This needs **"Enable XL Authenticator app/OTP macro support"** in XIVLauncher's settings. DS-XIV Desktop's Status now shows whether it's on, and the device tells you if it's off.

### Leaving the stream
- **An End button.** On two screens it sits next to Swap at the bottom right of the companion. On one screen (or with the companion off), a small ✕ sits at the top right of the stream.
- **End stream** leaves FFXIV running; DS-XIV Desktop closes it after its "Close FFXIV" delay, unless someone is using the PC. **End and close FFXIV** closes the game right away.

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
