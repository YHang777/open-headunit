package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.abs

/**
 * All lines of a song, scrolling so that the sung one stays in place. Kept as one picture on the graphics chip:
 * it is only drawn anew while it scrolls, so tilting it in 3D costs a slow unit next to nothing.
 */
@SuppressLint("ViewConstructor")
class ScrollText(context: Context) : View(context) {
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
    private var lines = listOf<String>()
    private val rows = HashMap<Int, StaticLayout>()
    private var at = 0
    private var before = 0
    private var fresh = true
    private var startedAt = 0L
    private var progress = 1f
    var centered = false
        set(value) { if (field != value) { field = value; rows.clear(); invalidate() } }
    /** Where the sung line stands, from 0 at the top to 1. */
    var anchor = 0.45f
        set(value) { if (field != value) { field = value; invalidate() } }
    private val frame = Runnable { step() }

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    fun setTextSize(px: Float) { if (paint.textSize != px) { paint.textSize = px; rows.clear(); invalidate() } }

    fun setLines(all: List<String>) {
        if (lines == all) return
        lines = all
        rows.clear()
        at = 0
        fresh = true
        progress = 1f
        invalidate()
    }

    fun go(index: Int) {
        val next = index.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        if (next == at && !fresh) return
        before = at
        at = next
        removeCallbacks(frame)
        // The first line after a new song, or a long way: at once.
        progress = if (fresh || !isShown || abs(at - before) > NEAR) 1f else 0f
        fresh = false
        startedAt = 0L
        if (rows.size > KEPT) rows.clear()
        invalidate()
        if (progress < 1f) postOnAnimation(frame)
    }

    private fun step() {
        val now = android.os.SystemClock.uptimeMillis()
        if (startedAt == 0L) startedAt = now
        progress = ((now - startedAt).toFloat() / SCROLL_MS).coerceAtMost(1f)
        invalidate()
        if (progress < 1f) postOnAnimationDelayed(frame, FRAME_MS)
    }

    private fun row(index: Int) = rows.getOrPut(index) {
        @Suppress("DEPRECATION")
        StaticLayout(lines[index], paint, width.coerceAtLeast(1), if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { rows.clear() }

    override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (lines.isEmpty() || width == 0) return
        val gap = paint.textSize * GAP
        val eased = 1 - (1 - progress) * (1 - progress) * (1 - progress)
        val middle = height * anchor
        var shift = 0f
        if (progress < 1f) {
            for (i in minOf(at, before) until maxOf(at, before)) shift += (row(i).height + row(i + 1).height) / 2f + gap
            if (at < before) shift = -shift
        }
        val top = middle - row(at).height / 2f + shift * (1 - eased)
        var y = top
        var i = at
        while (i < lines.size && y < height) { draw(canvas, i, y, middle, eased); y += row(i).height + gap; i++ }
        y = top
        i = at - 1
        while (i >= 0) { y -= row(i).height + gap; if (y + row(i).height < 0) break; draw(canvas, i, y, middle, eased); i-- }
    }

    private fun draw(canvas: Canvas, index: Int, y: Float, middle: Float, eased: Float) {
        val row = row(index)
        val off = y + row.height / 2f - middle
        val far = abs(off) / (if (off < 0) middle else height - middle)
        val dim = (DIM * (1.05f - far)).coerceIn(0f, DIM)
        val lit = when (index) { at -> eased; before -> 1 - eased; else -> 0f }
        paint.alpha = ((dim + (1 - dim) * lit) * 255).toInt()
        if (paint.alpha == 0) return
        canvas.save()
        canvas.translate(0f, y)
        row.draw(canvas)
        canvas.restore()
    }

    private companion object {
        const val NEAR = 3
        const val KEPT = 30
        const val SCROLL_MS = 450f
        const val FRAME_MS = 16L // Every second frame.
        const val GAP = 0.62f
        const val DIM = 0.55f
    }
}
