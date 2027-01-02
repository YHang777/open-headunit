package com.andrerinas.openheadunit.aap

/**
 * Notices music that stops although nobody at this unit asked for it. On some units the Bluetooth music player pauses the
 * phone when its hands-free link comes back, as when the phone's screen goes on or off. The phone reports that pause
 * like any other, so what tells them apart is that no touch or button came before it.
 *
 * Someone may have paused on the phone itself. A second pause soon after the music was started again is taken as meant,
 * unless it came at once, quicker than anyone could have pressed: then the links had not settled, and it is tried once more.
 */
class UnaskedPause {
    private var playing = false
    private var playingSince = 0L
    private var pausedAt = NEVER
    private var startedAt = NEVER
    private val starts = ArrayDeque<Long>()
    private var retried = false
    /** How long to wait before [due]. */
    var waitMs = WAIT_MS
        private set

    fun reset() { playing = false; pausedAt = NEVER; startedAt = NEVER; starts.clear() }

    fun playing(nowMs: Long) {
        if (!playing) playingSince = nowMs
        playing = true
        pausedAt = NEVER
    }

    /** Stopped for good, or the state is not known. */
    fun stopped() { playing = false; pausedAt = NEVER }

    /**
     * [askedAt] is the last touch or media button here. Returns true if [due] should be asked after [waitMs].
     * [leftMs] is what remains of the song, null if not known: a list that has ended pauses too.
     */
    fun paused(nowMs: Long, askedAt: Long, leftMs: Long?): Boolean {
        if (!playing) return false
        playing = false
        // The touch that started the music says nothing about its end.
        val asked = askedAt > playingSince && nowMs - askedAt < ASKED_MS
        val since = if (startedAt == NEVER) Long.MAX_VALUE else nowMs - startedAt
        val atOnce = since < AT_ONCE_MS && !retried
        val again = since < AGAIN_MS && !atOnce
        retried = atOnce
        while (starts.isNotEmpty() && nowMs - starts.first() > SPAN_MS) starts.removeFirst()
        if (asked || again || starts.size >= MOST || leftMs != null && leftMs < END_MS) return false
        pausedAt = nowMs
        waitMs = if (atOnce) SETTLE_MS else WAIT_MS
        return true
    }

    /** Whether to start the music now. True once for each pause. */
    fun due(nowMs: Long, askedAt: Long, busy: Boolean): Boolean {
        if (pausedAt == NEVER || nowMs - pausedAt < waitMs) return false
        val untouched = askedAt < pausedAt
        pausedAt = NEVER
        if (!untouched || busy) return false
        startedAt = nowMs
        starts.addLast(nowMs)
        return true
    }

    companion object {
        /** Lets a song that only changes go on by itself. */
        const val WAIT_MS = 800L
        /** Lets the Bluetooth links settle. */
        const val SETTLE_MS = 2_000L
        const val AT_ONCE_MS = 1_500L
        /** A tap on a weak link can take seconds to come back as a pause. */
        const val ASKED_MS = 5_000L
        const val AGAIN_MS = 3_000L
        const val MOST = 5
        const val SPAN_MS = 120_000L
        const val END_MS = 5_000L
        private const val NEVER = Long.MIN_VALUE
    }
}
