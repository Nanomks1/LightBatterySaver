# LBS

A lightweight Android utility that keeps the screen readable in daylight while Battery Saver is enabled. No ads, no background services, and no extra UI dependencies.

## Features

- **Allow light theme in Battery Saver**: Sets `enable_night_mode=false` in `battery_saver_constants` so Battery Saver stops forcing dark mode.
- **Keep manual brightness in Battery Saver**: Sets `adjust_brightness_disabled=true` to stop automatic screen dimming outdoors.
- **Quick System Theme switcher**: Switch between Light, Dark, and Auto via Porter / Shizuku using direct Binder IPC (`IUiModeManager`) with a shell fallback only if needed.
- **Quick Settings tiles**:
  - **Light in Saver**: Toggle light theme allowance directly from Quick Settings.
  - **System Theme**: Smoothly collapses the Quick Settings panel before switching themes to avoid SystemUI freezes.
- **Bilingual UI**: English and Arabic with automatic RTL support.
- **Safe selective reset**: Clears only LBS flags (including legacy flags from earlier versions) while leaving other system flags untouched.

## Requirements

- Android 8.0+ (API 26+)
- **Shizuku** (or Porter) running during first-time setup to grant `WRITE_SECURE_SETTINGS`, and while using the System Theme switcher.

## First Use

1. Install the APK and open **LBS**.
2. Start Shizuku / Porter and toggle either Battery Saver option once.
3. Approve the permission prompt so LBS can receive `WRITE_SECURE_SETTINGS`.
4. If Battery Saver is already on, turn it off and back on to apply the policy change.
5. Optionally add **Light in Saver** and **System Theme** tiles from the Quick Settings editor.

## Undo / Reset

Tap **Reset LBS overrides** inside the app and confirm. Only LBS-managed keys are removed from `battery_saver_constants`; unrelated system flags are preserved.

## Building with GitHub Actions

Package ID: `az.pdr.lbs`. Release signing uses your repository secrets:

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Push changes to GitHub, run the **Build APK** workflow from the **Actions** tab, and download the signed `app-release.apk` artifact.
