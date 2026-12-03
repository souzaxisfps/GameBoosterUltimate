package com.gbu.booster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import kotlinx.coroutines.*

/** Automação: detecta o jogo escolhido (via ADB), aplica o modo e restaura quando o processo some. */
class Guard : Service() {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var job: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("gbu", "Automação de jogos", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "gbu").setContentTitle("Game Booster Ultimate")
            .setContentText("Automação ativa — aguardando o jogo escolhido").setSmallIcon(android.R.drawable.ic_media_play).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (job == null) job = scope.launch { loop() }
        return START_STICKY
    }

    private suspend fun CoroutineScope.loop() {
        var gone = 0
        var lastTry = 0L
        GLog.add("AUTO", "automação iniciada")
        while (isActive) {
            try {
                val now = SystemClock.elapsedRealtime()
                if (!Adb.connected && Prefs.connPort > 0 && now - lastTry > 20_000) {
                    lastTry = now; GLog.add("AUTO", "tentando reconectar ADB…"); Adb.connect(Prefs.host, Prefs.connPort)
                }
                val g = Prefs.game
                if (Adb.connected && g.isNotEmpty()) {
                    val top = Device.topPkg()
                    if (top == g) {
                        gone = 0
                        if (!Journal.active()) { GLog.add("AUTO", "jogo detectado"); Engine.start(true) }
                    } else if (Journal.active() && Prefs.autoStarted) {
                        if (!Device.running(g)) gone++ else gone = 0
                        if (gone >= 3) { GLog.add("AUTO", "jogo fechado"); Engine.restore("jogo fechado"); gone = 0 }
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { GLog.add("AUTO", "erro: ${e.message}") }
            delay(3000)
        }
    }

    override fun onDestroy() { scope.cancel(); GLog.add("AUTO", "automação parada"); super.onDestroy() }
}
