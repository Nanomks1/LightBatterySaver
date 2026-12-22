# LBS

A lightweight Android utility for **phones with LCD screens** that keeps the display readable in daylight while Battery Saver is enabled.

## Download

Get the latest APK from [GitHub Releases](https://github.com/Nanomks1/LightBatterySaver/releases/latest).

## Why LCD?

On OLED/AMOLED screens, dark mode saves power by turning off black pixels. On **LCD screens**, the backlight stays lit regardless of pixel color, so forcing dark mode during Battery Saver saves little to no power while hurting outdoor readability. **LBS** lets LCD devices stay in light mode and keep manual brightness control when Battery Saver turns on.

## Features

- **Allow light theme in Battery Saver**: Sets `enable_night_mode=false` in `battery_saver_constants`.
- **Keep manual brightness in Battery Saver**: Sets `adjust_brightness_disabled=true` in `battery_saver_constants`.
- **System Theme switcher**: Switch between Light, Dark, and Auto via Shizuku / Porter.
- **Quick Settings tile**: Toggle **Light in Saver** directly from Quick Settings.
- **Battery Saver settings shortcut**: Jump straight to Android Battery Saver settings when Saver is active.
- **Bilingual UI**: English and Arabic with automatic RTL support.
- **Selective reset**: Clears only LBS keys and keeps other system flags intact.

## Requirements

- **Android 8.0+ (API 26+)** to install and run.
- **Android 10+ (API 29+)** for full features: forced-dark Battery Saver control, system theme switching, and Quick Settings tile subtitles.
- **Shizuku** or **Porter Compatibility Companion**, or a one-time **ADB** command to grant `WRITE_SECURE_SETTINGS`.

## First Use

### Option A: Shizuku / Porter
1. Install the APK and open **LBS**.
2. Start Shizuku / Porter and toggle either Battery Saver option once.
3. Approve the permission prompt to grant `WRITE_SECURE_SETTINGS`.
4. If Battery Saver is already on, tap **Open Battery Saver settings** and turn it off and back on to apply changes.
5. Optionally add **Light in Saver** to Quick Settings.

### Option B: ADB
Run once from a computer with USB debugging enabled:

```bash
adb shell pm grant az.pdr.lbs android.permission.WRITE_SECURE_SETTINGS
```

Shizuku / Porter is still required to switch System Theme inside the app.

## Notes

- If Battery Saver is active while **Allow light theme in Battery Saver** is off, Android forces dark mode. Enable it first, then toggle Battery Saver off and on.

## Undo / Reset

Tap **Reset LBS overrides** inside the app and confirm. Only LBS-managed keys are removed from `battery_saver_constants`.

## Privacy

**LBS** only requests `WRITE_SECURE_SETTINGS` to update Battery Saver flags. It has no internet permission, no ads, no tracking, and no background services.

## License

Released under the [MIT License](LICENSE).

This project was built with the assistance of AI.
