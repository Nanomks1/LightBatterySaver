# Light in Saver

Small Android app that keeps the light theme when Battery Saver is on.
Package: `az.pdr.lbs`. Made for LineageOS 24 on realme 9 Pro 5G (LCD screen). Needs root (KernelSU) or Shizuku.

## What it does

Android forces dark theme when Battery Saver turns on. This app sets one hidden
Battery Saver option, `enable_night_mode=false`, in the system setting
`battery_saver_constants`. The value is saved, so you set it once and it applies
every time Battery Saver turns on. Other values already in that setting are kept.

## Screen

- **Allow light theme in Battery Saver**: turns the option on.
- **Back to default**: removes the option.
- Status line: shows whether it is on, the saved value, and the permission state.

## Quick Settings tile

Name: **Light in Saver**. Pull down Quick Settings, tap the edit (pencil) icon and
drag the tile in. Tap it to switch between allowed and default.

## First use

1. Install the APK and open the app.
2. Tap **Allow light theme in Battery Saver**.
3. Approve the root (KernelSU) or Shizuku prompt. This happens once, to give the
   app the WRITE_SECURE_SETTINGS permission.
4. The status line should show YES and `enable_night_mode=false`.
5. If Battery Saver is already on, turn it off and on.

## Build (GitHub, from the phone)

Package name: `az.pdr.lbs`. The release APK is signed in GitHub Actions with your own keystore.

1. In the repo go to Settings > Secrets and variables > Actions and add 4 secrets:
   `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
   `KEY_ALIAS` and the passwords must match your keystore.
2. Add all the files to the repo with the same paths.
3. Go to Actions > Build APK > Run workflow.
4. When it finishes, download the `LightBS-release` artifact and install `app-release.apk`.

If the build fails, copy the last lines of the failed step log.

## Files

- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`
- `.github/workflows/build.yml`
- `app/build.gradle.kts`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/drawable/ic_sun.xml`
- `app/src/main/java/com/local/lightbs/Core.kt` (reads/writes the setting, gets the permission)
- `app/src/main/java/com/local/lightbs/MainActivity.kt` (main screen)
- `app/src/main/java/com/local/lightbs/LightTile.kt` (Quick Settings tile)

## Notes

- Not tested on LineageOS 24 yet. The status line reads the value back, so it
  shows whether the setting really stuck.
- Undo: tap **Back to default**, or uninstall the app and run the same in a root
  shell: `settings delete global battery_saver_constants` (only if you had no
  other value in it).
