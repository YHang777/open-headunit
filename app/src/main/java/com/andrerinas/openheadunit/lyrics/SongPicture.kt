package com.andrerinas.openheadunit.lyrics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** Makes a song's picture ready to draw as it is: cut, rounded and in its final size. Not for the main thread. */
object SongPicture {
    fun decode(bytes: ByteArray, size: Int): Bitmap? = try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        var sample = 1
        while (minOf(options.outWidth, options.outHeight) / (sample * 2) >= size) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: OutOfMemoryError) {
        null
    }

    /** The picture with round corners; without one, a plain card with a note. */
    fun card(art: Bitmap?, size: Int): Bitmap = draw(size) { canvas, paint ->
        paint.shader = shader(art, size.toFloat(), 0f)
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), size * 0.06f, size * 0.06f, paint)
        if (art == null) note(canvas, size / 2f, size / 2f, size * 0.4f)
    }

    /** A record with the picture as its label. */
    fun record(art: Bitmap?, size: Int): Bitmap = draw(size) { canvas, paint ->
        val middle = size / 2f
        paint.color = 0xFF0C0C0E.toInt()
        canvas.drawCircle(middle, middle, middle - 1, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.003f
        for (ring in 0..9) {
            paint.color = if (ring % 3 == 0) 0x38FFFFFF else 0x1AFFFFFF
            canvas.drawCircle(middle, middle, size * (0.33f + ring * 0.0165f), paint)
        }
        paint.style = Paint.Style.FILL
        val label = size * 0.6f
        paint.color = 0xFFFFFFFF.toInt()
        paint.shader = shader(art, label, middle - label / 2)
        canvas.drawCircle(middle, middle, label / 2, paint)
        paint.shader = null
        if (art == null) note(canvas, middle, middle - label * 0.22f, label * 0.3f)
        paint.color = 0xFF0C0C0E.toInt()
        canvas.drawCircle(middle, middle, size * 0.022f, paint)
    }

    private fun draw(size: Int, with: (Canvas, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { with(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }

    private fun shader(art: Bitmap?, size: Float, at: Float): Shader =
        if (art == null) LinearGradient(at, at, at + size, at + size, 0xFF4A5568.toInt(), 0xFF1F2430.toInt(), Shader.TileMode.CLAMP)
        else BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            val scale = size / minOf(art.width, art.height)
            setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(at + (size - art.width * scale) / 2, at + (size - art.height * scale) / 2) })
        }

    private fun note(canvas: Canvas, x: Float, y: Float, size: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9AA3B2.toInt() }
        val unit = size / 20f
        fun at(v: Float) = v * unit
        canvas.drawCircle(x - at(3f), y + at(6f), at(3.8f), paint)
        canvas.drawRect(x - at(1.2f), y - at(9f), x + at(0.8f), y + at(6f), paint)
        canvas.drawRect(x + at(0.8f), y - at(9f), x + at(6f), y - at(5f), paint)
    }
}
