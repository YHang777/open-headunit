package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.widget.TextView

/** Text that fills with [bright] from its first word to its last, row by row, over its own dimmer colour. */
@SuppressLint("AppCompatCustomView")
class KaraokeText(context: Context, private val bright: Int, private val dim: Int) : TextView(context) {
    /** From 0 to 1, or null for plain bright text. */
    var sung: Float? = null
        set(value) {
            if ((field == null) != (value == null)) setTextColor(if (value == null) bright else dim)
            field = value
            invalidate()
        }

    init { setTextColor(bright) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rows = layout ?: return
        var left = (sung ?: return) * (0 until rows.lineCount).sumOf { rows.getLineWidth(it).toDouble() }.toFloat()
        for (row in 0 until rows.lineCount) {
            if (left <= 0f) break
            canvas.save()
            canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
            val from = rows.getLineLeft(row)
            canvas.clipRect(from, rows.getLineTop(row).toFloat(), from + minOf(left, rows.getLineWidth(row)), rows.getLineBottom(row).toFloat())
            paint.color = bright
            rows.draw(canvas)
            canvas.restore()
            left -= rows.getLineWidth(row)
        }
    }
}
