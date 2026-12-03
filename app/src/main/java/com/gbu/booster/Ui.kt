CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { f() }
    override fun afterTextChanged(s: Editable?) {}
})

/** Gráfico de linha desenhado em Canvas (60 amostras). */
class Chart(ctx: Context, private val label: String, private val max: Float, private val color: Int) : View(ctx) {
    private val data = FloatArray(60) { Float.NaN }
    private var last = Float.NaN
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun push(v: Float?) {
        System.arraycopy(data, 1, data, 0, 59); data[59] = v ?: Float.NaN; last = data[59]; invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL; p.color = C.CARD; c.drawRoundRect(0f, 0f, w, h, 32f, 32f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = C.STROKE
        for (i in 1..3) c.drawLine(0f, h * i / 4f, w, h * i / 4f, p)
        val path = Path(); var started = false
        for (i in 0 until 60) {
            val v = data[i]; if (v.isNaN()) continue
            val x = w * i / 59f; val y = h - (h - 40f) * (v / max).coerceIn(0f, 1f) - 8f
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
        }
        p.color = color; p.strokeWidth = 5f; p.strokeJoin = Paint.Join.ROUND; c.drawPath(path, p)
        p.style = Paint.Style.FILL; p.textSize = 30f; p.color = C.SUB
        c.drawText("$label  ${if (last.isNaN()) "—" else "%.0f".format(last)}", 20f, 34f, p)
    }
}

/** Mede o tempo entre o evento de toque e o próximo quadro do app (parte de software; não é a latência do hardware). */
class TouchPad(ctx: Context, private val report: (String) -> Unit) : View(ctx) {
    private val s = ArrayList<Double>()
    private var tx = -1f; private var ty = -1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { tx = -1f; invalidate(); return true }
        tx = e.x; ty = e.y
        val t = e.eventTime
        invalidate()
        Choreographer.getInstance().postFrameCallback {
            val d = System.nanoTime() / 1_000_000.0 - t
            if (d in 0.0..500.0) {
                s.add(d); if (s.size > 60) s.removeAt(0)
                report("Toque → próximo quadro: média %.1f ms · mín %.1f · máx %.1f (%d amostras)".format(s.average(), s.min(), s.max(), s.size))
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL; p.color = C.CARD; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 32f, 32f, p)
        p.color = C.SUB; p.textSize = 32f; c.drawText("Toque e arraste aqui", 28f, 52f, p)
        if (tx >= 0) { p.color = C.PURPLE; c.drawCircle(tx, ty, 46f, p) }
    }
}
