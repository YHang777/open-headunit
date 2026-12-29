package com.andrerinas.openheadunit.lyrics

import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The song the phone reports and where it is, for the lyrics panel. */
class NowPlaying {
    data class Track(val title: String, val artist: String, val durationSeconds: Int)

    private val _track = MutableStateFlow<Track?>(null)
    val track = _track.asStateFlow()
    private var baseMs = 0L
    private var baseAt = 0L
    private var playing = false

    @Synchronized fun metadata(meta: MediaPlayback.MediaMetaData, nowMs: Long) {
        val next = Track(meta.song.trim(), meta.artist.trim(), meta.durationSeconds).takeIf { it.title.isNotEmpty() }
        if (next == _track.value) return
        // Late duration or album details for the same song must not restart its position.
        if (next?.title != _track.value?.title || next?.artist != _track.value?.artist) { baseMs = 0; baseAt = nowMs }
        _track.value = next
    }

    /** The phone reports whole seconds, so a running estimate inside that second is kept. */
    @Synchronized fun playback(status: MediaPlayback.MediaPlaybackStatus, nowMs: Long) {
        var position = positionMs(nowMs)
        if (status.hasState()) playing = status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING
        if (status.hasPlaybackSeconds()) {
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

    @Synchronized fun clear() { _track.value = null; baseMs = 0; playing = false }

    companion object {
        private const val JITTER_MS = 250L
        val current = NowPlaying()
    }
}
