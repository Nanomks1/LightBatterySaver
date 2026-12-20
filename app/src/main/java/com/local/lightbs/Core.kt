package com.local.lightbs

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import rikka.shizuku.Shizuku

object Core {
    private const val KEY = "battery_saver_constants"
    private const val FLAG = "enable_night_mode"
    private const val SECURE = "android.permission.WRITE_SECURE_SETTINGS"

    fun current(ctx: Context): String =
        Settings.Global.getString(ctx.contentResolver, KEY) ?: ""

    fun isActive(ctx: Context): Boolean =
        current(ctx).split(",").any { it.trim() == "$FLAG=false" }

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(SECURE) == PackageManager.PERMISSION_GRANTED

    fun set(ctx: Context, allowLight: Boolean): String {
        val note = if (hasPermission(ctx)) "" else grant(ctx)
        if (!hasPermission(ctx)) return "Not done. No permission.\n$note"

        val parts = current(ctx).split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("$FLAG=") }
            .toMutableList()
        if (allowLight) parts.add("$FLAG=false")
        val value = parts.joinToString(",")

        return try {
            Settings.Global.putString(ctx.contentResolver, KEY, value)
            val ok = isActive(ctx) == allowLight
            (if (ok) "Done and verified. " else "Written but the value did not stick. ") +
                "Saved: " + current(ctx).ifEmpty { "(empty)" } +
                "\nIf Battery Saver is on now, turn it off and on."
        } catch (e: Throwable) {
            "Write failed: ${e.message}"
        }
    }

    private fun grant(ctx: Context): String {
        val cmd = arrayOf("pm", "grant", ctx.packageName, SECURE)
        val notes = ArrayList<String>()
        var shizukuUp = false

        try {
            shizukuUp = Shizuku.pingBinder()
            if (shizukuUp && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                notes.add("Shizuku: " + out(shizukuProcess(cmd)))
            }
        } catch (e: Throwable) {
            notes.add("Shizuku error: " + e.message)
        }
        if (hasPermission(ctx)) return "Permission granted via Shizuku."

        try {
            notes.add("root: " + out(Runtime.getRuntime().exec(arrayOf("su", "-c", cmd.joinToString(" ")))))
        } catch (e: Throwable) {
            notes.add("root error: " + e.message)
        }
        if (hasPermission(ctx)) return "Permission granted via root."

        try {
            if (shizukuUp && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(100)
                notes.add("Approve the Shizuku prompt, then tap again.")
            }
        } catch (e: Throwable) {
            notes.add("Shizuku request error: " + e.message)
        }
        return notes.joinToString("\n")
    }

    private fun shizukuProcess(cmd: Array<String>): Process {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, cmd, null, null) as Process
    }

    private fun out(p: Process): String {
        val err = p.errorStream.bufferedReader().readText()
        p.waitFor()
        return err.trim()
    }
}
