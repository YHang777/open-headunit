package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun `reads times, repeated lines and ignores headers`() {
        val lyrics = Lyrics.parse("[ar:Someone]\n[00:10.50] one\n[00:20.5][01:00.123]again\n\nplain")!!
        assertEquals(listOf(10_500L, 20_500L, 60_123L), lyrics.lines.map { it.atMs })
        assertEquals(-1, lyrics.indexAt(10_499))
        assertEquals(0, lyrics.indexAt(10_500))
        assertEquals("again", lyrics.lines[lyrics.indexAt(99_999)].text)
        assertNull(Lyrics.parse("no times here"))
        assertNull(Lyrics.parse(""))
    }

    @Test fun `picks the recording with the matching length`() {
        val a = LyricsRepository.Candidate(182.0, "a")
        val b = LyricsRepository.Candidate(260.0, "b")
        assertEquals(b, LyricsRepository.pick(listOf(a, b), 262, 8.0))
        assertNull(LyricsRepository.pick(listOf(a, b), 220, 8.0))
        assertEquals(a, LyricsRepository.pick(listOf(a, b), 0, 8.0))
        assertNull(LyricsRepository.pick(emptyList(), 200, 8.0))
    }

    @Test fun `traditional becomes simplified and japanese is left alone`() {
        val table = SimplifiedChinese(java.io.File("src/main/assets/lyrics/simplified.txt").readText())
        assertEquals("你说有人伤痕累累 abc 爱", table.convert("你說有人傷痕累累 abc 愛"))
        assertEquals("看着著名的", table.convert("看著著名的"))
        assertEquals("已经是简体", table.convert("已经是简体"))
        val japanese = Lyrics.parse("[00:01.00]愛してる\n[00:02.00]傷")!!
        assertEquals("傷", table.convert(japanese).lines[1].text)
        assertEquals("伤", table.convert(Lyrics.parse("[00:02.00]傷")!!).lines[0].text)
    }

    @Test fun `long lines split near the middle`() {
        assertEquals("我们太倔强\n连天都不忍 再反对", Lyrics.splitAtMiddleSpace("我们太倔强 连天都不忍 再反对"))
        assertEquals("nospace", Lyrics.splitAtMiddleSpace("nospace"))
    }

    @Test fun `song and singer are found in upload titles`() {
        for (title in listOf(
            "藏在你的名字里 - 单依纯 YiChun Shan（歌词版）电影《一闪一闪亮星星》主题曲",
            "单依纯 - 藏在你的名字里『回忆汹涌泛起了涟漪』【动态歌词】",
            "藏在你的名字里 (Hidden In Your Name) - 单依纯 (Shan Yichun)《一闪一闪亮星星》Subs",
            "【4k电影版】单依纯《藏在你的名字里》电影«一闪一闪亮星星»OST",
            "单依纯 藏在你的名字里 歌词",
            "藏在你的名字里 - 单依纯【电影《一闪一闪亮星星》主题曲】「宇宙在替你回应」♪ - 抖音"
        )) assertTrue(title, SongGuess.Query("藏在你的名字里", "单依纯") in SongGuess.queries(title, "Some Channel") { it })
        assertTrue(SongGuess.Query("晴天", "周杰伦") in SongGuess.queries("周杰伦 Jay Chou【晴天 Sunny Day】-Official Music Video", "x") { it })
        assertTrue(SongGuess.Query("Yellow", "Coldplay") in SongGuess.queries("Coldplay - Yellow (Official Video)", "x") { it })
        // A normal track keeps its own names first and asks little more.
        val normal = SongGuess.queries("晴天", "周杰伦") { it }
        assertEquals(listOf(SongGuess.Query("晴天", "周杰伦"), SongGuess.Query("晴天", null)), normal)
    }

    @Test fun `a wrong length is never taken from a guess`() {
        val track = NowPlaying.Track("Yellow - Coldplay", "Channel", 300)
        assertNull(LyricsRepository.firstMatch(track, { it }) { _, _ -> listOf(LyricsRepository.Candidate(266.0, "x")) })
    }

    @Test fun `netease is asked in simplified without notes`() {
        val table = SimplifiedChinese(java.io.File("src/main/assets/lyrics/simplified.txt").readText())
        assertEquals(listOf(SongGuess.Query("明日坐标", "林俊杰")),
            SongGuess.netEaseQueries("明日座標 (王者榮耀十週年版本主題曲)", "林俊傑 & 王者榮耀", table::convert))
    }

    @Test fun `the second source covers a first that fails or has none`() {
        assertEquals("b", LyricsRepository.eitherSource({ null }, { "b" }))
        assertEquals("b", LyricsRepository.eitherSource({ throw java.io.IOException("HTTP 429") }, { "b" }))
        assertNull(LyricsRepository.eitherSource({ null }, { throw java.io.IOException() }))
        assertThrows(java.io.IOException::class.java) { LyricsRepository.eitherSource({ throw java.io.IOException() }, { null }) }
    }

    @Test fun `credits are not lyrics`() {
        val lines = Lyrics.parse("[00:00.00]作词 : 易家扬\n[00:01.00]编曲：吴庆隆\n[00:02.00]制作人/监制: x\n[00:16.00]鼓励我说：走\n[00:20.00]曲终人散")!!.lines
        assertEquals(listOf("鼓励我说：走", "曲终人散"), lines.map { it.text })
    }

    @Test fun `the wide layout fills its card and stays on the picture`() {
        for (size in LyricsSize.values()) {
            val wide = LyricsLayout.of(size, 1360f, 795f)
            assertEquals(381f, wide.cardWidth, 1f)
            assertTrue(wide.height + 36 < 520) // Where the song title starts on that unit.
            val small = LyricsLayout.of(size, 1024f, 600f)
            assertEquals(304f, small.cardWidth, 0f)
            assertTrue(wide.current > small.current)
            assertEquals(21f, LyricsLayout.of(size, 700f, 100f).current, 0.01f)
        }
        assertEquals(LyricsSize.LARGE, LyricsSize.of(9))
    }

    @Test fun `title notes are dropped`() {
        assertEquals("晴天", SongGuess.plainTitle("晴天 (Official MV)"))
        assertEquals("可能", SongGuess.plainTitle("可能【抖音热播】"))
        assertEquals("(Untitled)", SongGuess.plainTitle("(Untitled)"))
    }

    private fun withStore(songs: Int = 10, missed: Int = 10, check: (LyricsStore) -> Unit) {
        val dir = java.nio.file.Files.createTempDirectory("lyrics").toFile()
        try { check(LyricsStore(dir, songs, missed)) } finally { dir.deleteRecursively() }
    }

    @Test fun `saved words come back for the same recording only`() = withStore { store ->
        val track = NowPlaying.Track("晴天", "周杰倫", 260)
        assertNull(store.load(track))
        store.miss(track)
        store.save(track, "[00:01.00]一\n[00:02.00]二")
        assertEquals("[00:01.00]一\n[00:02.00]二", store.load(track))
        assertEquals("[00:01.00]一\n[00:02.00]二", store.load(track.copy(durationSeconds = 262)))
        assertNull(store.load(track.copy(durationSeconds = 180)))
        assertNull(store.load(track.copy(artist = "other")))
        assertTrue(store.missed().isEmpty())
    }

    @Test fun `missed songs are kept once, forgotten when done and limited`() = withStore(missed = 3) { store ->
        val tracks = (1..5).map { NowPlaying.Track("song $it", "a", 100 + it) }
        store.miss(tracks[0]); store.miss(tracks[0])
        assertEquals(listOf(tracks[0]), store.missed())
        store.forgetMissed(tracks[0])
        assertTrue(store.missed().isEmpty())
        tracks.forEach(store::miss)
        assertEquals(3, store.missed().size)
    }

    private fun song(title: String, seconds: Int = 0) =
        MediaPlayback.MediaMetaData.newBuilder().setSong(title).setDurationSeconds(seconds).build()
    private fun status(state: MediaPlayback.MediaPlaybackStatus.State, seconds: Int) =
        MediaPlayback.MediaPlaybackStatus.newBuilder().setState(state).setPlaybackSeconds(seconds).build()

    @Test fun `position runs between reports, holds on pause and follows a seek`() {
        val playing = MediaPlayback.MediaPlaybackStatus.State.PLAYING
        val paused = MediaPlayback.MediaPlaybackStatus.State.PAUSED
        val now = NowPlaying()
        now.metadata(song("x"), 0)
        now.playback(status(playing, 5), 1000)
        assertEquals(5800, now.positionMs(1300))
        now.playback(status(playing, 5), 1300)
        assertEquals(5800, now.positionMs(1300))
        assertEquals(6200, now.positionMs(1700))
        now.metadata(song("x", 200), 1800)
        assertEquals(6300, now.positionMs(1800))
        now.playback(status(paused, 6), 2100)
        assertEquals(now.positionMs(2100), now.positionMs(9000))
        now.playback(status(playing, 90), 9000)
        assertEquals(90_500, now.positionMs(9000))
        now.playback(status(playing, 20), 9100)
        assertEquals(20_500, now.positionMs(9100))
        now.playback(status(playing, 20), 10_100) // Loading after the seek held the song back.
        assertEquals(20_500, now.positionMs(10_100))
        now.metadata(song("y"), 10_500)
        assertEquals(0, now.positionMs(10_500))
        now.clear()
        assertNull(now.track.value)
    }
}
