package com.gbu.booster

import android.os.Build
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Engine {
    private val lock = Mutex()

    class Ctx(val game: String, val targets: List<String>)
    class Tweak(val id: String, val title: String, val need: String, val minSdk: Int, val run: suspend (Ctx) -> Boolean)

    /** Grava o valor atual (uma única vez por chave) e aplica o novo; o comando de volta vai para o diário. */
    private suspend fun setting(ns: String, key: String, v: String): Boolean {
        val first = !Journal.has(key)
        val old = if (first) Shell.run("settings get $ns $key", 5000, true).text.trim() else ""
        val r = Shell.run("settings put $ns $key $v", 5000)
        if (r.ok && first) Journal.add(if (old.isEmpty() || old == "null") "settings delete $ns $key" else "settings put $ns $key $old")
        return r.ok
    }

    val tweaks = listOf(
        Tweak("kill", "Encerrar processos em 2º plano dos apps marcados", "am kill (só processos seguros de encerrar) · Android 5+", 21) { c ->
            c.targets.forEach { Shell.run("am kill $it", 5000, true) }
            GLog.add("ENGINE", "am kill em ${c.targets.size} apps"); true
        },
        Tweak("bg", "Restringir 2º plano dos apps marcados", "cmd appops RUN_ANY_IN_BACKGROUND · reversível · Android 9+", 28) { c ->
            var n = 0
            for (p in c.targets) {
                val g = Shell.run("cmd appops get $p RUN_ANY_IN_BACKGROUND", 5000, true).text
                if (g.contains("ignore") || g.contains("deny")) continue
                val a = Shell.run("cmd appops set $p RUN_ANY_IN_BACKGROUND ignore", 5000, true)
                Shell.run("cmd appops set $p RUN_IN_BACKGROUND ignore", 5000, true)
                if (a.ok) {
                    Journal.add("cmd appops set $p RUN_ANY_IN_BACKGROUND default")
                    Journal.add("cmd appops set $p RUN_IN_BACKGROUND default"); n++
                }
            }
            GLog.add("ENGINE", "appops restrito em $n apps"); true
        },
        Tweak("game", "Game Mode do sistema → desempenho (jogo escolhido)", "cmd game · Android 12+ · depende do jogo/fabricante", 31) { c ->
            if (c.game.isEmpty()) { GLog.add("ENGINE", "sem jogo escolhido"); false } else {
                val r = Shell.run("cmd game mode performance ${c.game}", 5000)
                if (r.ok) Journal.add("cmd game mode standard ${c.game}")
                r.ok
            }
        },
        Tweak("hz", "Taxa de atualização máxima da tela", "settings system peak/min_refresh_rate · Android 11+ · depende do fabricante", 30) { _ ->
            val hz = Device.maxHz().toString()
            val a = setting("system", "peak_refresh_rate", hz)
            val b = setting("system", "min_refresh_rate", hz)
            a && b
        },
        Tweak("anim", "Animações do sistema em 0,5x", "settings global *_scale · Android 5+", 21) { _ ->
            val a = setting("global", "window_animation_scale", "0.5")
            val b = setting("global", "transition_animation_scale", "0.5")
            val c = setting("global", "animator_duration_scale", "0.5")
            a && b && c
        },
        Tweak("dnd", "Não perturbe: só prioritárias (ligações continuam)", "cmd notification set_dnd · Android 10+", 29) { _ ->
            val z = Shell.run("settings get global zen_mode", 5000, true).text.trim()
            val r = Shell.run("cmd notification set_dnd priority", 5000)
            if (r.ok) Journal.add("cmd notification set_dnd " + when (z) { "1" -> "priority"; "2" -> "none"; "3" -> "alarms"; else -> "off" })
            r.ok
        },
        Tweak("touch", "Toque: pressão longa em 250 ms", "settings secure long_press_timeout · Android 5+", 21) { _ ->
            setting("secure", "long_press_timeout", "250")
        }
    )

    fun targets(): List<String> {
        val hp = Device.hardProtected()
        return Prefs.pausable.filter { it !in Prefs.shield && it !in hp && it != Prefs.game && !Device.essential(it) }
    }

    suspend fun start(auto: Boolean): String = lock.withLock {
        if (!Adb.connected) return@withLock "✖ ADB desconectado. Conecte na aba ADB."
        if (Journal.active()) return@withLock "Já há ajustes ativos. Toque em RESTAURAR antes de otimizar de novo."
        val mode = Prefs.mode
        val ids = mode.active()
        val ctx = Ctx(Prefs.game, targets())
        val before = Device.ram().second
        val sb = StringBuilder("Modo ${mode.label}\n")
        var okN = 0
        for (t in tweaks.filter { it.id in ids }) {
            if (Build.VERSION.SDK_INT < t.minSdk) { sb.append("↷ ${t.title}: requer API ${t.minSdk}\n"); continue }
            val ok = try { t.run(ctx) } catch (e: Throwable) { GLog.add("ENGINE", "${t.id}: ${e.message}"); false }
            if (ok) okN++
            sb.append(if (ok) "✔ " else "✖ ").append(t.title).append('\n')
        }
        Prefs.autoStarted = auto
        delay(1200)
        val after = Device.ram().second
        sb.append("RAM livre: $before MB → $after MB")
        Prefs.addHistory("${if (auto) "AUTO" else "OTIMIZAR"} [${mode.label}] ${if (ctx.game.isEmpty()) "sem jogo" else Device.label(ctx.game)} · $okN ajustes · RAM livre $before→$after MB")
        sb.toString()
    }

    suspend fun restore(reason: String): String = lock.withLock {
        val u = Prefs.undo
        if (u.isEmpty()) return@withLock "Nada a restaurar."
        if (!Adb.connected) return@withLock "✖ ADB desconectado — os ajustes continuam salvos e serão desfeitos quando você reconectar e tocar em RESTAURAR."
        val fails = u.reversed().filter { !Shell.run(it, 5000, true).ok }
        Prefs.undo = fails.reversed()
        Prefs.autoStarted = false
        Prefs.addHistory("RESTAURAR ($reason) · ${u.size - fails.size}/${u.size} revertidos")
        if (fails.isEmpty()) "✔ Tudo restaurado (${u.size} ajustes)." else "⚠ ${fails.size} ajuste(s) não reverteram; continuam no diário."
    }

    suspend fun setRefresh(hz: Int): String = lock.withLock {
        if (!Adb.connected) return@withLock "✖ ADB desconectado."
        val ok = setting("system", "peak_refresh_rate", "$hz") && setting("system", "min_refresh_rate", "$hz")
        if (ok) "✔ Pedido de $hz Hz enviado (o sistema/fabricante decide). Use RESTAURAR para voltar." else "✖ O sistema recusou (depende do fabricante)."
    }

    suspend fun touchBoost(): String = lock.withLock {
        if (!Adb.connected) return@withLock "✖ ADB desconectado."
        if (setting("secure", "long_press_timeout", "250")) "✔ Pressão longa em 250 ms. Restaurável." else "✖ Falhou."
    }

    suspend fun showTouches(on: Boolean): String = lock.withLock {
        if (!Adb.connected) return@withLock "✖ ADB desconectado."
        if (setting("system", "show_touches", if (on) "1" else "0")) "✔ Mostrar toques ${if (on) "ligado" else "desligado"}." else "✖ Falhou."
    }
}
