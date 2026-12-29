package com.andrerinas.openheadunit.decoder.audio

/**
 * Reserve for the music sink alone. A weak 2.4 GHz link can go silent for longer than the 400 ms
 * [AudioJitterBufferPolicy] allows, and music does not need to be live, so it can hold more.
 * Guidance, the assistant and system sounds keep the latency setting.
 */
object MusicBufferPolicy {
    /** 0 leaves music on the latency setting, as upstream does. */
    const val OFF = 0
    const val DEFAULT_MS = 1000
    val PRESETS_MS = intArrayOf(OFF, 500, 1000, 1500, 2000)

    /** Room above the reserve for the burst that follows a gap. */
    const val HEADROOM_MS = 1100

    const val BASE_UNACKED_CHUNKS = 30
    // The shortest music message is one AAC access unit: 1024 frames at 48 kHz.
    private const val SHORTEST_CHUNK_FRAMES = 1024
    private const val SAMPLE_RATE = 48_000

    fun sanitize(ms: Int): Int = if (ms in PRESETS_MS) ms else DEFAULT_MS

    /**
     * Messages the phone may have in flight. The window must outlast the reserve: once it is
     * spent the phone stops sending, and the gap can never be refilled by the following burst.
     */
    fun unackedWindow(bufferMs: Int): Int {
        if (bufferMs <= OFF) return BASE_UNACKED_CHUNKS
        val frames = bufferMs.toLong() * SAMPLE_RATE / 1000
        val chunks = ((frames + SHORTEST_CHUNK_FRAMES - 1) / SHORTEST_CHUNK_FRAMES).toInt()
        return BASE_UNACKED_CHUNKS + chunks
    }
}
