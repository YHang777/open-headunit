package com.andrerinas.openheadunit.lyrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** One huge word that is a window onto the song's picture, which slides by behind it. */
class KeyWord(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
    private val matrix = Matrix()
    private var words: SceneArt.Words? = null
    private var picture: Bitmap? = null
    private var part = 0f

    fun set(words: SceneArt.Words?) { this.words = words; visibility = if (words?.key == null) GONE else VISIBLE; slide(part) }

    fun fill(picture: Bitmap?) {
        this.picture = picture
        paint.shader = picture?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        slide(part)
    }

    /** From -1, the left end of the picture, to 1. */
    fun slide(to: Float) {
        part = to
        val at = words?.takeIf { it.key != null }?.at ?: return
        val picture = picture
        if (picture != null) {
            // Wider than the word, so that there is some of it to come.
            val more = at.width() * MORE
            matrix.set(SceneArt.filling(picture, RectF(at.left - more, at.top - at.height() * MORE, at.right + more, at.bottom + at.height() * MORE)))
            matrix.postTranslate(more * to, 0f)
            // Set anew, as a shader that was only changed is not always drawn again.
            paint.shader?.setLocalMatrix(matrix)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) { words?.key?.let { canvas.drawPath(it, paint) } }

    override fun hasOverlappingRendering() = false

    private companion object { const val MORE = 0.22f }
}
