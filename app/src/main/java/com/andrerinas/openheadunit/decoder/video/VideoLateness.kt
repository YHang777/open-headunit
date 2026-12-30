package com.andrerinas.openheadunit.decoder.video

/**
 * How late the picture is, and where: on its way from the phone, or in this unit's decoder. The phone stamps each frame
 * by its own clock, so the fastest frame of the session counts as on time and the others are measured against it.
 */
class VideoLateness {
    data class Report(val linkMs: Long?, val decoderMs: Long?)

    private var fastest = Long.MAX_VALUE
    private var link = -1L
    private var decoder = -1L

    @Synchronized fun reset() { fastest = Long.MAX_VALUE; link = -1; decoder = -1 }

    @Synchronized fun arrived(sourceUs: Long, arrivalUs: Long) {
        val took = arrivalUs - sourceUs
        // A phone that restarts its clock starts the comparison over.
        if (fastest == Long.MAX_VALUE || took < fastest || took - fastest > LIMIT_US) fastest = took
        link = maxOf(link, took - fastest)
    }

    @Synchronized fun decoded(heldUs: Long) { if (heldUs in 0..LIMIT_US) decoder = maxOf(decoder, heldUs) }

    /** The worst since the last call; null where no frame came. */
    @Synchronized fun take(): Report = Report(link.takeIf { it >= 0 }?.div(1000), decoder.takeIf { it >= 0 }?.div(1000)).also { link = -1; decoder = -1 }

    private companion object { const val LIMIT_US = 30_000_000L }
}
