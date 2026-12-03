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
