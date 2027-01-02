package com.andrerinas.openheadunit.lyrics

import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Lyrics kept on the headunit, so a song looked up once works without internet, and the songs that
 * played while there was none, to look up later. One small file each: title, artist, length, words.
 */
class LyricsStore(private val dir: File, private val maxSongs: Int = 3000, private val maxMissed: Int = 500) {

    @Synchronized fun load(track: NowPlaying.Track): String? = load(track, SONG)

    /** Words picked before musicbuffer14, which could belong to a recording of another length. Only without internet. */
    @Synchronized fun old(track: NowPlaying.Track): String? = load(track, OLD)

    private fun load(track: NowPlaying.Track, kind: String): String? {
        val file = file(track, kind)
        val (saved, words) = read(file) ?: return null
        // Another recording of the same song has other line times.
        if (saved.durationSeconds > 0 && track.durationSeconds > 0 &&
            abs(saved.durationSeconds - track.durationSeconds) > LyricsSearch.MATCH_SECONDS) return null
        file.setLastModified(System.currentTimeMillis())
        return words
    }

    @Synchronized fun save(track: NowPlaying.Track, words: String) {
        write(file(track, SONG), track, words, maxSongs)
        file(track, OLD).delete()
        forgetMissed(track)
    }

    @Synchronized fun miss(track: NowPlaying.Track) {
        val file = file(track, MISSED)
        if (!file.exists()) write(file, track, "", maxMissed)
    }

    /** The most recently played first. */
    @Synchronized fun missed(): List<NowPlaying.Track> = files(MISSED).asReversed().mapNotNull { read(it)?.first }

    @Synchronized fun forgetMissed(track: NowPlaying.Track) { file(track, MISSED).delete() }

    private fun files(kind: String): List<File> =
        dir.listFiles { file -> file.name.endsWith(kind) }.orEmpty().sortedBy { it.lastModified() }

    private fun file(track: NowPlaying.Track, kind: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest("${track.title}\n${track.artist}".toByteArray(Charsets.UTF_8))
        return File(dir, digest.take(16).joinToString("") { "%02x".format(it) } + kind)
    }

    private fun write(file: File, track: NowPlaying.Track, words: String, limit: Int) {
        try {
            dir.mkdirs()
            // Written aside first: a car that loses power must not leave half a file.
            val part = File(dir, file.name + ".part")
            part.writeText("${oneLine(track.title)}\n${oneLine(track.artist)}\n${track.durationSeconds}\n$words")
            file.delete()
            if (!part.renameTo(file)) part.delete()
            val kind = if (file.name.endsWith(SONG)) SONG else MISSED
            files(kind).let { all -> all.take((all.size - limit).coerceAtLeast(0)) }.forEach { it.delete() }
        } catch (_: java.io.IOException) {
            // Storage is full: the lyrics still show, they are only not kept.
        }
    }

    private fun read(file: File): Pair<NowPlaying.Track, String>? = try {
        val parts = file.readText().split("\n", limit = 4)
        if (parts.size < 4) null else NowPlaying.Track(parts[0], parts[1], parts[2].toIntOrNull() ?: 0) to parts[3]
    } catch (_: java.io.IOException) {
        null
    }

    private fun oneLine(text: String) = text.replace('\n', ' ').replace('\r', ' ')

    private companion object {
        const val SONG = ".lrc2"
        const val OLD = ".lrc"
        const val MISSED = ".missed"
    }
}
