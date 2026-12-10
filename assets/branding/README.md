# DS XIV logo kit (Aetheryte)

Where it's used in this repository:

- Android app: `android/app/src/main/res` (the `ic_launcher*` icons from `android/res/` in the kit, plus
  `drawable-nodpi/dsx_mark.png`, `drawable-nodpi/dsx_lockup.png`, the TV banner `drawable-xhdpi/atv_banner.png`
  and the TV channel logo `drawable/ic_channel.xml`).
- DS-XIV Desktop: `desktop/assets/dsxiv.ico` (16 to 256 px, from `png/app-icon-*.png`), `desktop/assets/logo-mark.png`
  (the Linux menu icon, `png/app-icon-1024.png`) and `desktop/assets/lockup.png` (the sidebar, `png/lockup-for-dark-bg.png`).
- The README header (`png/lockup-for-dark-bg.png` / `png/lockup-for-light-bg.png`, picked by GitHub's theme).
- `social-preview.png` (1280x640): GitHub's social preview. Upload it under the repository's Settings, General,
  Social preview.

The kit's `android/res/` folder isn't kept here; those files are in the app already.

## Android app icon (Retroid Pocket Duo)

Copy everything in `android/res/` into your app's `app/src/main/res/`, merging folders and
replacing any existing `ic_launcher*` files. Then check the manifest:

```xml
<application
    android:icon="@mipmap/ic_launcher"
    android:roundIcon="@mipmap/ic_launcher_round"
    ... >
```

- `mipmap-anydpi-v26/` + `drawable/ic_launcher_foreground.xml` + `values/ic_launcher_background.xml`:
  adaptive icon for Android 8+ (what the Duo uses). Black background, vector logo inside the
  safe zone so any launcher mask shape works. Also declares a monochrome layer for themed icons.
- `mipmap-mdpi` … `mipmap-xxxhdpi/`: PNG fallbacks (48–192 px), rounded-square and round.

Flutter / React Native / Godot use these same Android `res` files, or point an icon generator at
`png/app-icon-1024.png` or `svg/app-icon-square.svg`.

## Logo without the app background

- `logo-transparent-for-dark-bg` (svg + png at 1024/512/256 px tall): the two screens, aetheryte
  and hotbar with no black square behind them. Silver screen outlines, for dark backgrounds.
- `logo-transparent-for-light-bg`: same, with dark screen outlines so it shows up on white.

## Name and lockups

- `wordmark-for-dark-bg` / `wordmark-for-light-bg`: "DS XIV" on its own.
- `lockup-for-dark-bg` / `lockup-for-light-bg`: logo + "DS XIV" side by side, for headers,
  banners, a GitHub readme or your stream.
- All text is converted to outlines, so it looks right without the font installed.

## Other files

- `store/play-store-icon-512.png`: Google Play listing icon (square; Play rounds it).
- `png/app-icon-*.png`: rounded app icon, 1024–32 px (website, Discord, GitHub).

## Font

Space Grotesk Bold (free, SIL Open Font License, on Google Fonts).

## Colors

| Use | Hex |
|---|---|
| App background | `#000000` |
| Screen outlines (dark bg) | `#C8D4E2` |
| Screen outlines (light bg) | `#2A3646` |
| Top screen fill | `#0C1A24` |
| Crystal | `#4AA8E3` / `#C9ECFF` |
| Aetheryte ring | `#A9DDFA` (front), `#5BB8EC` (back) |
| Hotbar slots | `#5BB8EC` `#A9DDFA` `#2F86C4` `#8FD3F7` |
| "DS" text | `#E6EBF2` on dark, `#0A0F1C` on light |
| "XIV" text | `#5BB8EC` |
