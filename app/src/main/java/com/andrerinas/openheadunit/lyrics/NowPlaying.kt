package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import com.google.protobuf.ByteString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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
        }
        _track.value = next
    }

    /** The phone reports whole seconds, so a running estimate inside that second is kept. */
    @Synchronized fun playback(status: MediaPlayback.MediaPlaybackStatus, nowMs: Long) {
        var position = positionMs(nowMs)
        if (status.hasState()) playing = status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING
        // Right after a skip, a report can still be about the song before: far into one that just began.
        val late = skippedAt?.let { nowMs - it < SKIP_MS && status.playbackSeconds * 1000L > nowMs - it + SKIP_MS } == true
        if (status.hasPlaybackSeconds() && !late) {
            val reported = status.playbackSeconds.toLong() * 1000
            // Outside that second by more than jitter means a seek or a pause to load. Where inside
            // the second it really is stays unknown, so the middle errs least.
            position = if (position < reported - JITTER_MS || position > reported + 999 + JITTER_MS) reported + 500
                else position.coerceIn(reported, reported + 999)
        }
        baseMs = position
        baseAt = nowMs
    }

    @Synchronized fun positionMs(nowMs: Long): Long = if (playing) baseMs + (nowMs - baseAt).coerceAtLeast(0) else baseMs

    @Synchronized fun clear() { _track.value = null; _art.value = null; baseMs = 0; playing = false; skippedAt = null }

    companion object {
        private const val JITTER_MS = 250L
        private const val SKIP_MS = 2_000L
        val current = NowPlaying()
    }
}
