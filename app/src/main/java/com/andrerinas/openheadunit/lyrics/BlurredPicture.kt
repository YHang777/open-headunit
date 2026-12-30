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

    /** Calls [done] on the main thread, or never when this unit cannot read the picture back (before Android 7). */
    fun take(source: View?, done: (Bitmap) -> Unit) {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            when {
                source is TextureView -> source.getBitmap(bitmap)?.let { done(blurred(it)) }
                source is SurfaceView && Build.VERSION.SDK_INT >= 24 && source.holder.surface.isValid ->
                    PixelCopy.request(source, bitmap, { if (it == PixelCopy.SUCCESS) done(blurred(bitmap)) }, Handler(Looper.getMainLooper()))
            }
        } catch (_: IllegalArgumentException) {
            // The surface went away in between; the next try gets it.
        }
    }

    private fun blurred(bitmap: Bitmap): Bitmap {
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        blur(pixels, WIDTH, HEIGHT, 6)
        bitmap.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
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
