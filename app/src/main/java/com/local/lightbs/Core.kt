package com.local.lightbs

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.PowerManager
import android.provider.Settings
import rikka.shizuku.Shizuku

object Core {
    private const val KEY = "battery_saver_constants"
    private const val SECURE = "android.permission.WRITE_SECURE_SETTINGS"
    const val SHIZUKU_REQ_CODE = 100

    const val FLAG_NIGHT_MODE = "enable_night_mode"
    const val FLAG_BRIGHTNESS_DISABLED = "adjust_brightness_disabled"
    const val FLAG_ANIMATION_DISABLED = "animation_disabled"
    const val FLAG_VIBRATION_DISABLED = "vibration_disabled"

    data class CmdResult(val exitCode: Int, val output: String)

    enum class ThemeMode(val cmdArg: String, val label: String) {
        LIGHT("no", "Light"),
        DARK("yes", "Dark"),
        AUTO("auto", "Auto")
    }

    fun currentRaw(ctx: Context): String =
        Settings.Global.getString(ctx.contentResolver, KEY) ?: ""

    fun parseConstants(ctx: Context): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        currentRaw(ctx).split(",").forEach { entry ->
            val idx = entry.indexOf('=')
            if (idx > 0) {
                val k = entry.substring(0, idx).trim()
                val v = entry.substring(idx + 1).trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    fun getFlag(ctx: Context, flag: String): String? = parseConstants(ctx)[flag]

    fun isLightAllowed(ctx: Context): Boolean = getFlag(ctx, FLAG_NIGHT_MODE) == "false"

    fun isFlagTrue(ctx: Context, flag: String): Boolean = getFlag(ctx, flag) == "true"

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(SECURE) == PackageManager.PERMISSION_GRANTED

    fun isBatterySaverOn(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isPowerSaveMode == true
    }

    fun isSystemDarkNow(ctx: Context): Boolean {
        val mask = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    fun currentThemeSetting(ctx: Context): String {
        val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager ?: return "Unknown"
        return when (uim.nightMode) {
            UiModeManager.MODE_NIGHT_NO -> "Light"
            UiModeManager.MODE_NIGHT_YES -> "Dark"
            UiModeManager.MODE_NIGHT_AUTO -> "Auto"
            else -> "Custom"
        }
    }

    fun isShizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasShizukuPermission(): Boolean = try {
        isShizukuRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun setFlag(ctx: Context, flag: String, value: String?, requestIfNeeded: Boolean = true): String {
        val permNote = if (hasPermission(ctx)) "" else grantViaShizuku(ctx, requestIfNeeded)
        if (!hasPermission(ctx)) {
            return if (permNote.isNotEmpty()) permNote else "Missing WRITE_SECURE_SETTINGS permission."
        }

        val map = parseConstants(ctx)
        if (value == null) map.remove(flag) else map[flag] = value

        return try {
            val encoded = if (map.isEmpty()) null else map.entries.joinToString(",") { "${it.key}=${it.value}" }
            Settings.Global.putString(ctx.contentResolver, KEY, encoded)

            val saved = getFlag(ctx, flag)
            val ok = saved == value
            val base = if (ok) "Saved and verified." else "Written, but value did not stick."
            if (isBatterySaverOn(ctx) && flag == FLAG_NIGHT_MODE) {
                "$base Toggle Battery Saver off and on to apply."
            } else {
                base
            }
        } catch (e: Throwable) {
            "Write failed: ${e.message ?: "unknown error"}"
        }
    }

    fun setLightAllowed(ctx: Context, allow: Boolean, requestIfNeeded: Boolean = true): String =
        setFlag(ctx, FLAG_NIGHT_MODE, if (allow) "false" else null, requestIfNeeded)

    fun resetAll(ctx: Context): String {
        if (!hasPermission(ctx)) {
            val note = grantViaShizuku(ctx, true)
            if (!hasPermission(ctx)) return note
        }
        return try {
            Settings.Global.putString(ctx.contentResolver, KEY, null)
            "All Battery Saver overrides cleared."
        } catch (e: Throwable) {
            "Reset failed: ${e.message ?: "unknown error"}"
        }
    }

    fun setSystemTheme(mode: ThemeMode, requestIfNeeded: Boolean = true): String {
        if (!isShizukuRunning()) {
            return "Porter / Shizuku is not running. Start it to switch system theme."
        }
        if (!hasShizukuPermission()) {
            if (requestIfNeeded) {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                } catch (e: Throwable) {
                    return "Permission request failed: ${e.message}"
                }
            }
            return "Approve Porter / Shizuku prompt, then try again."
        }
        return try {
            val res = runShizuku(arrayOf("cmd", "uimode", "night", mode.cmdArg))
            if (res.exitCode == 0) {
                "System theme set to ${mode.label}."
            } else {
                "Failed (${res.exitCode}): ${res.output.ifEmpty { "no output" }}"
            }
        } catch (e: Throwable) {
            "Theme switch failed: ${e.message ?: "unknown error"}"
        }
    }

    fun grantViaShizuku(ctx: Context, requestIfNeeded: Boolean): String {
        if (!isShizukuRunning()) {
            return "Porter / Shizuku is not running. Start it once to grant permission."
        }
        if (!hasShizukuPermission()) {
            return if (requestIfNeeded) {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                    "Approve the Porter / Shizuku prompt to finish automatically."
                } catch (e: Throwable) {
                    "Porter / Shizuku request error: ${e.message}"
                }
            } else {
                "Open the app to approve Porter / Shizuku."
            }
        }
        return try {
            val res = runShizuku(arrayOf("pm", "grant", ctx.packageName, SECURE))
            if (hasPermission(ctx)) {
                "Permission granted via Porter / Shizuku."
            } else {
                "Grant failed (${res.exitCode}): ${res.output.ifEmpty { "permission still denied" }}"
            }
        } catch (e: Throwable) {
            "Porter / Shizuku error: ${e.message}"
        }
    }

    private fun runShizuku(cmd: Array<String>): CmdResult {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, cmd, null, null) as Process

        var outText = ""
        var errText = ""
        val tOut = Thread { outText = p.inputStream.bufferedReader().use { it.readText() } }
        val tErr = Thread { errText = p.errorStream.bufferedReader().use { it.readText() } }
        tOut.start()
        tErr.start()
        val code = p.waitFor()
        tOut.join()
        tErr.join()

        val combined = listOf(outText.trim(), errText.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        return CmdResult(code, combined)
    }
}