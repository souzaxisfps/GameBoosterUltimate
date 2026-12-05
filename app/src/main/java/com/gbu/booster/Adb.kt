package com.gbu.booster

import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

class AdbMgr : AbsAdbConnectionManager() {
    private val priv: PrivateKey
    private val cert: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val kf = File(App.ctx.filesDir, "adb_key.pk8")
        val cf = File(App.ctx.filesDir, "adb_cert.der")
        var p: PrivateKey? = null
        var c: Certificate? = null
        try {
            if (kf.exists() && cf.exists()) {
                p = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(kf.readBytes()))
                c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cf.readBytes()))
            }
        } catch (e: Exception) { GLog.add("ADB", "chave salva inválida, gerando outra") }
        if (p == null || c == null) {
            val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=GameBoosterUltimate")
            val now = Date()
            val end = Date(now.time + 3650L * 86_400_000L)
            val holder = JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(System.nanoTime() and Long.MAX_VALUE), now, end, name, kp.public
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(kp.private))
            p = kp.private
            c = JcaX509CertificateConverter().getCertificate(holder)
            kf.writeBytes(p.encoded); cf.writeBytes(c.encoded)
            GLog.add("ADB", "par de chaves gerado (fica só neste aparelho)")
        }
        priv = p!!; cert = c!!
    }

    override fun getPrivateKey(): PrivateKey = priv
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "GameBoosterUltimate"
}

object Adb {
    val m: AdbMgr by lazy { AdbMgr() }
    val connected: Boolean get() = try { m.isConnected } catch (e: Throwable) { false }

    suspend fun pair(host: String, port: Int, code: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val r: Any? = m.pair(host, port, code)
            val ok = r != false
            GLog.add("ADB", if (ok) "pareamento concluído com $host:$port" else "pareamento recusado")
            ok
        } catch (e: Throwable) { GLog.add("ADB", "falha no pareamento: ${e.message}"); false }
    }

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
