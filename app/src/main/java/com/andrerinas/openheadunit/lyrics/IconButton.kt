package com.andrerinas.openheadunit.lyrics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** A small round button with a drawn icon, as old units lack many symbols in their fonts. */
@SuppressLint("ViewConstructor")
class IconButton(context: Context, icon: Icon) : View(context) {
    enum class Icon { NOTE, STAR, EXPAND, SHRINK, PREVIOUS, PLAY, PAUSE, NEXT, LATER, EARLIER }

    var icon = icon
        set(value) { field = value; invalidate() }
    /** Without the dark disc behind it. */
    var plain = false
        set(value) { if (field != value) { field = value; invalidate() } }
    private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val path = Path()

    // Else Android draws a half-transparent button in a layer of its own, again with every frame of the map.
    override fun hasOverlappingRendering() = false

    /** Drawn on a field of 24 by 24 in the middle of the button. */
    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width, height) / 2f
        if (!plain) canvas.drawCircle(width / 2f, height / 2f, radius, back)
        val unit = radius * 1.15f / 24f
        canvas.translate(width / 2f - 12 * unit, height / 2f - 12 * unit)
        canvas.scale(unit, unit)
        path.rewind()
        when (icon) {
            Icon.NOTE -> {
                canvas.drawCircle(8.5f, 18f, 3.5f, fill)
                canvas.drawRect(10f, 3f, 12f, 18f, fill)
                canvas.drawRect(10f, 3f, 18f, 7f, fill)
            }
            Icon.STAR -> {
                path.moveTo(12f, 1f); path.quadTo(13f, 11f, 23f, 12f); path.quadTo(13f, 13f, 12f, 23f)
                path.quadTo(11f, 13f, 1f, 12f); path.quadTo(11f, 11f, 12f, 1f)
                canvas.drawPath(path, fill)
            }
            Icon.PLAY -> {
                path.moveTo(7f, 4f); path.lineTo(20f, 12f); path.lineTo(7f, 20f); path.close()
                canvas.drawPath(path, fill)
            }
            Icon.PAUSE -> {
                canvas.drawRect(6f, 4f, 10f, 20f, fill)
                canvas.drawRect(14f, 4f, 18f, 20f, fill)
            }
            Icon.PREVIOUS, Icon.NEXT -> {
                if (icon == Icon.PREVIOUS) canvas.scale(-1f, 1f, 12f, 12f)
                path.moveTo(5f, 5f); path.lineTo(15.5f, 12f); path.lineTo(5f, 19f); path.close()
                canvas.drawPath(path, fill)
                canvas.drawRect(16.5f, 5f, 19f, 19f, fill)
            }
            // The words back, or ahead.
            Icon.LATER, Icon.EARLIER -> {
                if (icon == Icon.LATER) canvas.scale(-1f, 1f, 12f, 12f)
                for (x in 0..1) { path.moveTo(5f + 8 * x, 5f); path.lineTo(11.5f + 8 * x, 12f); path.lineTo(5f + 8 * x, 19f) }
                canvas.drawPath(path, line)
            }
            // Four corners, pointing out or in.
            Icon.EXPAND, Icon.SHRINK -> {
                val tip = if (icon == Icon.EXPAND) 4f else 9f
                val end = if (icon == Icon.EXPAND) 9f else 4f
                for (x in 0..1) for (y in 0..1) {
                    fun at(v: Float, far: Int) = if (far == 1) 24f - v else v
                    path.moveTo(at(end, x), at(tip, y)); path.lineTo(at(tip, x), at(tip, y)); path.lineTo(at(tip, x), at(end, y))
                }
                canvas.drawPath(path, line)
            }
        }
    }
}
