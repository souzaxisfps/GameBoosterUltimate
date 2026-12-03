"${t.id}: ${e.message}"); false }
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
