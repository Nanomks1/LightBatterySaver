package com.local.lightbs

import android.app.PendingIntent
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.service.quicksettings.TileService
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

object Core {
    private const val KEY = "battery_saver_constants"
    private const val SECURE = "android.permission.WRITE_SECURE_SETTINGS"
    private const val CMD_TIMEOUT_SECONDS = 5L
    const val SHIZUKU_REQ_CODE = 100

    const val FLAG_NIGHT_MODE = "enable_night_mode"
    const val FLAG_BRIGHTNESS_DISABLED = "adjust_brightness_disabled"
    private const val LEGACY_FLAG_ANIMATION_DISABLED = "animation_disabled"
    private const val LEGACY_FLAG_VIBRATION_DISABLED = "vibration_disabled"

    private val LBS_RESET_KEYS = setOf(
        FLAG_NIGHT_MODE,
        FLAG_BRIGHTNESS_DISABLED,
        LEGACY_FLAG_ANIMATION_DISABLED,
        LEGACY_FLAG_VIBRATION_DISABLED
    )

    val exec: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "lbs-worker").apply { isDaemon = true }
    }

    data class CmdResult(val exitCode: Int, val output: String, val timedOut: Boolean = false)

    data class ActionResult(val ok: Boolean, val message: String, val isWarning: Boolean = false)

    data class UiSnapshot(
        val hasPermission: Boolean,
        val saverOn: Boolean,
        val shizukuRunning: Boolean,
        val shizukuApproved: Boolean,
        val rawConstants: String?,
        val lightAllowed: Boolean,
        val brightnessManual: Boolean,
        val darkNow: Boolean,
        val themeMode: ThemeMode?,
        val themeLabel: String,
        val forcedDarkBySaver: Boolean
    )

    enum class ThemeMode(val cmdArg: String, val uiModeInt: Int, val labelRes: Int) {
        LIGHT("no", UiModeManager.MODE_NIGHT_NO, R.string.theme_light),
        DARK("yes", UiModeManager.MODE_NIGHT_YES, R.string.theme_dark),
        AUTO("auto", UiModeManager.MODE_NIGHT_AUTO, R.string.theme_auto)
    }

    val constantsUri: Uri = Settings.Global.getUriFor(KEY)

    private val binderLock = Any()
    @Volatile
    private var cachedUiModeService: Any? = null

    fun clearBinderCache() {
        synchronized(binderLock) {
            cachedUiModeService = null
        }
    }

    fun loadSnapshot(ctx: Context): UiSnapshot {
        val raw = currentRawOrNull(ctx)
        val map = parseConstantsRaw(raw.orEmpty())
        val lightAllowed = map[FLAG_NIGHT_MODE] == "false"
        val brightnessManual = map[FLAG_BRIGHTNESS_DISABLED] == "true"
        val hasPerm = hasPermission(ctx)
        val saverOn = isBatterySaverOn(ctx)
        val shizukuUp = isShizukuRunning()
        val shizukuPerm = shizukuUp && hasShizukuPermissionUnsafe()
        val darkNow = isSystemDarkNow(ctx)
        val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val nm = uim?.nightMode
        val mode = when (nm) {
            UiModeManager.MODE_NIGHT_NO -> ThemeMode.LIGHT
            UiModeManager.MODE_NIGHT_YES -> ThemeMode.DARK
            UiModeManager.MODE_NIGHT_AUTO -> ThemeMode.AUTO
            else -> null
        }
        val label = when {
            nm == null -> ctx.getString(R.string.theme_unknown)
            nm == UiModeManager.MODE_NIGHT_NO -> ctx.getString(R.string.theme_light)
            nm == UiModeManager.MODE_NIGHT_YES -> ctx.getString(R.string.theme_dark)
            nm == UiModeManager.MODE_NIGHT_AUTO -> ctx.getString(R.string.theme_auto)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && nm == UiModeManager.MODE_NIGHT_CUSTOM ->
                ctx.getString(R.string.theme_custom)
            else -> ctx.getString(R.string.theme_custom)
        }
        return UiSnapshot(
            hasPermission = hasPerm,
            saverOn = saverOn,
            shizukuRunning = shizukuUp,
            shizukuApproved = shizukuPerm,
            rawConstants = raw,
            lightAllowed = lightAllowed,
            brightnessManual = brightnessManual,
            darkNow = darkNow,
            themeMode = mode,
            themeLabel = label,
            forcedDarkBySaver = saverOn && !lightAllowed
        )
    }

    fun currentRawOrNull(ctx: Context): String? = try {
        Settings.Global.getString(ctx.contentResolver, KEY) ?: ""
    } catch (_: SecurityException) {
        null
    }

    private fun parseConstantsRaw(raw: String): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        if (raw.isEmpty()) return map
        raw.split(",").forEach { entry ->
            val idx = entry.indexOf('=')
            if (idx > 0) {
                val k = entry.substring(0, idx).trim()
                val v = entry.substring(idx + 1).trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    private fun parseConstants(ctx: Context): LinkedHashMap<String, String> =
        parseConstantsRaw(currentRawOrNull(ctx).orEmpty())

    fun isLightAllowed(ctx: Context): Boolean = parseConstants(ctx)[FLAG_NIGHT_MODE] == "false"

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

    fun isShizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    private fun hasShizukuPermissionUnsafe(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun hasShizukuPermission(): Boolean = isShizukuRunning() && hasShizukuPermissionUnsafe()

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

            val saved = parseConstants(ctx)[flag]
            val ok = saved == value
            val saverOn = isBatterySaverOn(ctx)
            val base = ctx.getString(if (ok) R.string.msg_saved else R.string.msg_not_sticky)
            val msg = if (saverOn) "$base ${ctx.getString(R.string.msg_toggle_saver)}" else base
            ActionResult(ok, msg, isWarning = !ok || saverOn)
        } catch (e: Throwable) {
            ActionResult(false, ctx.getString(R.string.msg_write_failed, errorMessage(ctx, e)), isWarning = true)
        }
    }

    fun setLightAllowed(ctx: Context, allow: Boolean, requestIfNeeded: Boolean = true): ActionResult =
        setFlag(ctx, FLAG_NIGHT_MODE, if (allow) "false" else null, requestIfNeeded)

    // Remove all current and legacy LBS keys so unrelated ROM flags stay untouched.
    fun resetAll(ctx: Context): ActionResult {
        if (!hasPermission(ctx)) {
            val note = grantViaShizuku(ctx, true)
            if (!hasPermission(ctx)) return ActionResult(false, note, isWarning = true)
        }
        return try {
            val map = parseConstants(ctx)
            var removed = false
            LBS_RESET_KEYS.forEach { key ->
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
            clearBinderCache()
            return ActionResult(false, ctx.getString(R.string.msg_shizuku_stopped_theme), isWarning = true)
        }
        if (!hasShizukuPermissionUnsafe()) {
            if (requestIfNeeded) {
                try {
                    Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                } catch (e: Throwable) {
                    return ActionResult(false, ctx.getString(R.string.msg_shizuku_req_error, errorMessage(ctx, e)), isWarning = true)
                }
            }
            return ActionResult(false, ctx.getString(R.string.msg_shizuku_approve_theme), isWarning = true)
        }

        if (setThemeViaBinder(mode)) {
            return formatThemeSuccess(ctx, mode)
        }

        return try {
            val res = runShizuku(ctx, arrayOf("cmd", "uimode", "night", mode.cmdArg))
            if (res.timedOut) {
                ActionResult(false, res.output, isWarning = true)
            } else if (res.exitCode == 0) {
                formatThemeSuccess(ctx, mode)
            } else {
                val out = res.output.ifEmpty { ctx.getString(R.string.msg_cmd_no_output) }
                ActionResult(false, ctx.getString(R.string.msg_theme_failed, res.exitCode, out), isWarning = true)
            }
        } catch (e: Throwable) {
            ActionResult(false, ctx.getString(R.string.msg_shizuku_error, errorMessage(ctx, e)), isWarning = true)
        }
    }

    private fun formatThemeSuccess(ctx: Context, mode: ThemeMode): ActionResult {
        return if (mode == ThemeMode.LIGHT && isDarkModeForcedBySaver(ctx)) {
            ActionResult(true, ctx.getString(R.string.msg_theme_saver_blocked), isWarning = true)
        } else {
            ActionResult(true, ctx.getString(R.string.msg_theme_set, ctx.getString(mode.labelRes)))
        }
    }

    // Direct Binder IPC avoids spawning a shell process per theme switch.
    private fun setThemeViaBinder(mode: ThemeMode): Boolean {
        return try {
            val service = getUiModeService() ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (mode == ThemeMode.LIGHT || mode == ThemeMode.DARK)
            ) {
                val activated = runCatching {
                    val m = service.javaClass.getMethod("setNightModeActivated", Boolean::class.javaPrimitiveType)
                    m.invoke(service, mode == ThemeMode.DARK) as? Boolean ?: false
                }.getOrDefault(false)
                if (activated) return true
            }
            val setMode = service.javaClass.getMethod("setNightMode", Int::class.javaPrimitiveType)
            setMode.invoke(service, mode.uiModeInt)
            true
        } catch (_: Throwable) {
            clearBinderCache()
            false
        }
    }

    private fun getUiModeService(): Any? {
        cachedUiModeService?.let { return it }
        synchronized(binderLock) {
            cachedUiModeService?.let { return it }
            val raw: IBinder = SystemServiceHelper.getSystemService("uimode") ?: return null
            val wrapped = ShizukuBinderWrapper(raw)
            val stubClass = Class.forName("android.app.IUiModeManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val service = asInterface.invoke(null, wrapped) ?: return null
            cachedUiModeService = service
            return service
        }
    }

    fun grantViaShizuku(ctx: Context, requestIfNeeded: Boolean): String {
        if (!isShizukuRunning()) {
            return ctx.getString(R.string.msg_shizuku_stopped_grant)
        }
        if (!hasShizukuPermissionUnsafe()) {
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

    fun requestTileRefresh(ctx: Context, tileClass: Class<out TileService>) {
        try {
            TileService.requestListeningState(ctx, ComponentName(ctx, tileClass))
        } catch (_: Throwable) {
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