package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import com.google.protobuf.ByteString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** The song the phone reports and where it is, for the lyrics panel. */
class NowPlaying {
    data class Track(val title: String, val artist: String, val durationSeconds: Int)

    private val _track = MutableStateFlow<Track?>(null)
    val track = _track.asStateFlow()
    private val _art = MutableStateFlow<ByteString?>(null)
    /** The song's picture as the phone sent it, still packed. */
    val art = _art.asStateFlow()
    private var baseMs = 0L
    private var baseAt = 0L
    private var skippedAt: Long? = null
    private val _playing = MutableStateFlow(false)
    val isPlaying = _playing.asStateFlow()
    private var playing by _playing::value

    @Synchronized fun metadata(meta: MediaPlayback.MediaMetaData, nowMs: Long) {
        val before = _track.value
        val told = Track(meta.song.trim(), meta.artist.trim(), meta.durationSeconds).takeIf { it.title.isNotEmpty() }
        // The same song told again without its length or singer is no other song.
        val next = if (told != null && told.title == before?.title && (told.artist == before.artist || told.artist.isEmpty()))
            Track(told.title, before.artist, if (told.durationSeconds > 0) told.durationSeconds else before.durationSeconds) else told
        val sent = meta.albumArt.takeUnless { it.isEmpty }
        if (sent != null) _art.value = sent
        else if (next?.title != before?.title || next?.artist != before?.artist) _art.value = null
        if (next == before) return
        // Late duration or album details for the same song must not restart its position.
        // Nor must the first song after a reconnect, whose position may have come before its name.
        if (before != null && (next?.title != before.title || next.artist != before.artist)) {
            baseMs = 0
            baseAt = nowMs
            skippedAt = nowMs
            doubt = null
        }
        _track.value = next
    }

    /**
     * [nowMs] is when the report came in. The phone tells whole seconds, so a running estimate inside that second is
     * kept. A report can come late over a weak link but never early: one that is ahead of the estimate is right, while
     * one behind it moves the song back only when those of the next two seconds say the same.
     */
    @Synchronized fun playback(status: MediaPlayback.MediaPlaybackStatus, nowMs: Long) {
        val was = playing
        var position = positionMs(nowMs)
        if (status.hasState()) playing = status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING
        // Right after a skip, a report can still be about the song before: far into one that just began.
        val late = skippedAt?.let { nowMs - it < SKIP_MS && status.playbackSeconds * 1000L > nowMs - it + SKIP_MS } == true
        if (status.hasPlaybackSeconds() && !late && exactMs(nowMs) == null) {
            val reported = status.playbackSeconds.toLong() * 1000
            val behind = position - (reported + 999)
            // Where inside the second it really is stays unknown, so the middle errs least.
            val told = if (behind in 0..JITTER_MS) reported + 999 else reported + 500
            when {
                position < reported -> position = reported + if (reported - position <= 1000) 250 else 500
                behind <= 0 -> doubt = null
                !was || !playing || behind > SEEK_MS -> { position = told; doubt = null }
                else -> {
                    val offset = reported - nowMs
                    val first = doubt
                    if (first == null || abs(offset - first.offset) > SAME_MS) doubt = Doubt(offset, nowMs)
                    else if (nowMs - first.at >= CONFIRM_MS) { position = told; doubt = null }
                }
            }
        }
        baseMs = position
        baseAt = nowMs
    }

    private class Exact(val title: String, val seconds: Int, val ms: Long, val at: Long, val playing: Boolean, val toldAt: Long, val lag: Long, val from: Long)
    private var exact: Exact? = null
    /** Whether this unit plays the sound itself. What waits to be played is then measured here, see [MusicDelay]. */
    @Volatile var soundHere = false

    /**
     * The position to the millisecond, from the Headunit Link app. It was [ms] at [at], in this unit's time. Android Auto
     * tells only whole seconds, always at the same moment of the second, so each song could be off by another part of one.
     * The sound over Bluetooth comes [lag] after that, but the song was never before [from], where it started to play.
     */
    @Synchronized fun exact(title: String, seconds: Int, ms: Long, at: Long, playing: Boolean, nowMs: Long, lag: Long = 0, from: Long = 0) {
        exact = Exact(title.trim(), seconds, ms, at, playing, nowMs, lag, from)
        val right = exactMs(nowMs) ?: return
        baseMs = right
        baseAt = nowMs
        doubt = null
    }

    /** Null without the app, when it has gone silent, or while it speaks of another song. */
    private fun exactMs(nowMs: Long): Long? {
        val it = exact ?: return null
        val track = _track.value ?: return null
        if (nowMs - it.toldAt > SILENT_MS) return null
        if (it.title != track.title && (it.seconds <= 0 || abs(it.seconds - track.durationSeconds) > 1)) return null
        if (!it.playing) return it.ms
        val counted = it.ms + (nowMs - it.at).coerceAtLeast(0)
        return if (soundHere || it.lag <= 0) counted else maxOf(counted - it.lag, minOf(it.from, counted))
    }

    val isExact: Boolean
        @Synchronized get() = exactMs(android.os.SystemClock.elapsedRealtime()) != null

    private class Doubt(val offset: Long, val at: Long)
    /** A report that would move the song back, waiting for others to say the same. */
    private var doubt: Doubt? = null

    @Synchronized fun positionMs(nowMs: Long): Long = exactMs(nowMs) ?: if (playing) baseMs + (nowMs - baseAt).coerceAtLeast(0) else baseMs

    @Synchronized fun clear() { _track.value = null; _art.value = null; baseMs = 0; playing = false; skippedAt = null; doubt = null; exact = null }

    companion object {
        /** The phone repeats itself every five seconds. */
        private const val SILENT_MS = 16_000L
        private const val JITTER_MS = 250L
        private const val SKIP_MS = 2_000L
        /** Further back than any report is late: a seek, or the song from its start. */
        private const val SEEK_MS = 4_000L
        private const val CONFIRM_MS = 1_800L
        private const val SAME_MS = 400L
        val current = NowPlaying()
    }
}
