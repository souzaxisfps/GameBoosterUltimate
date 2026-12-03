    suspend fun connect(host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            if (connected) runCatching { m.disconnect() }
            val r: Any? = m.connect(host, port)
            val ok = r != false && connected
            GLog.add("ADB", if (ok) "conectado a $host:$port" else "conexão não estabelecida")
            if (ok) { Prefs.host = host; Prefs.connPort = port }
            ok
        } catch (e: Throwable) { GLog.add("ADB", "falha ao conectar: ${e.message}"); false }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { m.disconnect() }; GLog.add("ADB", "desconectado")
    }
}

data class Out(val ok: Boolean, val text: String)

object Shell {
    private val mutex = Mutex()
    private val deny = Regex(
        "(?i)(^|[\\s;&|])(rm|rmdir|dd|mkfs|reboot|poweroff|su|wipe|format|recovery|bootloader)(\\s|$)" +
            "|pm\\s+(uninstall|clear|disable|hide|suspend|trim)|factory|am\\s+(broadcast|instrument)|setprop|svc\\s+(power|data)|content\\s+(delete|insert)|>"
    )
    private val bad = Regex("(?i)exception|error:|unknown command|not found|permission denial|inaccessible|can't find|unknown option|failed")

    suspend fun run(cmd: String, timeoutMs: Long = 8000, quiet: Boolean = false): Out {
        if (deny.containsMatchIn(cmd)) { GLog.add("SHELL", "BLOQUEADO: $cmd"); return Out(false, "Comando bloqueado por segurança.") }
        if (!Adb.connected) return Out(false, "ADB desconectado.")
        return mutex.withLock {
            val txt = try {
                withTimeoutOrNull(timeoutMs) {
                    runInterruptible(Dispatchers.IO) {
                        Adb.m.openStream("shell:$cmd").use { s -> s.openInputStream().bufferedReader().readText() }
                    }
                }
            } catch (e: Throwable) { GLog.add("SHELL", "erro em '$cmd': ${e.message}"); return@withLock Out(false, e.message ?: "erro") }
            if (txt == null) { GLog.add("SHELL", "tempo esgotado: $cmd"); return@withLock Out(false, "tempo esgotado") }
            val ok = !bad.containsMatchIn(txt)
            if (!quiet) GLog.add("SHELL", "$cmd → ${if (ok) "ok" else "ERRO"} ${txt.trim().take(120)}")
            Out(ok, txt)
        }
    }
}
