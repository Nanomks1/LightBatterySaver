# LBS

A minimal Android Quick Settings tile for **phones with LCD screens**. It stops Battery Saver from forcing dark mode so the screen stays readable in daylight.

There is no app icon in the launcher. Everything works from the **Light in Saver** tile, and long-pressing it opens the setup screen.

## Download

Get the latest APK from [GitHub Releases](https://github.com/Nanomks1/LightBatterySaver/releases/latest).

## Why LCD?

On OLED screens, dark mode saves power by turning off black pixels. On **LCD screens**, the backlight stays lit regardless of pixel color, so forcing dark mode during Battery Saver saves little to no power while hurting outdoor readability.

## Setup

1. Install the APK.
2. Swipe down twice, edit Quick Settings, and add the **Light in Saver** tile.
3. Tap the tile to open the setup screen.
4. Start **Shizuku** (or **Porter Compatibility Companion**), then approve the prompt that appears automatically (or tap **Grant permission via Porter / Shizuku**).

No Shizuku? On the setup screen, copy and run this command once from a computer with USB debugging enabled:

```bash
adb shell pm grant az.pdr.lbs android.permission.WRITE_SECURE_SETTINGS
```

## How to Use

- **Tap** the **Light in Saver** tile to turn the rule on or off (`enable_night_mode=false` in `battery_saver_constants`).
- **Long-press** the tile anytime to check status or reset.
- If Battery Saver is already on when you change the tile, turn Battery Saver off and back on to apply it.

## Undo / Reset

Long-press the **Light in Saver** tile, tap **Reset LBS overrides**, and confirm. Only LBS keys are removed; other system flags stay untouched.

To uninstall, go to **Settings → Apps → LBS**.

## Requirements

- **Android 8.0+ (API 26+)** to install and run.
- **Android 10+ (API 29+)** for full features: Battery Saver forced-dark control and Quick Settings tile subtitles.
- **Shizuku / Porter** or one-time **ADB** setup.

## Privacy

**LBS** only requests `WRITE_SECURE_SETTINGS`. It has no internet permission, no ads, no tracking, and no background services.

## License

Released under the [MIT License](LICENSE).

This project was built with the assistance of AI.
