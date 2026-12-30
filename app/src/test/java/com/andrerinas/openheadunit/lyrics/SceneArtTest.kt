package com.andrerinas.openheadunit.lyrics

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class SceneArtTest {
    private val scenes = LyricsAnimation.values().filter { it.scene }
    private fun Bitmap.drawn(from: Int, to: Int): Int {
        val pixels = IntArray(width * (to - from)).also { getPixels(it, 0, width, 0, from, width, to - from) }
        return pixels.count { it ushr 24 > 40 }
    }

    @Test fun `there are eight scenes, none of them on the card`() {
        assertEquals(8, scenes.size)
        assertEquals(listOf("Slide", "Karaoke", "Karaoke zoom", "Off"), LyricsAnimation.values().mapNotNull { it.onCard })
    }

    @Test fun `the words stay clear of the music buttons, however long they are`() {
        val lines = listOf("", SongStage.NOTE, "Hello", "Incomprehensibilities", "\u6211\u4eec\u4e00\u8d77\u770b\u7740\u7a97\u5916\u7684\u96e8\u6162\u6162\u843d\u4e0b\u6765", "a long line that goes on and on ".repeat(5).trim())
        for (how in scenes) for ((w, h, under) in listOf(Triple(1024, 600, 110), Triple(600, 1024, 150))) {
            val art = SceneArt(how, w, h, under)
            for (line in lines) {
                val made = art.words(line, "after", LyricsSize.EXTRA_LARGE)
                val words = made.picture
                if (made.key != null) assertTrue("$how $w $line ${made.at}", made.at.left >= 0 && made.at.right <= w && made.at.top >= 0 && made.at.bottom <= h - under)
                assertEquals(w to h, words.width to words.height)
                if (line.isNotEmpty()) assertTrue("$how $line", words.drawn(0, h - under) > 50)
                assertTrue("$how $w $line ${words.drawn(h - under + 6, h)}", words.drawn(h - under + 6, h) < 40)
            }
        }
    }

    @Test fun `a background fills the screen, also without a picture or a name`() {
        val picture = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2060A0.toInt()) }
        for (how in scenes) for (art in listOf(picture, null)) {
            val back = SceneArt(how, 512, 300, 60).back(art, if (art == null) "" else "Song", "")
            // This one is soft, and stretched.
            if (how != LyricsAnimation.AURORA) assertEquals(512 to 300, back.base.width to back.base.height)
            assertFalse(back.base.hasAlpha())
            assertEquals("$how", how in listOf(LyricsAnimation.SUNLIGHT, LyricsAnimation.RAIN, LyricsAnimation.BIG_WORDS), back.part != null)
        }
    }

    @Test fun `what fills the key word can be read on black, whatever the picture`() {
        for (color in listOf(Color.BLACK, 0xFF101018.toInt(), 0xFF000060.toInt(), 0xFF400000.toInt(), Color.WHITE)) {
            val fill = SceneArt(LyricsAnimation.BIG_WORDS, 512, 300, 60).back(Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }, "", "").part!!
            val it = fill.getPixel(40, 40)
            assertTrue(Integer.toHexString(color) + " " + Integer.toHexString(it), maxOf(Color.red(it), Color.green(it), Color.blue(it)) > 150)
        }
    }

    @Test fun `no word of a line is lost around the big one`() {
        for (line in listOf("And the rain keeps falling on the town", "Hello", "oh oh oh", "\u266A", "I", "a long line that goes on and on, ".repeat(4).trim(), "\u6211\u4eec\u4e00\u8d77\u770b\u7740\u7a97\u5916\u7684\u96e8", "\u96e8")) {
            val it = BigWords.split(line)
            fun bare(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
            assertEquals(line, bare(line), bare(it.before + it.key + it.beside.joinToString("") + it.after))
            assertTrue(line, it.key.isNotEmpty() && it.beside.size <= 2)
        }
        assertTrue(BigWords.split("And the rain keeps falling on the town").key !in listOf("AND", "THE", "ON"))
    }

    @Test fun `the accent is light enough to read`() {
        for (color in listOf(Color.BLACK, 0xFF102060.toInt(), Color.RED)) {
            val accent = SceneArt.accent(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(color) })
            assertTrue(maxOf(Color.red(accent), Color.green(accent), Color.blue(accent)) > 240)
        }
    }
}
