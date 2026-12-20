# LBS

A lightweight Android utility built for **phones with LCD screens** to keep the display readable in daylight while Battery Saver is enabled.

## Why LCD?

On OLED/AMOLED screens, dark mode saves power by turning off black pixels. On **LCD screens**, the backlight stays lit whether pixels are black or white, so forcing dark mode during Battery Saver gives little to no battery benefit while hurting outdoor readability. **LBS** lets LCD devices stay in light mode and keep manual brightness control when Battery Saver turns on.

## Features

- **Allow light theme in Battery Saver**: Sets `enable_night_mode=false` in `battery_saver_constants` so Battery Saver stops forcing dark mode.
- **Keep manual brightness in Battery Saver**: Sets `adjust_brightness_disabled=true` to prevent Battery Saver from dimming the screen.
- **Quick System Theme switcher**: Switch between Light, Dark, and Auto via Shizuku / Porter using direct Binder IPC (`IUiModeManager`) with a shell fallback only if needed.
- **Quick Settings tile**:
  - **Light in Saver**: Toggle light theme allowance directly from Quick Settings.
- **Quick Battery Saver settings shortcut**: Jump straight to Android Battery Saver settings when Battery Saver is active so you can toggle it off and on to apply changes.
- **Bilingual UI**: English and Arabic with automatic RTL support.
- **Safe selective reset**: Removes only LBS flags (including legacy flags from earlier versions) while keeping other system flags intact.
- **Minimal footprint**: No ads, no background services, and no extra UI dependencies.

## Requirements

- Android 8.0+ (API 26+) with an LCD display (works on OLED too, though dark mode actually saves power there)
- Either **Shizuku** (or Porter Compatibility Companion), or one-time setup via **ADB** to grant `WRITE_SECURE_SETTINGS`
  *(Note: Shizuku / Porter Compatibility Companion is still required to switch System Theme inside the app.)*

## First Use

### Option A: Shizuku / Porter
1. Install the APK and open **LBS**.
2. Start Shizuku / Porter and toggle either Battery Saver option once.
3. Approve the permission prompt so LBS can receive `WRITE_SECURE_SETTINGS`.
4. If Battery Saver is already on, tap **Open Battery Saver settings** and turn it off and back on to apply the policy change.
5. Optionally add **Light in Saver** from the Quick Settings editor.

### Option B: ADB (one-time permission setup)
Run this command from a computer with USB debugging enabled (or tap **Copy ADB grant command** inside LBS):

```bash
adb shell pm grant az.pdr.lbs android.permission.WRITE_SECURE_SETTINGS
```

## Notes

- If Battery Saver is active and **Allow light theme in Battery Saver** is turned off, Android overrides the System Theme switcher and forces dark mode. Enable the light theme allowance first, then toggle Battery Saver off and on.

## Undo / Reset

Tap **Reset LBS overrides** inside the app and confirm. Only LBS-managed keys are removed from `battery_saver_constants`; unrelated system flags stay untouched.

## License

Released under the [MIT License](LICENSE).
