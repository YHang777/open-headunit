package com.andrerinas.openheadunit.lyrics

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View

/** A small, soft copy of Android Auto's picture. Stretched over the screen it is a blur, at next to no cost. */
object BlurredPicture {
    private const val WIDTH = 96
    private const val HEIGHT = 54
    private const val SHADE = 40 // Percent of the light that is left.
    private const val ART_SHADE = 50

    /** Calls [done] on the main thread, or never when this unit cannot read the picture back (before Android 7). */
    fun take(source: View?, done: (Bitmap) -> Unit) {
        if (source == null) return
        val main = Handler(Looper.getMainLooper())
        fun finish(picture: Bitmap) = LyricsRepository.background.executor.execute { blurred(picture, SHADE); main.post { done(picture) } }
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            when {
                source is TextureView -> source.getBitmap(bitmap)?.let(::finish)
                source is SurfaceView && Build.VERSION.SDK_INT >= 24 && source.holder.surface.isValid ->
                    PixelCopy.request(source, bitmap, { if (it == PixelCopy.SUCCESS) finish(bitmap) }, main)
            }
        } catch (_: IllegalArgumentException) {
            // The surface went away in between; the next try gets it.
        }
    }

    /** A backdrop out of a song's picture. */
    fun of(art: Bitmap): Bitmap = blurred(Bitmap.createScaledBitmap(art, WIDTH / 2, HEIGHT / 2, true).copy(Bitmap.Config.ARGB_8888, true), ART_SHADE, 5)

    /** Darkened here, once, rather than with a second layer over the whole screen in every frame. */
    private fun blurred(bitmap: Bitmap, light: Int, radius: Int = 6): Bitmap {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        blur(pixels, bitmap.width, bitmap.height, radius)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = (255 shl 24) or ((p shr 16 and 255) * light / 100 shl 16) or ((p shr 8 and 255) * light / 100 shl 8) or ((p and 255) * light / 100)
        }
        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return bitmap
    }

    /** Two box blurs each way, close to a Gaussian one. */
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int) {
        repeat(2) {
            for (y in 0 until height) row(pixels, y * width, 1, width, radius)
            for (x in 0 until width) row(pixels, x, width, height, radius)
        }
    }

    private fun row(pixels: IntArray, start: Int, step: Int, count: Int, radius: Int) {
        val line = IntArray(count) { pixels[start + it * step] }
        for (i in 0 until count) {
            var r = 0; var g = 0; var b = 0
            for (d in -radius..radius) {
                val p = line[(i + d).coerceIn(0, count - 1)]
                r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255
            }
            val n = radius * 2 + 1
            pixels[start + i * step] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
        }
    }
}
