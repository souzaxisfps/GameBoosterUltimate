package com.gbu.booster

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import android.view.Display

class AppInfo(val pkg: String, val label: String, val game: Boolean, val system: Boolean)

data class Snap(
    val ramPct: Float, val ramFreeMb: Long, val cpu: Float?, val temp: Float?, val thermal: String,
    val hz: Float, val fps: Float?, val top: String?, val bg: List<String>, val cpuApps: List<String>
)

object Device {
    private val ctx get() = App.ctx
    fun info() = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    fun ram(): Pair<Float, Long> {
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        return (100f * (mi.totalMem - mi.availMem) / mi.totalMem) to (mi.availMem / 1048576)
    }

    fun batteryTemp(): Float? {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val t = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return if (t > 0) t / 10f else null
    }

    fun thermal(): String {
        val s = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        return listOf("Normal", "Leve", "Moderada", "Severa", "Crítica", "Emergência", "Desligando").getOrElse(s) { "?" }
    }

    private fun display(): Display? = ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    fun hz(): Float = display()?.refreshRate ?: 0f
    fun modesHz(): List<Int> =
        display()?.supportedModes?.map { Math.round(it.refreshRate) }?.distinct()?.sortedDescending() ?: emptyList()
    fun maxHz(): Int = modesHz().maxOrNull() ?: Math.round(hz())

    fun label(pkg: String): String = try {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    fun apps(): List<AppInfo> {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != ctx.packageName }
            .map {
                AppInfo(
                    it.packageName, pm.getApplicationLabel(it).toString(),
                    (it.flags and ApplicationInfo.FLAG_IS_GAME) != 0 || it.category == ApplicationInfo.CATEGORY_GAME,
                    (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                )
            }
            .sortedWith(compareByDescending<AppInfo> { it.game }.thenBy { it.label.lowercase() })
    }

    private val sysPrefix = listOf(
        "com.android.", "android", "com.google.android.gms", "com.google.android.gsf", "com.google.android.permissioncontroller",
        "com.motorola.", "com.samsung.android.", "com.miui.", "com.xiaomi.", "com.coloros.", "com.oplus.", "com.huawei.", "com.qualcomm.", "com.mediatek."
    )

    fun hardProtected(): Set<String> {
        val s = mutableSetOf(ctx.packageName)
        val pm = ctx.packageManager
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName?.let { s.add(it) }
        pm.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName?.let { s.add(it) }
        Telephony.Sms.getDefaultSmsPackage(ctx)?.let { s.add(it) }
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')?.let { s.add(it) }
        return s
    }

    fun essential(pkg: String) = sysPrefix.any { pkg == it || pkg.startsWith(it) }

    suspend fun topPkg(): String? {
        val rx = Regex("""u\d+\s+([\w.]+)/""")
        var t = Shell.run("dumpsys window | grep mCurrentFocus", 4000, true).text
        rx.find(t)?.groupValues?.get(1)?.let { return it }
        t = Shell.run("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'", 6000, true).text
        return rx.find(t)?.groupValues?.get(1)
    }

    suspend fun running(pkg: String): Boolean = Regex("\\d+").containsMatchIn(Shell.run("pidof $pkg", 4000, true).text)
}

object Monitor {
    private var lastFrames = -1L
    private var lastT = 0L

    suspend fun sample(): Snap {
        val (rp, rf) = Device.ram()
        var cpu: Float? = null
        var bg = emptyList<String>()
        var cpuApps = emptyList<String>()
        var top: String? = null
        var fps: Float? = null
        if (Adb.connected) {
            val ci = Shell.run("dumpsys cpuinfo", 6000, true).text
            cpu = Regex("""^\s*([\d.]+)%\s+TOTAL""", RegexOption.MULTILINE).find(ci)?.groupValues?.get(1)?.toFloatOrNull()
            cpuApps = Regex("""^\s*([\d.]+)%\s+\d+/([^:]+):""", RegexOption.MULTILINE).findAll(ci).take(5)
                .map { "${it.groupValues[2]} ${it.groupValues[1]}%" }.toList()
            val ps = Shell.run("ps -A -o RSS,NAME", 6000, true).text
            bg = ps.lines().mapNotNull { l ->
                val p = l.trim().split(Regex("\\s+"), 2)
                val rss = p.getOrNull(0)?.toLongOrNull()
                val n = p.getOrNull(1)?.substringBefore(':')
                if (rss != null && n != null && n.contains('.') && !n.startsWith("/") && !n.startsWith("[")) n to rss else null
            }.groupBy({ it.first }, { it.second }).map { it.key to it.value.sum() }
                .sortedByDescending { it.second }.take(8).map { "${it.first} · ${it.second / 1024} MB" }
            top = Device.topPkg()
            if (top != null && top == Prefs.game) {
                val g = Shell.run("dumpsys gfxinfo $top", 6000, true).text
                val tot = Regex("Total frames rendered:\\s*(\\d+)").find(g)?.groupValues?.get(1)?.toLongOrNull()
                val now = SystemClock.elapsedRealtime()
                if (tot != null) {
                    if (lastFrames >= 0 && now > lastT && tot >= lastFrames) fps = (tot - lastFrames) * 1000f / (now - lastT)
                    lastFrames = tot; lastT = now
                }
            } else lastFrames = -1
        }
        return Snap(rp, rf, cpu, Device.batteryTemp(), Device.thermal(), Device.hz(), fps, top, bg, cpuApps)
    }
}
