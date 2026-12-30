package com.andrerinas.openheadunit.lyrics

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws the scenes of [SceneView], each once, into pictures that then only have to be moved. Not for the main thread.
 * They are made out of the song's own picture and light. Everything is measured on a screen 600 high, and at least 900
 * wide, that is scaled to the real one.
 */
class SceneArt(private val how: LyricsAnimation, private val w: Int, private val h: Int, under: Int) {
    /** [base] fills the screen and may drift; [front] lies still on it. [part] is a drop, the leaves, or what fills the key word. */
    class Back(val base: Bitmap, val front: Bitmap?, val part: Bitmap?)

    /** A line, as large as the screen. [key] is the word that is filled with the song's picture, within [at]. */
    class Words(val picture: Bitmap, val key: Path? = null, val at: RectF = RectF())

    /** From the measures here to real px; the music buttons keep what is below [CONTENT]. */
    val scale = minOf(h / 600f, w / 900f, (h - under) / CONTENT).coerceAtLeast(0.1f)
    val wide = w / scale
    private val high = h / scale
    /** Puts the scene in the middle of a high screen. */
    val down = ((h - under) / scale - CONTENT).coerceAtLeast(0f) / 2

    private fun picture(opaque: Boolean, draw: Canvas.() -> Unit): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setHasAlpha(!opaque)
            Canvas(it).apply { scale(scale, scale); draw() }
        }

    private fun paint(color: Int = Color.WHITE) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).also { it.color = color }
    private fun fade(top: Float, bottom: Float, vararg colors: Int) = paint().apply { shader = LinearGradient(0f, top, 0f, bottom, colors, null, Shader.TileMode.CLAMP) }
    private fun blurred(color: Int, by: Float) = paint(color).apply { maskFilter = BlurMaskFilter(by, BlurMaskFilter.Blur.NORMAL) }
    private fun round(x: Float, y: Float, across: Float, tall: Float, vararg colors: Int, stops: FloatArray? = null) =
        paint().apply { shader = RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(across, tall); postTranslate(x, y) }) } }

    /** Colours stronger by [strong], and the light times [light]. */
    private fun toned(strong: Float, light: Float) = paint().apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(strong); postConcat(ColorMatrix().apply { setScale(light, light, light, 1f) }) })
    }

    /** [art] cut to fill [at]. */
    private fun Canvas.fill(art: Bitmap, at: RectF, round: Float = 0f, shade: Paint = paint()) {
        shade.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(filling(art, at)) }
        if (round > 0) drawRoundRect(at, round, round, shade) else drawRect(at, shade)
    }

    private fun Canvas.label(text: String, x: Float, y: Float, room: Float, px: Float, face: Typeface, color: Int, spread: Float = 0f, middle: Boolean = false): Float {
        val ink = TextPaint(paint(color)).apply { textSize = px; typeface = face; if (Build.VERSION.SDK_INT >= 21) letterSpacing = spread; setShadowLayer(px * 0.35f, 0f, 0f, 0x60000000) }
        val shown = TextUtils.ellipsize(text, ink, room, TextUtils.TruncateAt.END).toString()
        val width = ink.measureText(shown)
        drawText(shown, if (middle) x - width / 2 else x, y, ink)
        return width
    }

    /** [art] cut to this screen and blurred by about [by], as a small picture to be stretched. */
    private fun soft(art: Bitmap, by: Float, over: RectF = RectF(0f, 0f, wide, high)): Bitmap {
        val less = (by / 3.6f).coerceAtLeast(1f)
        val across = (over.width() / less).toInt().coerceAtLeast(8)
        val tall = (over.height() / less).toInt().coerceAtLeast(8)
        var from = art
        while (from.width > across * 3 && from.width > 32) from = Bitmap.createScaledBitmap(from, from.width / 2, (from.height / 2).coerceAtLeast(1), true)
        return Bitmap.createBitmap(across, tall, Bitmap.Config.ARGB_8888).also {
            Canvas(it).fill(from, RectF(0f, 0f, across.toFloat(), tall.toFloat()))
            val pixels = IntArray(across * tall)
            it.getPixels(pixels, 0, across, 0, 0, across, tall)
            BlurredPicture.blur(pixels, across, tall, 4)
            it.setPixels(pixels, 0, across, 0, 0, across, tall)
        }
    }

    /** [most], or less for a picture so bright that white words would be lost on it. */
    private fun light(art: Bitmap, most: Float, goal: Float) = minOf(most, goal / mean(art))

    private fun mean(art: Bitmap) = Bitmap.createScaledBitmap(art, 8, 8, true).let { small ->
        var sum = 0f
        for (x in 0 until 8) for (y in 0 until 8) sum += bright(small.getPixel(x, y))
        (sum / 64).coerceAtLeast(0.02f)
    }

    /** Every pixel through [with], which gets its place and colour. */
    private inline fun Bitmap.each(with: (Int, Int) -> Int): Bitmap {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in pixels.indices) pixels[i] = with(i, pixels[i])
        setPixels(pixels, 0, width, 0, 0, width, height)
        return this
    }

    /** The grain of a photo. It also hides the steps in soft light. */
    private fun Bitmap.grain(much: Int): Bitmap { val noise = Noise(9); return each { _, p -> val n = noise.upTo(much * 2 + 1) - much; rgb((p shr 16 and 255) + n, (p shr 8 and 255) + n, (p and 255) + n) } }

    fun back(art: Bitmap?, title: String, singer: String): Back {
        val cover = art ?: Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRect(0f, 0f, 64f, 64f, fade(0f, 64f, 0xFF55618A.toInt(), 0xFF9A6A86.toInt(), 0xFF2A2640.toInt()))
        }
        val both = listOf(title, singer).filter(String::isNotEmpty).joinToString("  \u2013  ")
        val all = RectF(0f, 0f, wide, high)
        fun Canvas.name(x: Float = 62f, y: Float = 72f, middle: Boolean = false) { label(both, x, down + y, wide * 0.7f, 19f, MEDIUM, 0xCCFFFFFF.toInt(), middle = middle) }
        fun Canvas.floor() = drawRect(all, fade(high * 0.68f, high, 0x00000000, 0xA0000000.toInt()))
        return when (how) {
            LyricsAnimation.POSTER -> Back(picture(true) {
                fill(soft(cover, 70f), all, shade = toned(1.1f, light(cover, 0.42f, 0.16f)))
                val left = maxOf(wide - high, 0f)
                val at = RectF(left, 0f, wide, high)
                saveLayer(at, null)
                fill(cover, at)
                drawRect(at, paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(left + 8, 0f, left + (wide - left) * 0.56f, 0f, intArrayOf(0x00000000, 0x30000000, 0xB0000000.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP) })
                restore()
            }.grain(3), picture(false) {
                drawRect(all, fade(high * 0.62f, high, 0x00000000, 0xC8000000.toInt()))
                name()
            }, null)
            LyricsAnimation.GLASS -> Back(picture(true) { glass(cover, all, both) }.grain(3), null, null)
            LyricsAnimation.AURORA -> Back(aurora(cover), picture(false) { floor(); name() }, null)
            LyricsAnimation.CINEMA -> Back(picture(true) {
                val film = RectF(0f, 40f, wide, FILM_END + down + 24)
                fill(cover, film, shade = toned(0.82f, 1f))
                fill(soft(cover, 26f, film), film, shade = toned(0.9f, 0.34f).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) })
                drawRect(film, paint(0x16FFB070))
            }.grain(9), picture(false) {
                val end = FILM_END + down
                drawRect(0f, 58f, wide, end, round(wide / 2, (58 + end) / 2, wide * 0.66f, (end - 58) * 0.86f, 0x00000000, 0x00000000, 0xA0000000.toInt(), stops = floatArrayOf(0f, 0.45f, 1f)))
                drawRect(0f, end - 190, wide, end, fade(end - 190, end, 0x00000000, 0xA8000000.toInt()))
                drawRect(0f, 0f, wide, 58f, paint(Color.BLACK))
                drawRect(0f, end, wide, high, paint(Color.BLACK))
                label(title.uppercase(), wide / 2, 35f, wide * 0.8f, 14f, Typeface.DEFAULT, 0x90FFFFFF.toInt(), 0.35f, middle = true)
            }, null)
            LyricsAnimation.SUNLIGHT -> Back(sunlight(cover), picture(false) { floor(); name(y = 84f) }, leaves())
            LyricsAnimation.FLOATING -> Back(picture(true) {
                fill(soft(cover, 44f), all, shade = toned(1.35f, light(cover, 1.7f, 0.21f)))
                drawRect(all, round(wide / 2, high * 0.42f, wide * 0.72f, high * 0.8f, 0x00000000, 0xB0000000.toInt()))
                floor()
                name(wide / 2, 60f, middle = true)
            }.grain(3), null, null)
            LyricsAnimation.RAIN -> Back(rain(cover, title, singer), null, drop(cover))
            else -> Back(picture(true) {
                val (low, top) = range(cover)
                // A picture that is bright all over gets darker, for the white words.
                val more = minOf(0.52f, 0.19f / ((mean(cover) - low) / (top - low)).coerceAtLeast(0.02f)) / (top - low)
                fill(cover, all, shade = paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                    setSaturation(0f); postConcat(ColorMatrix(floatArrayOf(more, 0f, 0f, 0f, 4 - low * more * 255, 0f, more, 0f, 0f, 4 - low * more * 255, 0f, 0f, more, 0f, 4 - low * more * 255, 0f, 0f, 0f, 1f, 0f))) }) })
                drawRect(all, round(wide * 0.4f, down + 250, wide * 0.55f, 300f, 0x74000000, 0x00000000))
                floor()
                name(y = 64f)
            }.grain(8), null, colours(cover))
        }
    }

    private fun Canvas.glass(art: Bitmap, all: RectF, both: String) {
        fill(soft(art, 16f), all, shade = toned(1.35f, light(art, 0.85f, 0.42f)))
        translate(0f, down)
        val pane = RectF(56f, 54f, wide - 56, 456f)
        drawRoundRect(RectF(pane.left, pane.top + 16, pane.right, pane.bottom + 16), 30f, 30f, blurred(0x70000000, 28f))
        val inside = soft(art, 40f)
        drawRoundRect(pane, 30f, 30f, toned(1.7f, light(art, 0.62f, 0.27f)).apply {
            shader = BitmapShader(inside, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(filling(inside, RectF(0f, -down, wide, high - down))) } })
        drawRoundRect(pane, 30f, 30f, fade(pane.top, pane.bottom, 0x22FFFFFF, 0x06FFFFFF))
        drawRoundRect(RectF(pane.left + 0.75f, pane.top + 0.75f, pane.right - 0.75f, pane.bottom - 0.75f), 29f, 29f, fade(pane.top, pane.bottom, 0xA0FFFFFF.toInt(), 0x18FFFFFF).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f })
        val at = RectF(84f, 82f, 430f, 428f)
        drawRoundRect(RectF(at.left, at.top + 10, at.right, at.bottom + 10), 16f, 16f, blurred(0x70000000, 18f))
        fill(art, at, 16f)
        label(both, 466f, 114f, wide - 466 - 90, 19f, MEDIUM, 0xCCFFFFFF.toInt())
    }

    /** Four of the picture's colours, flowing into each other. Small, as it is soft. */
    private fun aurora(art: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(art, 16, 16, true)
        val all = IntArray(256).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }.sortedByDescending { (maxOf(red(it), green(it), blue(it)) - minOf(red(it), green(it), blue(it))) * maxOf(red(it), green(it), blue(it)) }
        val some = listOf(0, 26, 82, 170).map { all[it] }
        val across = 160; val tall = 94
        val out = Bitmap.createBitmap(across, tall, Bitmap.Config.ARGB_8888)
        val spots = arrayOf(floatArrayOf(.12f, .2f, .5f, .3f), floatArrayOf(.85f, .12f, .48f, 1.7f), floatArrayOf(.62f, .75f, .5f, 2.9f), floatArrayOf(.2f, .95f, .45f, 4.1f))
        val pixels = IntArray(across * tall)
        for (y in 0 until tall) for (x in 0 until across) {
            val u = x / (across - 1f); val v = y / (tall - 1f)
            var r = red(all[128]) * 0.28f; var g = green(all[128]) * 0.28f; var b = blue(all[128]) * 0.28f
            spots.forEachIndexed { i, (sx, sy, size, turn) ->
                val dx = u - sx + 0.1f * sin(v * 4 + turn) + 0.03f * sin(v * 9 + turn * 2)
                val dy = (v - sy + 0.12f * sin(u * 4.5f + turn * 1.3f)) * 0.62f
                val part = exp(-(dx * dx + dy * dy) / (2 * (size * 0.42f) * (size * 0.42f))) * 0.85f
                r += (red(some[i]) * 1.25f - r) * part; g += (green(some[i]) * 1.25f - g) * part; b += (blue(some[i]) * 1.25f - b) * part
            }
            pixels[y * across + x] = rgb(r.toInt(), g.toInt(), b.toInt())
        }
        out.setPixels(pixels, 0, across, 0, 0, across, tall)
        val made = Bitmap.createBitmap(across, tall, Bitmap.Config.ARGB_8888)
        Canvas(made).drawBitmap(out, 0f, 0f, toned(1.2f, light(out, 0.85f, 0.3f)))
        made.setHasAlpha(false)
        return made
    }

    // Sunlight

    /** The evening sun through a window onto a wall, where the picture hangs. */
    private fun sunlight(art: Bitmap): Bitmap {
        val tone = Bitmap.createScaledBitmap(art, 1, 1, true).getPixel(0, 0)
        val top = maxOf(red(tone), green(tone), blue(tone), 1).toFloat()
        val at = RectF((wide - 360) * scale, (down + 84) * scale, (wide - 68) * scale, (down + 376) * scale)
        val sun = kept(Sun::class.java) { Sun(w, h, scale, wide, down) }
        return picture(true) {
            drawColor(rgb((255 * (red(tone) / top * 0.35f + 0.52f)).toInt(), (255 * (green(tone) / top * 0.35f + 0.48f)).toInt(), (255 * (blue(tone) / top * 0.35f + 0.44f)).toInt()))
            translate(0f, down)
            val hung = RectF(wide - 360, 84f, wide - 68, 376f)
            drawRect(RectF(hung.left - 9, hung.top + 10, hung.right - 5, hung.bottom + 12), blurred(0x90000000.toInt(), 12f))
            fill(art, hung)
        }.each { i, p ->
            val x = i % w; val y = i / w
            val onArt = x >= at.left && x < at.right && y >= at.top && y < at.bottom
            val lit = (sun.lit[i].toInt() and 255) / 255f
            val plaster = if (onArt) 1f else 1 + sun.wall[i] / 400f
            val shade = 1 - 0.35f * x / w
            val more = if (onArt) 0.09f else 0f
            rgb((red(p) * plaster * (0.105f * shade + lit * 0.80f + more)).toInt(), (green(p) * plaster * (0.115f * shade + lit * 0.60f + more)).toInt(), (blue(p) * plaster * (0.15f * shade + lit * 0.39f + more)).toInt())
        }.grain(4)
    }

    /** Where the sun reaches, and the roughness of the wall: the same for every song. */
    private class Sun(w: Int, h: Int, scale: Float, wide: Float, down: Float) {
        val lit = ByteArray(w * h)
        val wall = ByteArray(w * h)
        init {
            val mask = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888)
            val by = scale / 2
            Canvas(mask).apply {
                scale(by, by)
                translate(wide - 1024, down)
                val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                fun x(u: Float, v: Float) = 330 + u * 640 - v * 150
                fun y(u: Float, v: Float) = -60 + v * 560 + u * 110
                for (i in 0..2) for (j in 0..2) {
                    val a = i / 3f + 0.012f; val b = (i + 1) / 3f - 0.012f; val c = j / 3f + 0.014f; val d = (j + 1) / 3f - 0.014f
                    drawPath(Path().apply { moveTo(x(a, c), y(a, c)); lineTo(x(b, c), y(b, c)); lineTo(x(b, d), y(b, d)); lineTo(x(a, d), y(a, d)); close() }, white)
                }
            }
            val half = Field(w / 2, h / 2)
            val pixels = IntArray(half.w * half.h).also { mask.getPixels(it, 0, half.w, 0, 0, half.w, half.h) }
            for (i in pixels.indices) half.v[i] = (pixels[i] ushr 24) / 255f
            val near = half.copy().apply { blur((4f * by * 2).toInt().coerceAtLeast(1)) }
            val wideGlow = half.apply { blur((40 * by).toInt().coerceAtLeast(1)) }
            for (i in near.v.indices) near.v[i] = (near.v[i] * 0.90f + wideGlow.v[i] * 0.14f).coerceAtMost(1f)
            val noise = Noise(8)
            val rough = Field(w, h).apply { for (i in v.indices) v[i] = noise.upTo(1000) / 1000f - 0.5f; blur(1) }
            val lumps = Field(w, h).apply { for (i in v.indices) v[i] = noise.upTo(1000) / 1000f - 0.5f; blur(4) }
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                lit[i] = (near.at(x / 2f, y / 2f) * 255).toInt().toByte()
                val before = (y - 1).coerceAtLeast(0) * w + (x - 1).coerceAtLeast(0)
                // Lit from one side, so its bumps show.
                wall[i] = ((rough.v[i] - rough.v[before]) * 90 + (lumps.v[i] - lumps.v[before]) * 900).coerceIn(-50f, 50f).toInt().toByte()
            }
        }
    }

    /** The shadow of twigs before the window, larger than what is seen of it so that it can sway. */
    private fun leaves(): Bitmap {
        val by = scale / 2
        val across = (LEAVES_WIDE * by).toInt().coerceAtLeast(2); val tall = (LEAVES_HIGH * by).toInt().coerceAtLeast(2)
        val drawn = Bitmap.createBitmap(across, tall, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(8)
        Canvas(drawn).apply {
            scale(by, by)
            translate(-(1024 - LEAVES_WIDE + 60), 60f)
            for ((bx, y0, turn, long) in listOf(floatArrayOf(1010f, -20f, 2.35f, 560f), floatArrayOf(1040f, 150f, 2.75f, 470f), floatArrayOf(900f, -40f, 2.0f, 430f), floatArrayOf(1060f, 330f, 2.95f, 380f))) {
                var x = bx; var y = y0; var way = turn
                val count = (long / 22).toInt()
                for (i in 0 until count) {
                    x += 22 * kotlin.math.cos(way); y += 22 * sin(way); way += 0.022f
                    for (side in intArrayOf(-1, 1)) {
                        val size = 62 * (1 - 0.55f * i / count) * (0.8f + 0.4f * random.nextFloat())
                        save()
                        translate(x, y)
                        rotate(Math.toDegrees((way + side * (0.75f + 0.25f * random.nextFloat())).toDouble()).toFloat())
                        drawPath(Path().apply { quadTo(size * 0.45f, size * 0.24f, size, 0f); quadTo(size * 0.45f, -size * 0.24f, 0f, 0f) }, paint(Color.BLACK))
                        restore()
                    }
                }
            }
        }
        val near = Field(across, tall)
        val pixels = IntArray(across * tall).also { drawn.getPixels(it, 0, across, 0, 0, across, tall) }
        for (i in pixels.indices) near.v[i] = (pixels[i] ushr 24) / 255f
        val far = near.copy().apply { blur((11 * by).toInt().coerceAtLeast(1)) }
        near.blur((4.6f * by).toInt().coerceAtLeast(1))
        // Softer the further it falls.
        for (i in pixels.indices) { val t = (i % across / (across * 0.8f)).coerceAtMost(1f); pixels[i] = (((far.v[i] * (1 - t) + near.v[i] * t) * 175).toInt().coerceIn(0, 175) shl 24) or 0x0A0C14 }
        return Bitmap.createBitmap(pixels, across, tall, Bitmap.Config.ARGB_8888)
    }

    // Floating

    /** Another line of the song, far off and out of focus. At half the size it is shown in. */
    fun far(text: String, spot: Far): Bitmap {
        val ink = TextPaint(paint()).apply { typeface = Typeface.DEFAULT_BOLD; textSize = spot.px * scale / 2; maskFilter = BlurMaskFilter((spot.blur * scale / 2).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL) }
        val edge = spot.blur * scale + 2
        return Bitmap.createBitmap((ink.measureText(text) + edge * 2).toInt().coerceIn(2, w), (ink.textSize * 1.4f + edge * 2).toInt().coerceAtLeast(2), Bitmap.Config.ARGB_8888)
            .also { Canvas(it).drawText(text, edge, edge + ink.textSize * 1.05f, ink) }
    }

    /** Where a line floats: its middle, size, turn, blur and strength. */
    class Far(val x: Float, val y: Float, val px: Float, val turn: Float, val blur: Float, val alpha: Float, val speed: Float)

    // Rain

    private fun rain(art: Bitmap, title: String, singer: String): Bitmap {
        val glass = kept(Glass::class.java) { Glass(w, h, scale, down) }
        val all = RectF(0f, 0f, wide, high)
        val light = light(art, 1f, 0.42f)
        val near = IntArray(w * h).also { picture(true) { fill(soft(art, 5f), all, shade = toned(1.1f, light)) }.getPixels(it, 0, w, 0, 0, w, h) }
        return picture(true) { fill(soft(art, 20f), all, shade = toned(1.05f, light)) }.each { i, p ->
            // Outside it is brighter above, which a drop shows below.
            val up = 1.3f - 0.75f * (i / w) / h
            val far = up * 0.80f
            val cover = glass.cover[i].toInt() and 255
            val dim = 1 - 0.3f * (glass.shade[i].toInt() and 255) / 255f
            var r = red(p) * far * dim + 8; var g = green(p) * far * dim + 8; var b = blue(p) * far * dim + 8
            if (cover > 0) {
                val from = glass.from[i]
                val q = near[from]
                val gain = (glass.gain[i].toInt() and 255) / 100f * (1.6f - 1.25f * (from / w) / h)
                val shine = glass.shine[i].toInt() and 255
                val part = cover / 255f
                r += (red(q) * gain + shine - r) * part; g += (green(q) * gain + shine - g) * part; b += (blue(q) * gain + shine - b) * part
            }
            rgb(r.toInt(), g.toInt(), b.toInt())
        }.also {
            Canvas(it).apply {
                scale(scale, scale)
                drawRect(all, round(390f, down + 240, 620f, 270f, 0x78000000, 0x4A000000, 0x00000000))
                drawRect(all, fade(high * 0.68f, high, 0x00000000, 0xA0000000.toInt()))
                translate(0f, down)
                val at = RectF(60f, 52f, 124f, 116f)
                drawRoundRect(RectF(60f, 58f, 124f, 122f), 6f, 6f, blurred(0x90000000.toInt(), 10f))
                fill(art, at, 6f)
                label(title, 142f, if (singer.isEmpty()) 91f else 79f, wide * 0.6f, 20f, MEDIUM, 0xF2FFFFFF.toInt())
                label(singer, 142f, 105f, wide * 0.6f, 18f, Typeface.DEFAULT, 0xB8FFFFFF.toInt())
            }
        }.grain(3)
    }

    /**
     * The drops on the glass, the same for every song: for each pixel in one, where the light in it comes [from], as a
     * drop is a small lens that shows what is behind it upside down.
     */
    private class Glass(val w: Int, val h: Int, scale: Float, down: Float) {
        val from = IntArray(w * h)
        val gain = ByteArray(w * h)
        val shine = ByteArray(w * h)
        val cover = ByteArray(w * h)
        val shade = ByteArray(w * h)
        init {
            val water = Water(w, h)
            val random = java.util.Random(12)
            fun some(count: Int, low: Float, most: Float, power: Double) = repeat(count) {
                water.drop(random.nextFloat() * w, random.nextFloat() * h, (low + (most - low) * Math.pow(random.nextDouble(), power).toFloat()) * scale, 1 + random.nextFloat() * 0.35f, random)
            }
            val much = w * h / (scale * scale) / (1024 * 600)
            some((4200 * much).toInt(), 0.7f, 1.6f, 1.5)
            some((900 * much).toInt(), 1.6f, 4.5f, 2.0)
            // Some have run down, and taken the small ones on their way with them.
            val runs = listOf(floatArrayOf(150f, 470f, 11f), floatArrayOf(372f, 300f, 9f), floatArrayOf(548f, 520f, 12f), floatArrayOf(705f, 205f, 10f), floatArrayOf(872f, 430f, 12f), floatArrayOf(960f, 120f, 9f))
            fun bend(x: Float, y: Float) = x + 5 * sin(y / 47 + x) + 3 * sin(y / 19 + x * 2)
            for ((x, y, size) in runs) for (row in 0 until ((y + down) * scale).toInt().coerceAtMost(h)) {
                val v = row / scale - down
                val middle = bend(x, v) * scale; val half = size * 0.8f * scale * ((v - y + 300) / 60).coerceIn(0f, 1f)
                for (column in (middle - half).toInt().coerceIn(0, w)until (middle + half).toInt().coerceIn(0, w)) water.v[row * w + column] = 0f
            }
            some((95 * much).toInt(), 4.5f, 12.5f, 2.0)
            for ((x, y, size) in runs) {
                water.drop(bend(x, y) * scale, (y + down) * scale, size * scale, 1.55f, random)
                var v = y - size * 2
                while (v > y - 250) { water.drop(bend(x, v) * scale, (v + down) * scale, (1.2f + random.nextFloat() * 2.2f) * scale, 1.3f, random); v -= 9 + random.nextFloat() * 26 }
            }
            water.lens(scale) { i, x, y, amount, light, glint ->
                from[i] = y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)
                gain[i] = (light * 100).toInt().coerceIn(0, 255).toByte()
                shine[i] = (glint * 255).toInt().coerceIn(0, 255).toByte()
                cover[i] = (amount * 255).toInt().toByte()
            }
            val below = Field(w, h)
            val lower = (3 * scale).toInt()
            for (i in 0 until w * (h - lower)) below.v[i + w * lower] = (cover[i].toInt() and 255) / 255f
            below.blur((2 * scale).toInt().coerceAtLeast(1))
            for (i in below.v.indices) shade[i] = (below.v[i] * 255).toInt().coerceIn(0, 255).toByte()
        }
    }

    /** How high the water stands on each pixel. */
    private class Water(w: Int, h: Int) : Field(w, h) {
        fun drop(x: Float, y: Float, size: Float, long: Float, random: java.util.Random) {
            val large = size > 5
            val turn = FloatArray(3) { random.nextFloat() * 6.3f }
            val odd = if (large) 0.08f else 0.05f
            val x0 = (x - size * 1.5f).toInt().coerceAtLeast(0); val x1 = (x + size * 1.5f + 1).toInt().coerceAtMost(w - 1)
            val y0 = (y - size * long * 1.5f).toInt().coerceAtLeast(0); val y1 = (y + size * long * 1.5f + 1).toInt().coerceAtMost(h - 1)
            for (row in y0..y1) for (column in x0..x1) {
                val dx = column - x; val dy = row - y
                var across = size
                if (size > 2) { val way = kotlin.math.atan2(dy, dx); across *= 1 + odd * sin(2 * way + turn[0]) + odd * 0.8f * sin(3 * way + turn[1]) + odd * 0.45f * sin(5 * way + turn[2]) }
                // Narrower above, heavier below.
                val slim = if (large) 1 + 0.13f * (-dy / (size * long)).coerceIn(-1f, 1f) else 1f
                val a = dx * slim / across; val b = dy / (across * long)
                val inside = 1 - a * a - b * b
                if (inside <= 0) continue
                val i = row * w + column
                val high = size * 0.65f * Math.pow(inside.toDouble(), 0.62).toFloat()
                if (high > v[i]) v[i] = high
            }
        }

        /** Tells for every wet pixel where its light comes from, how much there is of it, and how it glints. */
        inline fun lens(scale: Float, tell: (Int, Int, Int, Float, Float, Float) -> Unit) {
            val far = 210 * scale
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val high = (v[i] * 4 + v[i - 1] + v[i + 1] + v[i - w] + v[i + w]) / 8
                if (high <= 0.02f) continue
                val gx = (v[i + 1] - v[i - 1]) / 2; val gy = (v[i + w] - v[i - w]) / 2
                val nz = 1 / sqrt(1 + gx * gx + gy * gy)
                val nx = -gx * nz; val ny = -gy * nz
                val top = (-ny * 1.25f).coerceIn(0f, 1f)
                val light = (1 - 0.62f * top * sqrt(sqrt(top)) - 0.35f * nx * nx).coerceAtLeast(0f) * 1.2f
                var glint = (nx * -0.38f + ny * -0.62f + nz * 0.69f).coerceIn(0f, 1f)
                repeat(6) { glint *= glint }
                tell(i, (x - nx * far).toInt(), (y - ny * far * 1.25f).toInt(), (high / (0.55f * scale)).coerceAtMost(1f), light, glint * 0.5f + (ny - 0.55f).coerceAtLeast(0f) * 0.45f)
            }
        }
    }

    /** One that runs down, with its trail above it. */
    private fun drop(art: Bitmap): Bitmap {
        val across = (DROP_WIDE * scale).toInt().coerceAtLeast(4); val tall = (DROP_HIGH * scale).toInt().coerceAtLeast(4)
        val near = soft(art, 9f)
        val light = light(art, 1f, 0.42f)
        val water = Water(across, tall)
        val random = java.util.Random(3)
        water.drop(across / 2f, tall - 19 * scale, 9.5f * scale, 1.45f, random)
        for ((x, y, size) in listOf(floatArrayOf(1f, 78f, 2.2f), floatArrayOf(-1f, 58f, 1.6f), floatArrayOf(1.5f, 34f, 1.9f), floatArrayOf(0f, 14f, 1.3f))) water.drop(across / 2f + x * scale, y * scale, size * scale, 1.3f, random)
        val pixels = IntArray(across * tall)
        water.lens(scale) { i, x, y, amount, gain, glint ->
            // As if it hung in the middle of the screen.
            val u = ((x - across / 2f) / w + 0.5f).coerceIn(0f, 0.999f); val v = ((y - tall) / h.toFloat() + 0.5f).coerceIn(0f, 0.999f)
            val p = near.getPixel((u * near.width).toInt(), (v * near.height).toInt())
            val much = gain * light * (1.6f - 1.25f * v)
            val shine = glint * 255
            pixels[i] = Color.argb((amount * 255).toInt(), (red(p) * much + shine).toInt().coerceIn(0, 255), (green(p) * much + shine).toInt().coerceIn(0, 255), (blue(p) * much + shine).toInt().coerceIn(0, 255))
        }
        return Bitmap.createBitmap(pixels, across, tall, Bitmap.Config.ARGB_8888)
    }

    // Big words

    /** The picture in its own colours, only lighter where a letter would be lost on the dark. */
    private fun colours(art: Bitmap): Bitmap {
        val main = accent(art)
        val size = minOf(512, maxOf(art.width, 64))
        val soft = Bitmap.createScaledBitmap(art, size, (size * art.height / art.width).coerceAtLeast(1), true).copy(Bitmap.Config.ARGB_8888, true)
        val made = Bitmap.createBitmap(soft.width, soft.height, Bitmap.Config.ARGB_8888)
        Canvas(made).drawBitmap(soft, 0f, 0f, toned(1.25f, 1.08f))
        return made.each { _, p ->
            val lack = ((LEAST - bright(p)) / LEAST).coerceIn(0f, 1f)
            // The colour that is there is raised first; what has none gets the picture's main one.
            val top = maxOf(red(p), green(p), blue(p), 1)
            val own = ((top - minOf(red(p), green(p), blue(p))) / top.toFloat() * (top / 90f)).coerceIn(0f, 1f)
            fun mix(it: Int, main: Int) = (it + ((it * 235f / top) * own + main * 0.86f * (1 - own) - it) * lack * 0.85f).toInt()
            rgb(mix(red(p), red(main)), mix(green(p), green(main)), mix(blue(p), blue(main)))
        }
    }

    private class Ink(val text: String, val face: Typeface) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 200f }
        val box = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        // For a size of one.
        val across = (box.width() / 200f).coerceAtLeast(0.05f)
        val tall = (box.height() / 200f).coerceAtLeast(0.05f)
        /** The text with its ink at [x] and [y]. */
        fun path(size: Float, x: Float, y: Float) = Path().also { paint.textSize = size; paint.getTextPath(text, 0, text.length, x - box.left * size / 200, y - box.top * size / 200, it) }
    }

    /** One huge word with the others set close around it, large and small. */
    private fun magazine(line: String, after: String, by: Float): Words {
        val said = BigWords.split(line)
        val thin = if (said.asian) LIGHT else ITALIC
        val heavy = if (said.asian) Typeface.DEFAULT_BOLD else POSTER
        val key = Ink(said.key, heavy)
        val first = said.before.takeIf(String::isNotEmpty)?.let { Ink(it, thin) }
        val beside = said.beside.mapIndexed { i, it -> Ink(it, if (i == 0) thin else heavy) }
        val last = said.after.takeIf(String::isNotEmpty)?.let { Ink(it, thin) }
        val room = wide - 60 - 56
        // The key word gives way until all of it fits.
        var most = 1f
        val small = 50 * by
        var keySize: Float; var keyWide: Float; var keyHigh: Float; var sideWide = 0f; var firstSize = 0f; var lastSize = 0f; var total: Float
        while (true) {
            keySize = minOf(176 * by * most / key.tall, (if (beside.isEmpty()) room else 560f) * most / key.across)
            keyWide = keySize * key.across; keyHigh = keySize * key.tall
            val gap = keyHigh * 0.13f
            // One row beside it must not outdo it.
            if (beside.isNotEmpty()) sideWide = minOf(room - keyWide - 26, 320f * by, (if (beside.size == 1) keyHigh * 0.55f else keyHigh - gap) / beside.sumOf { (it.tall / it.across).toDouble() }.toFloat())
            firstSize = first?.let { minOf(small, room / it.across) } ?: 0f
            lastSize = last?.let { minOf(small, room / it.across) } ?: 0f
            total = keyHigh + (first?.let { it.tall * firstSize + 20 } ?: 0f) + (last?.let { it.tall * lastSize + 22 } ?: 0f)
            val least = beside.minOfOrNull { sideWide / it.across } ?: 99f
            if (total <= 312 && least >= 30 || most < 0.35f) break
            most *= 0.94f
        }
        val top = 96 + (312 - total).coerceAtLeast(0f) * 0.35f
        val keyAt = RectF()
        var keyPath: Path? = null
        val drawn = picture(false) {
            translate(0f, down)
            val white = paint(0xFFFAF7F2.toInt()).apply { setShadowLayer(12f, 0f, 1f, 0x80000000.toInt()) }
            var y = top
            if (first != null) { drawPath(first.path(firstSize, 60f, y), white); y += first.tall * firstSize + 20 }
            keyAt.set(60f, y, 60 + keyWide, y + keyHigh)
            // Its shadow lies here; the word itself is filled by the view.
            drawPath(key.path(keySize, 60f, y), blurred(0x90000000.toInt(), 14f))
            keyPath = key.path(keySize, 60f, y)
            val left = 60 + keyWide + 26
            val highs = beside.map { sideWide / it.across * it.tall }
            val gap = if (beside.size > 1) (keyHigh - highs.sum()) / (beside.size - 1) else 0f
            var side = if (beside.size > 1) y else y + keyHigh - (highs.firstOrNull() ?: 0f)
            beside.forEachIndexed { i, it -> drawPath(it.path(sideWide / it.across, left, side), white); side += highs[i] + gap }
            y += keyHigh + 22
            val end = if (beside.isEmpty()) 60 + keyWide else left + sideWide
            if (last != null) drawPath(last.path(lastSize, maxOf(60f, end - last.across * lastSize), y), white)
            next(after, 62f, 450f, wide * 0.8f, 24f, Typeface.DEFAULT, 0x9EFFFFFF.toInt())
        }
        val real = Matrix().apply { setScale(scale, scale); preTranslate(0f, down) }
        keyPath?.transform(real)
        real.mapRect(keyAt)
        return Words(drawn, keyPath, keyAt)
    }

    // Words

    private class Block(val layout: StaticLayout, val ink: TextPaint)

    /** [text] as large as [most], or less where it would not fit [room] by [tall]. */
    private fun block(text: String, most: Float, room: Float, tall: Float, face: Typeface, color: Int, middle: Boolean, spacing: Float = 1f): Block {
        val ink = TextPaint(paint(color)).apply { typeface = face }
        val wall = room.toInt().coerceAtLeast(1)
        var px = most
        while (true) {
            ink.textSize = px
            val shown = BigWords.rows(text, room, ink::measureText)
            @Suppress("DEPRECATION")
            val layout = StaticLayout(shown, ink, wall, if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL, spacing, 0f, false)
            val fits = layout.height <= tall && shown.split(' ', '\n').all { it.any { c -> c.code >= 0x2E80 } || ink.measureText(it) <= room }
            if (fits || px < 18f) return Block(layout, ink)
            px *= 0.93f
        }
    }

    private fun Canvas.put(block: Block, x: Float, y: Float) {
        block.ink.setShadowLayer(block.ink.textSize * 0.22f, 0f, 1f, 0x8C000000.toInt())
        save(); translate(x, y); block.layout.draw(this); restore()
    }

    private fun Canvas.next(text: String, x: Float, y: Float, room: Float, px: Float, face: Typeface, color: Int, middle: Boolean = false) {
        if (text.isNotEmpty()) label(text, x, y, room, px, face, color, middle = middle)
    }

    /** A line with the one after it, on nothing, as large as the screen. */
    fun words(line: String, after: String, size: LyricsSize): Words {
        val by = when (size) { LyricsSize.NORMAL -> 0.85f; LyricsSize.LARGE -> 1f; LyricsSize.EXTRA_LARGE -> 1.18f }
        if (how == LyricsAnimation.BIG_WORDS && line.isNotBlank()) return magazine(line, after, minOf(by, 1.1f))
        return Words(picture(false) {
            translate(0f, down)
            /** The line at the left, with the next one under it. */
            fun left(most: Float, room: Float, tall: Float, top: Float, face: Typeface, nextPx: Float, nextFace: Typeface, nextColor: Int, x: Float = 58f, spacing: Float = 1f) {
                val block = block(line, most * by, room, tall, face, Color.WHITE, false, spacing)
                val y = top + (tall - block.layout.height) * 0.38f
                put(block, x, y)
                next(after, x + 2, minOf(y + block.layout.height + nextPx * 1.75f, 456f), room, nextPx, nextFace, nextColor)
            }
            when (how) {
                LyricsAnimation.POSTER -> left(86f, wide * 0.6f, 290f, 96f, POSTER, 25f, Typeface.DEFAULT, 0x99FFFFFF.toInt(), spacing = 0.93f)
                LyricsAnimation.GLASS -> {
                    val block = block(line, 58 * by, wide - 464 - 88, 240f, Typeface.DEFAULT_BOLD, Color.WHITE, false)
                    put(block, 464f, 134 + (240 - block.layout.height) / 2f)
                    next(after, 466f, 420f, wide - 464 - 88, 23f, Typeface.DEFAULT, 0xA6FFFFFF.toInt())
                }
                LyricsAnimation.AURORA -> left(88f, wide - 130, 290f, 100f, Typeface.DEFAULT_BOLD, 38f, Typeface.DEFAULT_BOLD, 0x78FFFFFF)
                LyricsAnimation.CINEMA -> {
                    val block = block(line, 46 * by, wide - 150, 170f, MEDIUM, 0xFFFFF8E8.toInt(), true)
                    put(block, 75f, FILM_END - 14 - block.layout.height)
                    next(after, wide / 2, FILM_END + 30, wide - 200, 20f, Typeface.DEFAULT, 0x80FFFFFF.toInt(), middle = true)
                }
                LyricsAnimation.SUNLIGHT -> left(60f, wide - 360 - 58 - 40, 280f, 108f, Typeface.SERIF, 24f, Typeface.SERIF, 0xA6FFF6E8.toInt())
                LyricsAnimation.RAIN -> left(80f, wide * 0.76f, 270f, 130f, MEDIUM, 28f, Typeface.DEFAULT, 0xA6FFFFFF.toInt())
                else -> {
                    val block = block(line, 78 * by, wide * 0.84f, 270f, Typeface.DEFAULT_BOLD, Color.WHITE, true)
                    put(block, wide * 0.08f, 222f - block.layout.height / 2)
                    next(after, wide / 2, 430f, wide * 0.8f, 26f, MEDIUM, 0xA6FFFFFF.toInt(), middle = true)
                }
            }
        })
    }

    /** What does not depend on the song is kept while there is memory for it. */
    private fun <T : Any> kept(type: Class<T>, make: () -> T): T {
        val place = listOf(type, w, h, down)
        synchronized(stock) {
            stock[type]?.takeIf { it.first == place }?.second?.get()?.let { return type.cast(it)!! }
            return make().also { stock[type] = place to java.lang.ref.SoftReference<Any>(it) }
        }
    }

    /** Numbers for each pixel. */
    private open class Field(val w: Int, val h: Int) {
        val v = FloatArray(w * h)
        fun copy() = Field(w, h).also { v.copyInto(it.v) }
        fun at(x: Float, y: Float): Float {
            val x0 = x.toInt().coerceIn(0, w - 1); val y0 = y.toInt().coerceIn(0, h - 1); val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
            val a = (x - x0).coerceIn(0f, 1f); val b = (y - y0).coerceIn(0f, 1f)
            return (v[y0 * w + x0] * (1 - a) + v[y0 * w + x1] * a) * (1 - b) + (v[y1 * w + x0] * (1 - a) + v[y1 * w + x1] * a) * b
        }

        /** Two box blurs each way, at the same cost for any [radius]. */
        fun blur(radius: Int) = repeat(2) {
            for (y in 0 until h) line(y * w, 1, w, radius)
            for (x in 0 until w) line(x, w, h, radius)
        }

        private var kept = FloatArray(maxOf(w, h))
        private fun line(start: Int, step: Int, count: Int, radius: Int) {
            for (i in 0 until count) kept[i] = v[start + i * step]
            var sum = 0f
            for (d in -radius..radius) sum += kept[d.coerceIn(0, count - 1)]
            for (i in 0 until count) {
                v[start + i * step] = sum / (radius * 2 + 1)
                sum += kept[minOf(i + radius + 1, count - 1)] - kept[maxOf(i - radius, 0)]
            }
        }
    }

    /** Faster than Random, which has to be safe for several threads. */
    private class Noise(private var state: Int) {
        fun upTo(limit: Int): Int { state = state xor (state shl 13); state = state xor (state ushr 17); state = state xor (state shl 5); return (state ushr 8) % limit }
    }

    companion object {
        /** How much of the height the scenes use; the music buttons are below. */
        const val CONTENT = 470f
        const val DROP_WIDE = 32f
        const val DROP_HIGH = 124f
        const val LEAVES_WIDE = 660f
        const val LEAVES_HIGH = 620f
        val FAR = listOf(Far(265f, 118f, 46f, 5f, 3.2f, 0.36f, 1f), Far(815f, 346f, 48f, -4f, 2.8f, 0.40f, -0.8f), Far(170f, 372f, 84f, -7f, 8f, 0.24f, 1.7f), Far(860f, 140f, 104f, 7f, 10f, 0.22f, -2f))
        private const val FILM_END = 430f
        private const val LEAST = 0.5f
        private val stock = HashMap<Class<*>, Pair<Any, java.lang.ref.SoftReference<Any>>>()
        private val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        private val POSTER: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        private val ITALIC: Typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)

        private fun red(p: Int) = p shr 16 and 255
        private fun green(p: Int) = p shr 8 and 255
        private fun blue(p: Int) = p and 255
        private fun bright(p: Int) = (red(p) * 0.3f + green(p) * 0.59f + blue(p) * 0.11f) / 255
        private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

        /** Makes [art] fill [at]. */
        fun filling(art: Bitmap, at: RectF) = Matrix().apply {
            val by = maxOf(at.width() / art.width, at.height() / art.height)
            setScale(by, by)
            postTranslate(at.centerX() - art.width * by / 2, at.centerY() - art.height * by / 2)
        }

        /** How dark and how light a picture gets, apart from the odd spot. */
        private fun range(art: Bitmap): Pair<Float, Float> {
            val small = Bitmap.createScaledBitmap(art, 24, 24, true)
            val all = IntArray(576).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) }.map(::bright).sorted()
            return all[6].coerceAtMost(0.6f) to maxOf(all[569], all[6].coerceAtMost(0.6f) + 0.25f)
        }

        /** The strongest colour of a picture, light enough to read on black. */
        internal fun accent(art: Bitmap): Int {
            val small = Bitmap.createScaledBitmap(art, 12, 12, true)
            val hsv = FloatArray(3)
            var best = floatArrayOf(40f, 0.3f, 1f)
            var most = 0.15f
            for (x in 0 until 12) for (y in 0 until 12) {
                Color.colorToHSV(small.getPixel(x, y), hsv)
                if (hsv[1] * hsv[2] * hsv[2] > most) { most = hsv[1] * hsv[2] * hsv[2]; best = hsv.clone() }
            }
            return Color.HSVToColor(floatArrayOf(best[0], best[1].coerceAtMost(0.5f), 1f))
        }
    }
}
