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
