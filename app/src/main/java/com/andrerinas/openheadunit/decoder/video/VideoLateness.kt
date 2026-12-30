package com.andrerinas.openheadunit.decoder.video

/**
 * How late the picture is, and where: on its way from the phone, or in this unit's decoder. The phone stamps each frame
 * by its own clock, so the fastest frame of the session counts as on time and the others are measured against it.
 * A late frame with a silent link was held up by the Wi-Fi; without, the phone itself was slow.
 */
class VideoLateness {
    /** [silentMs]: the longest that nothing at all came from the phone. [replyMs]: how long it took to answer a ping. */
    data class Part(val linkMs: Long? = null, val decoderMs: Long? = null, val silentMs: Long? = null, val replyMs: Long? = null) {
        internal fun worst(other: Part) = Part(most(linkMs, other.linkMs), most(decoderMs, other.decoderMs),
            most(silentMs, other.silentMs), most(replyMs, other.replyMs))
        private fun most(a: Long?, b: Long?) = if (a == null) b else if (b == null) a else maxOf(a, b)
    }

    /** [worst] is over the last minute, so that a photo need not catch the moment. */
    data class Report(val now: Part, val worst: Part = now, val setup: String? = null, val mhz: Int = 0)

    /** The picture's size and what the decoder took of the options. */
    @Volatile var setup: (() -> String)? = null

    private var fastest = Long.MAX_VALUE
    private var link = -1L
    private var decoder = -1L
    private var silent = -1L
    private var heardAt = -1L
    private var reply = -1L
    private val minute = ArrayDeque<Part>()

    @Synchronized fun reset() {
        fastest = Long.MAX_VALUE; link = -1; decoder = -1; silent = -1; heardAt = -1; reply = -1
        minute.clear()
    }

    @Synchronized fun arrived(sourceUs: Long, arrivalUs: Long) {
        val took = arrivalUs - sourceUs
        // A phone that restarts its clock starts the comparison over.
        if (fastest == Long.MAX_VALUE || took < fastest || took - fastest > LIMIT_US) fastest = took
        link = maxOf(link, took - fastest)
    }

    @Synchronized fun decoded(heldUs: Long) { if (heldUs in 0..LIMIT_US) decoder = maxOf(decoder, heldUs) }

    /** Anything came from the phone, which happens many times a second while music plays. */
    @Synchronized fun heard(nowMs: Long) {
        if (heardAt >= 0) silent = maxOf(silent, nowMs - heardAt)
        heardAt = nowMs
    }

    @Synchronized fun replied(tookMs: Long) { if (tookMs in 0..60_000) reply = maxOf(reply, tookMs) }

    /** The worst since the last call, about a second ago; null where nothing came. */
    @Synchronized fun take(mhz: Int = 0): Report {
        fun told(value: Long, per: Long = 1) = if (value >= 0) value / per else null
        val now = Part(told(link, 1000), told(decoder, 1000), told(silent), told(reply))
        link = -1; decoder = -1; silent = -1; reply = -1
        minute.addLast(now)
        if (minute.size > MINUTE) minute.removeFirst()
        return Report(now, minute.reduce(Part::worst), setup?.invoke(), mhz)
    }

    private companion object { const val LIMIT_US = 30_000_000L; const val MINUTE = 60 }
}
