package com.gbu.booster

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

object C {
    val BG = 0xFF0A0C18.toInt(); val BAR = 0xFF10132A.toInt(); val CARD = 0xFF151A36.toInt(); val STROKE = 0xFF262C57.toInt()
    val BLUE = 0xFF3D7BFF.toInt(); val PURPLE = 0xFF8B5CF6.toInt(); val TEXT = 0xFFE8EAF6.toInt(); val SUB = 0xFF8E94B8.toInt()
    val OK = 0xFF3DDC97.toInt(); val BAD = 0xFFFF5C7A.toInt()
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.tv(t: String, size: Float = 14f, color: Int = C.TEXT, bold: Boolean = false) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color); if (bold) setTypeface(typeface, Typeface.BOLD)
}

fun Context.card() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(14), dp(12), dp(14), dp(12))
    background = GradientDrawable().apply { setColor(C.CARD); cornerRadius = dp(16).toFloat(); setStroke(dp(1), C.STROKE) }
    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(8), 0, 0) }
}

fun Context.skin(b: Button, selected: Boolean) {
    b.background = if (selected) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(C.BLUE, C.PURPLE)).apply { cornerRadius = dp(14).toFloat() }
    else GradientDrawable().apply { setColor(C.CARD); cornerRadius = dp(14).toFloat(); setStroke(dp(1), C.STROKE) }
}

fun Context.btn(t: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
    text = t; setTextColor(C.TEXT); textSize = 13f; isAllCaps = false; stateListAnimator = null
    setTypeface(typeface, Typeface.BOLD); skin(this, primary)
    setOnClickListener { onClick() }
    setOnTouchListener { v, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }
        false
    }
}

fun Context.cb(t: String, checked: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
    text = t; setTextColor(C.TEXT); textSize = 12f; isChecked = checked
    setOnCheckedChangeListener { _, on -> onChange(on) }
}

fun Context.edit(hint: String, value: String, number: Boolean = false) = EditText(this).apply {
    this.hint = hint; setText(value); setTextColor(C.TEXT); setHintTextColor(C.SUB); textSize = 14f
    if (number) inputType = android.text.InputType.TYPE_CLASS_NUMBER
    background = GradientDrawable().apply { setColor(C.CARD); cornerRadius = dp(12).toFloat(); setStroke(dp(1), C.STROKE) }
    setPadding(dp(12), dp(10), dp(12), dp(10))
    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(6), 0, 0) }
}

fun EditText.onText(f: () -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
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
