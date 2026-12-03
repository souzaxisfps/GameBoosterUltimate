package com.gbu.booster

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlinx.coroutines.*

class MainActivity : Activity() {
    private val scope = MainScope()
    private lateinit var content: FrameLayout
    private lateinit var bar: LinearLayout
    private var idx = 0
    private var monJob: Job? = null
    private var onSnap: ((Snap) -> Unit)? = null
    private val names = listOf("PAINEL", "ADB", "APPS", "TELA", "LOG")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = C.BG; window.navigationBarColor = C.BAR
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG); fitsSystemWindows = true }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        bar = LinearLayout(this).apply { setBackgroundColor(C.BAR) }
        names.forEachIndexed { i, n ->
            bar.addView(tv(n, 12f, C.SUB, true).apply { gravity = Gravity.CENTER; setOnClickListener { show(i) } }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(52)))
        setContentView(root)
        if (Prefs.auto) startForegroundService(Intent(this, Guard::class.java))
        show(0)
    }

    override fun onResume() {
        super.onResume()
        monJob = scope.launch {
            while (isActive) {
                try { val s = Monitor.sample(); onSnap?.invoke(s) } catch (e: CancellationException) { throw e } catch (e: Throwable) { GLog.add("MON", e.toString()) }
                delay(2000)
            }
        }
    }

    override fun onPause() { monJob?.cancel(); super.onPause() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    // ---------- helpers ----------
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun launchSafe(block: suspend () -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { GLog.add("ERRO", e.toString()); toast("Erro: ${e.message}") }
    }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun wp() = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }
    private fun big() = LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(12) }
    private fun pad() = dp(14)
    private fun page(title: String): LinearLayout = col().apply {
        setPadding(pad(), dp(12), pad(), dp(24)); addView(tv(title, 20f, C.TEXT, true))
    }
    private fun metric(parent: LinearLayout, title: String): TextView {
        val c = card().apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(6), dp(3), 0) } }
        c.addView(tv(title, 11f, C.SUB)); val v = tv("—", 20f, C.TEXT, true); c.addView(v); parent.addView(c); return v
    }

    private fun show(i: Int) {
        idx = i; onSnap = null; GLog.onChange = null
        for (k in 0 until bar.childCount) (bar.getChildAt(k) as TextView).setTextColor(if (k == i) C.BLUE else C.SUB)
        val v = when (i) { 0 -> panel(); 1 -> connTab(); 2 -> appsTab(); 3 -> screenTab(); else -> logTab() }
        val sv = ScrollView(this).apply { addView(v); alpha = 0f; isFillViewport = true }
        content.removeAllViews(); content.addView(sv); sv.animate().alpha(1f).setDuration(180).start()
    }

    // ---------- PAINEL ----------
    private fun panel(): View {
        val c = page("GAME BOOSTER ULTIMATE")
        val status = tv("", 12f, C.SUB); c.addView(status)
        val r1 = row(); val vRam = metric(r1, "RAM"); val vCpu = metric(r1, "CPU"); val vTemp = metric(r1, "BATERIA"); c.addView(r1)
        val r2 = row(); val vHz = metric(r2, "TELA"); val vFps = metric(r2, "FPS"); val vTh = metric(r2, "TÉRMICA"); c.addView(r2)
        val chR = Chart(this, "RAM %", 100f, C.BLUE); val chC = Chart(this, "CPU %", 100f, C.PURPLE); val chT = Chart(this, "Bateria °C", 60f, 0xFFFF7A59.toInt())
        for (ch in listOf(chR, chC, chT)) c.addView(ch, LinearLayout.LayoutParams(-1, dp(84)).apply { topMargin = dp(8) })
        val bg = card(); bg.addView(tv("APPS EM 2º PLANO (RAM) · MAIORES CPU", 11f, C.BLUE, true))
        val bgTv = tv("conecte o ADB para listar", 12f, C.SUB); bg.addView(bgTv); c.addView(bg)

        c.addView(tv("MODO", 11f, C.BLUE, true).apply { setPadding(0, dp(14), 0, 0) })
        val chips = row(); val tw = col(); val chipBtns = ArrayList<Button>()
        fun renderTweaks() {
            tw.removeAllViews()
            val custom = Prefs.mode == Mode.PERSONALIZADO
            val act = Prefs.mode.active()
            for (t in Engine.tweaks) {
                val cbx = cb(t.title, t.id in act) { on -> Prefs.custom = if (on) Prefs.custom + t.id else Prefs.custom - t.id }
                cbx.isEnabled = custom; tw.addView(cbx)
                val ok = Build.VERSION.SDK_INT >= t.minSdk
                tw.addView(tv((if (ok) "✔ " else "✖ ") + t.need + (if (ok) "" else " (indisponível neste Android)"), 11f, if (ok) C.SUB else C.BAD)
                    .apply { setPadding(dp(32), 0, 0, dp(4)) })
            }
        }
        fun paintChips() { chipBtns.forEachIndexed { i, b -> skin(b, Mode.values()[i] == Prefs.mode) } }
        Mode.values().forEach { m ->
            val b = btn(m.short) { Prefs.mode = m; paintChips(); renderTweaks() }
            chipBtns.add(b); chips.addView(b, wp())
        }
        c.addView(chips)
        val tc = card(); tc.addView(tw); c.addView(tc)
        renderTweaks(); paintChips()

        val out = tv("", 12f, C.TEXT).apply { setPadding(0, dp(10), 0, 0) }
        c.addView(btn("⚡ OTIMIZAR AGORA", true) { launchSafe { out.text = "Otimizando…"; out.text = Engine.start(false) } }, big())
        c.addView(btn("🎮 OTIMIZAR E ABRIR O JOGO") {
            launchSafe {
                out.text = "Otimizando…"; out.text = Engine.start(false)
                if (Prefs.game.isNotEmpty()) packageManager.getLaunchIntentForPackage(Prefs.game)?.let { startActivity(it) }
            }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        c.addView(btn("↩ RESTAURAR CONFIGURAÇÕES") { launchSafe { out.text = Engine.restore("manual") } }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        val sw = Switch(this).apply {
            text = "Automação (detecta o jogo, aplica o modo e restaura)"; setTextColor(C.TEXT); isChecked = Prefs.auto
            setPadding(0, dp(12), 0, dp(4))
            setOnCheckedChangeListener { b2, on ->
                if (on && Prefs.game.isEmpty()) { toast("Escolha um jogo na aba APPS primeiro"); b2.isChecked = false; return@setOnCheckedChangeListener }
                Prefs.auto = on
                val it2 = Intent(this@MainActivity, Guard::class.java)
                if (on) startForegroundService(it2) else stopService(it2)
            }
        }
        c.addView(sw); c.addView(out)

        onSnap = { s ->
            val g = if (Prefs.game.isEmpty()) "nenhum jogo escolhido" else Device.label(Prefs.game)
            status.text = (if (Adb.connected) "● ADB conectado" else "○ ADB desconectado") + "  ·  🎮 $g"
            vRam.text = "${s.ramPct.toInt()}%"; vCpu.text = s.cpu?.let { "%.0f%%".format(it) } ?: "n/d"
            vTemp.text = s.temp?.let { "%.1f°".format(it) } ?: "n/d"; vHz.text = "${Math.round(s.hz)} Hz"
            vFps.text = s.fps?.let { "%.0f".format(it) } ?: "n/d"; vTh.text = s.thermal
            chR.push(s.ramPct); chC.push(s.cpu); chT.push(s.temp)
            bgTv.text = if (!Adb.connected) "conecte o ADB para listar" else
                (s.bg.joinToString("\n") + "\n\nCPU: " + s.cpuApps.joinToString(" · ")).trim()
        }
        return c
    }

    // ---------- ADB ----------
    private fun connTab(): View {
        val c = page("DEPURAÇÃO SEM FIO")
        c.addView(tv(Device.info(), 12f, C.SUB))
        val st = tv("", 14f, C.TEXT, true).apply { setPadding(0, dp(8), 0, 0) }; c.addView(st)
        fun refreshSt() { st.text = if (Adb.connected) "● Conectado a ${Prefs.host}:${Prefs.connPort}" else "○ Desconectado" }
        refreshSt()
        c.addView(tv("1) Opções do desenvolvedor › Depuração sem fio (ligue e fique no Wi-Fi).\n2) Toque em “Parear dispositivo com código” e digite aqui IP, porta de pareamento e código (pode usar tela dividida/janela flutuante para ver o código).\n3) Na tela principal da Depuração sem fio, copie o IP e a PORTA de conexão (diferente da de pareamento).", 12f, C.SUB).apply { setPadding(0, dp(6), 0, 0) })
        val host = edit("IP (ex.: 192.168.0.10 ou 127.0.0.1)", Prefs.host)
        val pport = edit("Porta de pareamento", "", true); val code = edit("Código de 6 dígitos", "", true)
        val cport = edit("Porta de conexão", if (Prefs.connPort > 0) "${Prefs.connPort}" else "", true)
        listOf(host, pport, code).forEach { c.addView(it) }
        c.addView(btn("PAREAR", true) {
            launchSafe {
                val ok = Adb.pair(host.text.toString().trim(), pport.text.toString().toIntOrNull() ?: 0, code.text.toString().trim())
                toast(if (ok) "Pareado! Agora conecte." else "Falha no pareamento (veja o LOG)")
            }
        }, big())
        c.addView(cport)
        val r = row()
        r.addView(btn("CONECTAR", true) {
            launchSafe {
                val ok = Adb.connect(host.text.toString().trim(), cport.text.toString().toIntOrNull() ?: 0)
                refreshSt(); toast(if (ok) "Conectado" else "Falha (veja o LOG)")
            }
        }, wp())
        r.addView(btn("RECONECTAR") {
            launchSafe { val ok = Adb.connect(Prefs.host, Prefs.connPort); refreshSt(); toast(if (ok) "Reconectado" else "Falhou — a porta muda ao religar a Depuração sem fio") }
        }, wp())
        r.addView(btn("DESCONECTAR") { launchSafe { Adb.disconnect(); refreshSt() } }, wp())
        c.addView(r)

        val out = tv("", 11f, C.TEXT).apply { typeface = Typeface.MONOSPACE }
        val oc = card(); oc.addView(tv("PERMISSÕES / COMPATIBILIDADE", 11f, C.BLUE, true)); oc.addView(out)
        c.addView(btn("VERIFICAR PERMISSÕES") {
            launchSafe {
                out.text = "Verificando…"
                val id = Shell.run("id", 4000, true).text.trim()
                val cmds = Shell.run("cmd -l", 6000, true).text
                val sb = StringBuilder(id + "\n")
                listOf("game", "appops", "notification", "thermalservice", "display").forEach { sb.append(if (cmds.contains(it)) "✔ " else "✖ ").append("serviço $it\n") }
                Engine.tweaks.forEach { sb.append(if (Build.VERSION.SDK_INT >= it.minSdk) "✔ " else "✖ ").append(it.title).append(" (API ${it.minSdk}+)\n") }
                sb.append("Fabricante: ${Build.MANUFACTURER} — refresh/Game Mode podem ser ignorados por ROMs que usam chaves próprias.")
                out.text = sb.toString()
            }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(12) })
        c.addView(oc)

        c.addView(tv("TERMINAL SEGURO (somente leitura)", 11f, C.BLUE, true).apply { setPadding(0, dp(14), 0, 0) })
        val cmd = edit("ex.: getprop ro.product.model", "")
        val res = tv("", 11f, C.TEXT).apply { typeface = Typeface.MONOSPACE }
        val allow = Regex("^(getprop|dumpsys|settings get|wm |cmd (package list|appops get|game|-l)|pm list|ps|cat /proc|am get|id|uname|pidof)")
        c.addView(cmd)
        c.addView(btn("EXECUTAR") {
            launchSafe {
                val s = cmd.text.toString().trim()
                if (!allow.containsMatchIn(s)) { res.text = "Somente comandos de leitura (getprop, dumpsys, settings get, wm, pm list, ps…)."; return@launchSafe }
                res.text = "…"; res.text = Shell.run(s, 10000).text.take(4000)
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        val rc = card(); rc.addView(res); c.addView(rc)
        return c
    }

    // ---------- APPS ----------
    private fun appsTab(): View {
        val c = page("JOGOS E APLICATIVOS")
        c.addView(tv("DEFINIR JOGO = alvo do Game Mode e da automação · PAUSAR = pode ser restringido durante a partida · PROTEGER = nunca é tocado. Apps do sistema, discador, SMS, teclado e launcher são sempre protegidos.", 12f, C.SUB))
        val q = edit("Buscar app…", ""); c.addView(q)
        val list = col(); c.addView(list)
        val all = ArrayList<AppInfo>()
        fun render() {
            list.removeAllViews()
            val f = q.text.toString().trim().lowercase()
            for (a in all) {
                if (f.isNotEmpty() && !a.label.lowercase().contains(f) && !a.pkg.contains(f)) continue
                val k = card(); val sel = Prefs.game == a.pkg
                k.addView(tv((if (sel) "🎮 " else "") + a.label + (if (a.game) "  · jogo" else ""), 15f, if (sel) C.PURPLE else C.TEXT, true))
                k.addView(tv(a.pkg, 11f, C.SUB))
                val r = row()
                r.addView(btn(if (sel) "JOGO ✔" else "DEFINIR JOGO", sel) { Prefs.game = a.pkg; render() }, wp())
                if (!a.system) {
                    r.addView(cb("Pausar", a.pkg in Prefs.pausable) { on -> Prefs.pausable = if (on) Prefs.pausable + a.pkg else Prefs.pausable - a.pkg }, wp())
                    r.addView(cb("Proteger", a.pkg in Prefs.shield) { on -> Prefs.shield = if (on) Prefs.shield + a.pkg else Prefs.shield - a.pkg }, wp())
                }
                k.addView(r); list.addView(k)
            }
        }
        q.onText { render() }
        launchSafe { all.addAll(withContext(Dispatchers.IO) { Device.apps() }); render() }
        return c
    }

    // ---------- TELA / TOQUE ----------
    private fun screenTab(): View {
        val c = page("TELA · FPS · TOQUE")
        val d = card(); d.addView(tv("TAXA DE ATUALIZAÇÃO", 11f, C.BLUE, true))
        d.addView(tv("Atual: ${Math.round(Device.hz())} Hz\nSuportadas: " + Device.modesHz().joinToString { "$it Hz" } +
            "\nO app não desbloqueia FPS: só pede ao sistema um modo que o aparelho já suporta; o jogo decide o FPS real.", 12f, C.TEXT))
        val hr = row(); Device.modesHz().take(4).forEach { hz -> hr.addView(btn("$hz Hz") { launchSafe { toast(Engine.setRefresh(hz)) } }, wp()) }
        d.addView(hr); c.addView(d)

        val t = card(); t.addView(tv("TÉRMICA", 11f, C.BLUE, true))
        val tt = tv("Status: ${Device.thermal()} · Bateria: ${Device.batteryTemp()?.let { "%.1f°C".format(it) } ?: "n/d"}", 12f, C.TEXT); t.addView(tt)
        t.addView(btn("LER dumpsys thermalservice") {
            launchSafe { tt.text = Shell.run("dumpsys thermalservice | head -n 30", 8000).text.take(1800) }
        }); c.addView(t)

        val tb = card(); tb.addView(tv("TOUCH BOOST", 11f, C.BLUE, true))
        tb.addView(tv("Ajustes reais e reversíveis. Não altera a taxa de amostragem do touch (limite do hardware).", 12f, C.SUB))
        val msg = tv("", 12f, C.TEXT)
        val br = row()
        br.addView(btn("PRESSÃO LONGA 250 ms") { launchSafe { msg.text = Engine.touchBoost() } }, wp())
        br.addView(btn("MOSTRAR TOQUES") { launchSafe { msg.text = Engine.showTouches(true) } }, wp())
        tb.addView(br)
        val br2 = row()
        br2.addView(btn("ESCONDER TOQUES") { launchSafe { msg.text = Engine.showTouches(false) } }, wp())
        br2.addView(btn("↩ RESTAURAR") { launchSafe { msg.text = Engine.restore("tela/toque") } }, wp())
        tb.addView(br2)
        val br3 = row()
        br3.addView(btn("AJUSTES DE TELA") { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }, wp())
        br3.addView(btn("OPÇÕES DO DEV.") { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }, wp())
        tb.addView(br3); tb.addView(msg); c.addView(tb)

        val lat = card(); lat.addView(tv("TESTE DE RESPOSTA AO TOQUE", 11f, C.BLUE, true))
        val lr = tv("Toque na área abaixo.", 12f, C.TEXT)
        lat.addView(TouchPad(this) { lr.text = it }, LinearLayout.LayoutParams(-1, dp(200)).apply { topMargin = dp(8) })
        lat.addView(lr); c.addView(lat)
        return c
    }

    // ---------- LOG ----------
    private fun logTab(): View {
        val c = page("HISTÓRICO E LOGS")
        val h = card(); h.addView(tv("OTIMIZAÇÕES", 11f, C.BLUE, true))
        h.addView(tv(Prefs.history.joinToString("\n\n").ifEmpty { "(vazio)" }, 12f, C.TEXT)); c.addView(h)
        val l = card(); l.addView(tv("LOGS DE DIAGNÓSTICO", 11f, C.BLUE, true))
        val lv = tv(GLog.text(), 10f, C.SUB).apply { typeface = Typeface.MONOSPACE }; l.addView(lv); c.addView(l)
        GLog.onChange = { runOnUiThread { lv.text = GLog.text() } }
        val r = row()
        r.addView(btn("COMPARTILHAR") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, GLog.text()), "Logs"))
        }, wp())
        r.addView(btn("LIMPAR") { GLog.clear(); lv.text = "" }, wp())
        c.addView(r)
        return c
    }
}
