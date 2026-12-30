package com.andrerinas.openheadunit.lyrics

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LyricsSearchTest {
    private val table = SimplifiedChinese(java.io.File("src/main/assets/lyrics/simplified.txt").readText())
    private fun words(mark: String) = (1..5).joinToString("\n") { "[00:0$it.00]$mark$it" }

    private class Entry(val name: String, val singer: String, val seconds: Int, val mark: String)

    /** Sites that answer every search with the same songs; null stands for one that is down. */
    private fun find(title: String, artist: String, seconds: Int, lrclib: List<Entry>? = emptyList(), netEase: List<Entry>? = emptyList(), kugou: List<Entry>? = emptyList()): String? =
        LyricsSearch(table::convert, { java.util.Base64.getDecoder().decode(it) }) { url ->
            fun id() = Regex("[?&]id=(\\d+)").find(url)!!.groupValues[1].toInt()
            fun List<Entry>.json(make: (Int, Entry) -> JSONObject) = JSONArray(mapIndexed(make))
            when {
                "lrclib" in url -> (lrclib ?: throw IOException()).json { _, e -> JSONObject().put("duration", e.seconds).put("syncedLyrics", words(e.mark)) }.toString()
                "163.com/api/search" in url -> JSONObject().put("result", JSONObject().put("songs", (netEase ?: throw IOException()).json { i, e ->
                    JSONObject().put("id", i).put("name", e.name).put("duration", e.seconds * 1000).put("artists", JSONArray().put(JSONObject().put("name", e.singer))) })).toString()
                "163.com" in url -> JSONObject().put("lrc", JSONObject().put("lyric", netEase!![id()].mark.let { if (it.isEmpty()) "" else words(it) })).toString()
                "krcs" in url -> JSONObject().put("candidates", (kugou ?: throw IOException()).json { i, e ->
                    JSONObject().put("id", "$i").put("accesskey", "k").put("song", e.name).put("singer", e.singer).put("duration", e.seconds * 1000) }).toString()
                else -> JSONObject().put("content", java.util.Base64.getEncoder().encodeToString(words(kugou!![id()].mark).toByteArray())).toString()
            }
        }.find(NowPlaying.Track(title, artist, seconds))

    @Test fun `each source is asked in turn`() {
        val song = listOf(Entry("晴天", "周杰伦", 269, "x"))
        assertEquals(words("x"), find("晴天", "周杰倫", 269, lrclib = song))
        assertEquals(words("x"), find("晴天", "周杰倫", 269, netEase = song))
        assertEquals(words("x"), find("晴天", "周杰倫", 269, kugou = song))
        assertEquals(words("x"), find("晴天", "周杰倫", 269, lrclib = null, netEase = null, kugou = song))
        // Known to one source without its words, and found at the next.
        assertEquals(words("x"), find("晴天", "周杰倫", 269, netEase = listOf(Entry("晴天", "周杰伦", 269, "")), kugou = song))
    }

    @Test fun `no answer is told apart from no lyrics`() {
        assertNull(find("晴天", "周杰倫", 269))
        // One site down: not the same as none having it.
        for (down in 0..2) assertThrows(LyricsSearch.Unsure::class.java) {
            find("晴天", "周杰倫", 269, emptyList<Entry>().takeIf { down != 0 }, emptyList<Entry>().takeIf { down != 1 }, emptyList<Entry>().takeIf { down != 2 })
        }
        assertThrows(IOException::class.java) { find("晴天", "周杰倫", 269, null, null, null) }
    }

    @Test fun `any style of upload title finds its song`() {
        val songs = listOf(Entry("别的歌", "林俊杰", 351, "no"), Entry("我们的爱", "别人", 340, "no"), Entry("我们的爱 (Live)", "林俊杰", 351, "yes"))
        for (title in listOf("我们的爱 | 林俊杰", "林俊傑 JJ Lin【我們的愛】Live 官方MV", "【無損音質】林俊傑翻唱我們的愛太好聽了", "我們的愛-林俊傑", "JJ林俊杰 - 我们的爱 (Our Love) 动态歌词"))
            assertEquals(title, words("yes"), find(title, "Music For A Better Life", 351, netEase = songs))
    }

    @Test fun `another song or length is not taken for it`() {
        assertNull(find("晴天", "周杰倫", 269, netEase = listOf(Entry("稻香", "周杰伦", 269, "x"), Entry("晴天", "别人", 250, "x"), Entry("晴天", "周杰伦", 200, "x"))))
        assertNull(find("Going Home", "Someone", 200, netEase = listOf(Entry("Go", "Someone", 200, "x"))))
        // The same names in a somewhat other length come with a warning.
        assertEquals("[00:00.00]${LyricsSearch.UNSURE}\n${words("x")}", find("晴天", "周杰倫", 290, netEase = listOf(Entry("晴天", "周杰伦", 269, "x"))))
    }

    @Test fun `names stand as whole words, chinese anywhere`() {
        assertTrue(LyricsSearch.stands("Someone Like You", "Adele - Someone Like You (Official)"))
        assertTrue(LyricsSearch.stands("稻香", "周杰伦稻香MV"))
        assertFalse(LyricsSearch.stands("IU", "Premium Music"))
        assertFalse(LyricsSearch.stands("爱", "我们的爱"))
    }
}
