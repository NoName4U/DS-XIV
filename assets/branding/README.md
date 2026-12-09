# DS XIV logo kit (Crystal Cluster)

Where it's used in this repository: the Android app's icons (`android/app/src/main/res`, plus the TV banner and channel
logo), DS-XIV Desktop's icon (`desktop/assets/dsxiv.ico`, built from `svg/icon-small-sizes.svg` for 16 to 64 px and
`png/icon-128.png`/`icon-256.png` above that), and the README header. Added here: `png/lockup-horizontal-dark-text.png`
(the lockup for light backgrounds) and `social-preview.png` (GitHub's social preview, 1280x640).

## Android app icon (Retroid Pocket Duo)

Copy everything in `android/res/` into your app's `app/src/main/res/`, merging folders
and replacing any existing `ic_launcher*` files. Then check the manifest:

```xml
<application
    android:icon="@mipmap/ic_launcher"
    android:roundIcon="@mipmap/ic_launcher_round"
    ... >
```

- `mipmap-anydpi-v26/` + `drawable/ic_launcher_foreground.xml` + `values/ic_launcher_background.xml`:
  adaptive icon for Android 8+ (what the Duo uses). Black background, vector logo kept inside
  the safe zone so any launcher mask shape works. Also declares a monochrome layer for themed icons.
- `mipmap-mdpi` … `mipmap-xxxhdpi/`: PNG fallbacks (48–192 px), rounded-square and round.

Flutter / React Native / Godot all use these same Android `res` files, or point an icon
generator at `png/icon-1024.png` or `svg/icon-square.svg`.

## Other files

- `store/play-store-icon-512.png`: Google Play listing icon (square; Play rounds it).
- `png/icon-*.png`: rounded icons, 1024–32 px (website, Discord, GitHub, stream overlays).
- `png/mark-only-1024.png` / `svg/mark-only.svg`: the screens and crystals with no background,
  for splash screens and overlays on dark backgrounds.
- `png/lockup-horizontal.png` / `svg/lockup-horizontal.svg`: icon + "DS XIV" side by side, for
  headers, banners and your stream.
- `svg/wordmark-light-text.svg`: "DS XIV" alone, white text, for dark backgrounds.
- `svg/wordmark-dark-text.svg`: same, dark text, for light backgrounds.
  The wordmark text is converted to outlines, so it looks right without the font installed.
- `svg/icon-small-sizes.svg`: thicker outlines, used for icons at 72 px and below.

## Font

Wordmark: Space Grotesk Bold (free, SIL Open Font License, on Google Fonts).

## Colors

| Use | Hex |
|---|---|
| Background | `#000000` |
| Screen outlines | `#C8D4E2` |
| Top screen fill | `#0C1A24` |
| Crystal base | `#5BB8EC` |
| Crystal highlight | `#D6F1FF` |
| Crystal lit side | `#8FD3F7` |
| Crystal shadow | `#2F86C4` |
| "DS" text on dark | `#E6EBF2` |
| "XIV" text | `#5BB8EC` |
