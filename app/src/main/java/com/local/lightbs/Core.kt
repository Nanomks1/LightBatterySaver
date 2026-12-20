package com.local.lightbs

import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.quicksettings.TileService
import rikka.shizuku.Shizuku
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.TimeUnit

object Core {
    private const val KEY = "battery_saver_constants"
    private const val SECURE = "android.permission.WRITE_SECURE_SETTINGS"
    private const val CMD_TIMEOUT_SECONDS = 5L
    const val SHIZUKU_REQ_CODE = 100

    const val FLAG_NIGHT_MODE = "enable_night_mode"
    const val FLAG_BRIGHTNESS_DISABLED = "adjust_brightness_disabled"
    const val FLAG_ANIMATION_DISABLED = "animation_disabled"
    const val FLAG_VIBRATION_DISABLED = "vibration_disabled"

    private val LBS_KEYS = setOf(
        FLAG_NIGHT_MODE,
        FLAG_BRIGHTNESS_DISABLED,
        FLAG_ANIMATION_DISABLED,
        FLAG_VIBRATION_DISABLED
    )

    data class CmdResult(val exitCode: Int, val output: String, val timedOut: Boolean = false)

    data class ActionResult(val ok: Boolean, val message: String, val isWarning: Boolean = false)

    enum class ThemeMode(val cmdArg: String, val labelRes: Int) {
        LIGHT("no", R.string.theme_light),
        DARK("yes", R.string.theme_dark),
        AUTO("auto", R.string.theme_auto)
    }

    val constantsUri: Uri = Settings.Global.getUriFor(KEY)

    fun currentRawOrNull(ctx: Context): String? = try {
        Settings.Global.getString(ctx.contentResolver, KEY) ?: ""
    } catch (_: SecurityException) {
        null
    }

    fun currentRaw(ctx: Context): String = currentRawOrNull(ctx).orEmpty()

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

    // Android forces dark UI while Battery Saver is on unless enable_night_mode=false.
    fun isDarkModeForcedBySaver(ctx: Context): Boolean =
        isBatterySaverOn(ctx) && !isLightAllowed(ctx)

    fun isSystemDarkNow(ctx: Context): Boolean {
        val mask = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    fun currentThemeMode(ctx: Context): ThemeMode? {
        val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager ?: return null
        return when (uim.nightMode) {
            UiModeManager.MODE_NIGHT_NO -> ThemeMode.LIGHT
            UiModeManager.MODE_NIGHT_YES -> ThemeMode.DARK
            UiModeManager.MODE_NIGHT_AUTO -> ThemeMode.AUTO
            else -> null
        }
    }

    fun currentThemeLabel(ctx: Context): String {
        val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            ?: return ctx.getString(R.string.theme_unknown)
        val nm = uim.nightMode
        return when {
            nm == UiModeManager.MODE_NIGHT_NO -> ctx.getString(R.string.theme_light)
            nm == UiModeManager.MODE_NIGHT_YES -> ctx.getString(R.string.theme_dark)
            nm == UiModeManager.MODE_NIGHT_AUTO -> ctx.getString(R.string.theme_auto)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && nm == UiModeManager.MODE_NIGHT_CUSTOM ->
                ctx.getString(R.string.theme_custom)
            else -> ctx.getString(R.string.theme_custom)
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

    fun setFlag(ctx: Context, flag: String, value: String?, requestIfNeeded: Boolean = true): ActionResult {
        if (!hasPermission(ctx)) {
            val note = grantViaShizuku(ctx, requestIfNeeded)
            if (!hasPermission(ctx)) {
                return ActionResult(false, note.ifEmpty { ctx.getString(R.string.msg_perm_missing) }, isWarning = true)
            }
        }

        val map = parseConstants(ctx)
        val before = LinkedHashMap(map)
        if (value == null) map.remove(flag) else map[flag] = value

        // Avoid redundant writes that re-trigger BatterySaverPolicy reloads.
        if (map == before) {
            return ActionResult(true, ctx.getString(R.string.msg_saved_unchanged))
        }

        return try {
            val encoded = if (map.isEmpty()) null else map.entries.joinToString(",") { "${it.key}=${it.value}" }
            Settings.Global.putString(ctx.contentResolver, KEY, encoded)

            val saved = getFlag(ctx, flag)
            val ok = saved == value
            val base = ctx.getString(if (ok) R.string.msg_saved else R.string.msg_not_sticky)
            val msg = if (isBatterySaverOn(ctx) && flag == FLAG_NIGHT_MODE) {
                "$base ${ctx.getString(R.string.msg_toggle_saver)}"
            } else {
                base
            }
            ActionResult(ok, msg, isWarning = !ok || (isBatterySaverOn(ctx) && flag == FLAG_NIGHT_MODE))
        } catch (e: Throwable) {
            ActionResult(false, ctx.getString(R.string.msg_write_failed, errorMessage(ctx, e)), isWarning = true)
        }
    }

    fun setLightAllowed(ctx: Context, allow: Boolean, requestIfNeeded: Boolean = true): ActionResult =
        setFlag(ctx, FLAG_NIGHT_MODE, if (allow) "false" else null, requestIfNeeded)

    // Remove only LBS-managed keys so unrelated ROM flags stay untouched.
    fun resetAll(ctx: Context): ActionResult {
        if (!hasPermission(ctx)) {
            val note = grantViaShizuku(ctx, true)
            if (!hasPermission(ctx)) return ActionResult(false, note, isWarning = true)
        }
        return try {
            val map = parseConstants(ctx)
            var removed = false
            LBS_KEYS.forEach { key ->
                if (map.remove(key) != null) removed = true
            }
            if (!removed) {
                return ActionResult(true, ctx.getString(R.string.msg_reset_unchanged))
            }
            val encoded = if (map.isEmpty()) null else map.entries.joinToString(",") { "${it.key}=${it.value}" }
            Settings.Global.putString(ctx.contentResolver, KEY, encoded)
            ActionResult(true, ctx.getString(R.string.msg_reset_done))
        } catch (e: Throwable) {
            ActionResult(false, ctx.getString(R.string.msg_reset_failed, errorMessage(ctx, e)), isWarning = true)
        }
    }

    fun setSystemTheme(ctx: Context, mode: ThemeMode, requestIfNeeded: Boolean = true): ActionResult {
        if (!isShizukuRunning()) {
            return ActionResult(false, ctx.getString(R.string.msg_shizuku_stopped_theme), isWarning = true)
        }
        if (!hasShizukuPermission()) {
            if (requestIfNeeded) {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                } catch (e: Throwable) {
                    return ActionResult(false, ctx.getString(R.string.msg_shizuku_req_error, errorMessage(ctx, e)), isWarning = true)
                }
            }
            return ActionResult(false, ctx.getString(R.string.msg_shizuku_approve_theme), isWarning = true)
        }
        return try {
            val res = runShizuku(ctx, arrayOf("cmd", "uimode", "night", mode.cmdArg))
            if (res.timedOut) {
                ActionResult(false, res.output, isWarning = true)
            } else if (res.exitCode == 0) {
                if (mode == ThemeMode.LIGHT && isDarkModeForcedBySaver(ctx)) {
                    ActionResult(true, ctx.getString(R.string.msg_theme_saver_blocked), isWarning = true)
                } else {
                    ActionResult(true, ctx.getString(R.string.msg_theme_set, ctx.getString(mode.labelRes)))
                }
            } else {
                val out = res.output.ifEmpty { ctx.getString(R.string.msg_cmd_no_output) }
                ActionResult(false, ctx.getString(R.string.msg_theme_failed, res.exitCode, out), isWarning = true)
            }
        } catch (e: Throwable) {
            ActionResult(false, ctx.getString(R.string.msg_shizuku_error, errorMessage(ctx, e)), isWarning = true)
        }
    }

    fun grantViaShizuku(ctx: Context, requestIfNeeded: Boolean): String {
        if (!isShizukuRunning()) {
            return ctx.getString(R.string.msg_shizuku_stopped_grant)
        }
        if (!hasShizukuPermission()) {
            return if (requestIfNeeded) {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                    ctx.getString(R.string.msg_shizuku_approve_grant)
                } catch (e: Throwable) {
                    ctx.getString(R.string.msg_shizuku_req_error, errorMessage(ctx, e))
                }
            } else {
                ctx.getString(R.string.msg_shizuku_open_app)
            }
        }
        return try {
            val res = runShizuku(ctx, arrayOf("pm", "grant", ctx.packageName, SECURE))
            if (res.timedOut) {
                res.output
            } else if (hasPermission(ctx)) {
                ctx.getString(R.string.msg_grant_ok)
            } else {
                val out = res.output.ifEmpty { ctx.getString(R.string.msg_perm_still_denied) }
                ctx.getString(R.string.msg_grant_failed, res.exitCode, out)
            }
        } catch (e: Throwable) {
            ctx.getString(R.string.msg_shizuku_error, errorMessage(ctx, e))
        }
    }

    @Suppress("DEPRECATION")
    fun openAppFromTile(service: TileService) {
        val launch = Runnable {
            val intent = Intent(service, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    service,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                service.startActivityAndCollapse(pi)
            } else {
                service.startActivityAndCollapse(intent)
            }
        }
        if (service.isLocked) {
            service.unlockAndRun(launch)
        } else {
            launch.run()
        }
    }

    private fun errorMessage(ctx: Context, error: Throwable): String {
        val root = if (error is InvocationTargetException) error.cause ?: error else error
        return root.message?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.msg_unknown_error)
    }

    // Shizuku exposes newProcess via reflection in api 13.1.5.
    private fun runShizuku(ctx: Context, cmd: Array<String>): CmdResult {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, cmd, null, null) as Process
        try {
            p.outputStream.close()
        } catch (_: Throwable) {
        }

        var outText = ""
        var errText = ""
        val tOut = Thread { outText = runCatching { p.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("") }.apply {
            isDaemon = true
            start()
        }
        val tErr = Thread { errText = runCatching { p.errorStream.bufferedReader().use { it.readText() } }.getOrDefault("") }.apply {
            isDaemon = true
            start()
        }

        val finished = p.waitFor(CMD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) {
            p.destroy()
            tOut.join(200)
            tErr.join(200)
            return CmdResult(-1, ctx.getString(R.string.msg_cmd_timeout), timedOut = true)
        }

        tOut.join(500)
        tErr.join(500)
        val combined = listOf(outText.trim(), errText.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        return CmdResult(p.exitValue(), combined)
    }
}