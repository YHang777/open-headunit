package com.andrerinas.openheadunit.decoder.video

/**
 * Gets the last frame out of a decoder that gives each one back only when the next comes. When the picture comes to
 * rest, as after a skipped song, that next frame can be a second away. An access unit delimiter says that the next
 * picture starts, which ends the one before, and it is a legal start of whatever follows.
 *
 * Whether a component listens is only known by trying: it is left alone after [TRIES] of which fewer than half got a
 * frame out, and at once if it fails shortly after one.
 */
class HeldFrameNudge {
    private var enabled = false
    private var givenUp = false
    private var fedPts = Long.MIN_VALUE
    private var fedAt = 0L
    private var outPts = Long.MIN_VALUE
    private var nudgedAt = 0L
    private var sinceFed = 0
    private var waiting = false
    private var tries = 0
    private var freed = 0

    /** For a new decoder. What was learned about the component stays. */
    @Synchronized fun begin(on: Boolean) {
        enabled = on
        fedPts = Long.MIN_VALUE; outPts = Long.MIN_VALUE; sinceFed = 0; waiting = false
    }

    @Synchronized fun fed(pts: Long, nowMs: Long) { fedPts = maxOf(fedPts, pts); fedAt = nowMs; sinceFed = 0; waiting = false }

    @Synchronized fun cameOut(pts: Long, nowMs: Long) {
        outPts = maxOf(outPts, pts)
        if (waiting && nowMs - nudgedAt <= ANSWER_MS) freed++
        waiting = false
    }

    /** How long to wait for the next frame before asking [due] again. */
    @Synchronized fun pollMs(usualMs: Long): Long = if (possible()) minOf(usualMs, POLL_MS) else usualMs

    @Synchronized fun due(nowMs: Long): Boolean =
        possible() && nowMs - fedAt >= HELD_MS && (sinceFed == 0 || nowMs - nudgedAt >= ANSWER_MS)

    @Synchronized fun nudged(nowMs: Long) {
        nudgedAt = nowMs; sinceFed++; tries++; waiting = true
    }

    /** The decoder failed. Returns true if a nudge may be why. */
    @Synchronized fun failed(nowMs: Long): Boolean {
        val blamed = enabled && !givenUp && tries > 0 && nowMs - nudgedAt < BLAME_MS
        if (blamed) givenUp = true
        return blamed
    }

    /** For the overlay. */
    @Synchronized fun told(): String = when {
        !enabled || tries == 0 -> ""
        givenUp -> ", nudge failed"
        tries >= TRIES && freed * 2 < tries -> ", nudge no help"
        else -> ", nudge $freed/$tries"
    }

    private fun possible() = enabled && !givenUp && fedPts > outPts && sinceFed < PER_FRAME && !(tries >= TRIES && freed * 2 < tries)

    companion object {
        /** Longer than any of these decoders works on a frame. */
        const val HELD_MS = 40L
        const val ANSWER_MS = 40L
        const val TRIES = 12
        private const val PER_FRAME = 3
        private const val POLL_MS = 10L
        private const val BLAME_MS = 2_000L
        private val H264 = byteArrayOf(0, 0, 0, 1, 0x09, 0xF0.toByte())
        private val H265 = byteArrayOf(0, 0, 0, 1, 0x46, 0x01, 0x50)

        fun delimiter(h265: Boolean): ByteArray = if (h265) H265 else H264
    }
}
