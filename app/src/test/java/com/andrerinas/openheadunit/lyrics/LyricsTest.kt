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

    @Test fun `credits are not lyrics`() {
        val lines = Lyrics.parse("[00:00.00]作词 : 易家扬\n[00:01.00]编曲：吴庆隆\n[00:02.00]制作人/监制: x\n[00:16.00]鼓励我说：走\n[00:20.00]曲终人散")!!.lines
        assertEquals(listOf("鼓励我说：走", "曲终人散"), lines.map { it.text })
    }

    @Test fun `the wide layout fills its card and stays on the picture`() {
        for (size in LyricsSize.values()) {
            val wide = LyricsLayout.of(size, 1280f, 750f)
            assertTrue(wide.cardWidth in 388f..394f) // The card is 388 wide and the map starts 8 after it.
            assertTrue(wide.height < 490) // Where a two-row song title starts on that unit.
            val small = LyricsLayout.of(size, 1024f, 600f)
            assertEquals(304f, small.cardWidth, 0f)
            assertTrue(wide.current > small.current)
            assertEquals(21f, LyricsLayout.of(size, 700f, 100f).current, 0.01f)
        }
        assertEquals(LyricsSize.LARGE, LyricsSize.of(9))
    }

    @Test fun `a header is dropped but not the first words`() {
        fun texts(lrc: String) = Lyrics.parse(lrc)!!.lines.map { it.text }
        assertEquals(listOf("回忆里", "想起"), texts("[00:00.00]我们的爱 (Live) - 林俊杰\n[00:02.67]词：谢宥慧\n[00:05.35]音响总监：刘卓\n[00:30.00]回忆里\n[00:34.00]想起"))
        assertEquals(listOf("wu wo"), texts("[00:01.00]明日坐标\n[00:03.00]翻唱: X\n[00:16.00]wu wo"))
        assertEquals(listOf("男：你好", "女：再见"), texts("[00:20.00]男：你好\n[00:22.00]女：再见"))
        assertEquals(listOf("one", "two"), texts("[00:01.00]one\n[00:02.00]two"))
    }

    @Test fun `a line is sung until the next, but not through a pause`() {
        assertEquals(1840L, LyricsAnimation.singMs("我们的爱过了就不再回来", 2000))
        assertEquals(2200L, LyricsAnimation.singMs("我们的爱", 60_000))
        assertEquals(400L, LyricsAnimation.singMs("我们的爱", -500))
        assertEquals(LyricsAnimation.POSTER, LyricsAnimation.of(99))
    }

    @Test fun `two rows come out even`() {
        fun rows(line: String, room: Int) = Lyrics.balanced(line, room.toFloat()) { it.length.toFloat() }
        assertEquals("别糟蹋了脸上\n刺绣的年少", rows("别糟蹋了脸上刺绣的年少", 10))
        assertEquals("别糟蹋了", rows("别糟蹋了", 10))
        assertEquals("shape of\nyou now", rows("shape of you now", 9))
        assertEquals("一二三四五六七八九十", rows("一二三四五六七八九十", 4)) // Three rows wrap by themselves.
    }

    @Test fun `the blur evens a picture out and keeps its brightness`() {
        val pixels = IntArray(20 * 20) { if (it % 20 < 10) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        BlurredPicture.blur(pixels, 20, 20, 4)
        assertTrue((pixels[10 * 20 + 10] and 255) in 100..160)
        assertTrue((pixels[10 * 20] and 255) < 10)
        assertTrue((pixels[10 * 20 + 19] and 255) > 245)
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

    @Test fun `reports held up by the link do not move the song`() {
        val playing = MediaPlayback.MediaPlaybackStatus.State.PLAYING
        val random = java.util.Random(3)
        val now = NowPlaying()
        now.metadata(song("x"), 0)
        // The song is at 0.3 s when the first report goes out; every so often the link holds all back for a while.
        var freeAt = 0L
        var last = 0L
        for (second in 0 until 600) {
            val sent = second * 1000L
            if (random.nextInt(12) == 0) freeAt = sent + 500 + random.nextInt(2500)
            val arrived = maxOf(sent + random.nextInt(60), freeAt)
            now.playback(status(playing, second), arrived)
            val position = now.positionMs(arrived)
            if (second > 0) assertTrue("went back at $second s", position >= last)
            assertEquals("at $second s", arrived + 300.0, position.toDouble(), 710.0)
            last = position
        }
    }

    @Test fun `the delay of the speakers follows what waits to be played`() {
        val delay = MusicDelay()
        assertEquals(1000, delay.update(1000, 0, 5_000))
        assertEquals("less than the reserve waits", 700, delay.update(1000, 700, 6_000))
        assertEquals(700, delay.update(1000, 100, 7_000)) // The link is silent, the sound goes on.
        assertEquals(1900, delay.update(1000, 1900, 8_000)) // A dropout, then all at once.
        assertEquals(1900, delay.update(1000, 1500, 12_000))
        assertEquals(1500, delay.update(1000, 1200, 14_500))
        assertEquals(1000, delay.update(1000, 0, 60_000))
    }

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
        now.playback(status(playing, 20), 11_000) // Loading after the seek held the song back.
        assertEquals("one report alone may just be late", 22_400, now.positionMs(11_000))
        now.playback(status(playing, 21), 12_000)
        assertEquals(23_400, now.positionMs(12_000))
        now.playback(status(playing, 22), 13_000)
        assertEquals(22_500, now.positionMs(13_000))
        now.metadata(song("y"), 13_500)
        assertEquals(0, now.positionMs(13_500))
        assertTrue(now.isPlaying.value)
        now.playback(status(paused, 0), 13_600)
        assertFalse(now.isPlaying.value)
        now.clear()
        assertNull(now.track.value)
    }

    private fun heard(title: String, seconds: Int = 200) =
        com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback.MediaMetaData.newBuilder().setSong(title).setArtist("x").setDurationSeconds(seconds).build()
    private fun told(seconds: Int) = com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback.MediaPlaybackStatus.newBuilder()
        .setState(com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback.MediaPlaybackStatus.State.PLAYING).setPlaybackSeconds(seconds).build()

    @Test fun `the exact position goes before whole seconds, for its own song and while it is fresh`() {
        val now = NowPlaying()
        now.metadata(heard("A"), 0)
        now.playback(told(10), 1_000)
        now.exact("A", 200, 10_930, 1_000, true, 1_040)
        assertEquals(10_970, now.positionMs(1_040))
        now.playback(told(10), 1_050); now.playback(told(11), 2_050)
        assertEquals(12_930, now.positionMs(3_000))
        now.exact("A", 200, 12_500, 3_000, false, 3_000)
        assertEquals("paused", 12_500, now.positionMs(9_000))
        now.exact("B", 180, 700, 9_500, true, 9_500)
        now.metadata(heard("B", 180), 10_000)
        assertEquals("told before the song's name came", 1_200, now.positionMs(10_000))
        now.playback(told(40), 40_000)
        assertTrue("silent for long", now.positionMs(40_000) in 40_000..41_000)
    }

    @Test fun `after a pause the song waits for its sound over bluetooth`() {
        val now = NowPlaying()
        now.metadata(heard("A"), 0)
        now.exact("A", 200, 50_000, 1_000, true, 1_000, lag = 700, from = 50_000)
        assertEquals(50_000, now.positionMs(1_500))
        assertEquals(51_300, now.positionMs(3_000))
        now.soundHere = true
        assertEquals(52_000, now.positionMs(3_000))
        now.soundHere = false
        now.exact("A", 200, 51_900, 3_600, false, 3_600, lag = 0, from = 51_900)
        assertEquals(51_900, now.positionMs(9_000))
    }

    @Test fun `a late message does not make the phone's clock late`() {
        val clock = PhoneClock()
        assertEquals(5_300, clock.here(1_000, 5_300))
        assertEquals(10_010, clock.here(6_000, 10_010))
        assertEquals("one second late", 15_010, clock.here(11_000, 16_010))
        assertEquals(1_004_010, clock.here(1_000_000, 1_004_900))
    }

    @Test fun `a song keeps its own timing and the others get the usual one`() {
        var all = LyricsTiming.withSong("", "A", "x", 500)
        assertEquals(500, LyricsTiming.usual(all))
        all = LyricsTiming.withSong(all, "B", "x", 3000)
        all = LyricsTiming.withSong(all, "C", "x", 250)
        assertEquals("one odd song does not count", 500, LyricsTiming.usual(all))
        assertEquals(3000, LyricsTiming.ofSong(all, "B", "x"))
        assertNull(LyricsTiming.ofSong(all, "D", "x"))
        assertEquals(-250, LyricsTiming.ofSong(LyricsTiming.withSong(all, "A", "x", -250), "A", "x"))
    }

    @Test fun `words saved by an older version are only for when there is no internet`() = withStore { store ->
        val track = NowPlaying.Track("Song", "Singer", 200)
        store.save(track, "new")
        assertNull(store.old(track)); assertEquals("new", store.load(track))
    }
}
