package com.gbu.booster

import android.app.Application
import android.content.Context
import org.conscrypt.Conscrypt
import org.json.JSONArray
import java.io.File
import java.security.Security
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class App : Application() {
    companion object { lateinit var ctx: Context }
    override fun onCreate() {
        super.onCreate()
        ctx = applicationContext
        Security.insertProviderAt(Conscrypt.newProvider(), 1)
    }
}

enum class Mode(val label: String, val short: String, val ids: Set<String>?) {
    EQUILIBRADO("Equilibrado", "EQUIL.", setOf("kill")),
    DESEMPENHO("Desempenho", "DESEMP.", setOf("kill", "bg", "game", "hz", "anim")),
    COMPETITIVO("Competitivo", "COMPET.", setOf("kill", "bg", "game", "hz", "anim", "dnd", "touch")),
    PERSONALIZADO("Personalizado", "PERSON.", null);
    fun active(): Set<String> = ids ?: Prefs.custom
}

object GLog {
    private val buf = java.util.ArrayDeque<String>()
    var onChange: (() -> Unit)? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    @Synchronized fun add(tag: String, msg: String) {
        val l = "${fmt.format(Date())} [$tag] $msg"
        buf.addLast(l); if (buf.size > 400) buf.removeFirst()
        android.util.Log.d("GBU", l)
        try {
            val f = File(App.ctx.filesDir, "gbu.log")
            if (f.length() > 400_000) f.delete()
            f.appendText(l + "\n")
        } catch (_: Exception) {}
        onChange?.invoke()
    }
    @Synchronized fun text(): String = buf.joinToString("\n")
    @Synchronized fun clear() { buf.clear(); File(App.ctx.filesDir, "gbu.log").delete(); onChange?.invoke() }
}

object Prefs {
    private val sp get() = App.ctx.getSharedPreferences("gbu", Context.MODE_PRIVATE)
    var game: String
        get() = sp.getString("game", "") ?: ""
        set(v) { sp.edit().putString("game", v).apply() }
    var host: String
        get() = sp.getString("host", "127.0.0.1") ?: "127.0.0.1"
        set(v) { sp.edit().putString("host", v).apply() }
    var connPort: Int
        get() = sp.getInt("cport", 0)
        set(v) { sp.edit().putInt("cport", v).apply() }
    var auto: Boolean
        get() = sp.getBoolean("auto", false)
        set(v) { sp.edit().putBoolean("auto", v).apply() }
    var autoStarted: Boolean
        get() = sp.getBoolean("autoStarted", false)
        set(v) { sp.edit().putBoolean("autoStarted", v).apply() }
    var mode: Mode
        get() = runCatching { Mode.valueOf(sp.getString("mode", "DESEMPENHO")!!) }.getOrDefault(Mode.DESEMPENHO)
        set(v) { sp.edit().putString("mode", v.name).apply() }
    var pausable: Set<String>
        get() = (sp.getStringSet("pausable", emptySet()) ?: emptySet()).toSet()
        set(v) { sp.edit().putStringSet("pausable", v.toSet()).apply() }
    var shield: Set<String>
        get() = (sp.getStringSet("shield", emptySet()) ?: emptySet()).toSet()
        set(v) { sp.edit().putStringSet("shield", v.toSet()).apply() }
    var custom: Set<String>
        get() = (sp.getStringSet("custom", setOf("kill", "hz")) ?: emptySet()).toSet()
        set(v) { sp.edit().putStringSet("custom", v.toSet()).apply() }
    private fun getList(k: String): List<String> {
        val a = JSONArray(sp.getString(k, "[]")); return List(a.length()) { a.getString(it) }
    }
    private fun putList(k: String, l: List<String>) { sp.edit().putString(k, JSONArray(l).toString()).apply() }
    var undo: List<String>
        get() = getList("undo")
        set(v) = putList("undo", v)
    var history: List<String>
        get() = getList("history")
        set(v) = putList("history", v)
    fun addHistory(s: String) {
        val st = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
        history = (listOf("$st  $s") + history).take(80)
    }
}

/** Diário de desfazer: cada ajuste grava o comando que o reverte (persistente). */
object Journal {
    fun active() = Prefs.undo.isNotEmpty()
    fun add(cmd: String) { Prefs.undo = Prefs.undo + cmd }
    fun has(key: String) = Prefs.undo.any { it.contains(key) }
}
