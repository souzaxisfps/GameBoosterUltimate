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
    @Synchronized fun clear() { buf.clear(); File(Ap
