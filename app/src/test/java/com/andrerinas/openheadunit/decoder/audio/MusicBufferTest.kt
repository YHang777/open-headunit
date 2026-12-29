package com.andrerinas.openheadunit.decoder.audio

import org.junit.Assert.*
import org.junit.Test

class MusicBufferTest {
    private val out = ShortArray(960)

    /** Real-time supply that is held back during each stall, then delivered in one burst. */
    private fun play(buffer: AdaptivePcmBuffer, durationMs: Long, frames: Int = 1024,
                     stalled: (Long) -> Boolean = { false }): Long {
        val packet = ShortArray(frames * 2) { 12000 }
        var index = 0L
        var first = -1L
        for (now in 0L..durationMs) {
            if (!stalled(now)) while (now >= index * frames * 1000 / 48000) {
                buffer.noteArrival(now, frames)
                buffer.write(packet, packet.size, now)
                index++
            }
            if (now % 10 == 0L && buffer.render(out, now) && first < 0) first = now
        }
        return first
    }
    private fun music(ms: Int) = AdaptivePcmBuffer(isMediaSink = true, musicBufferMs = ms)

    @Test fun `800ms stalls are audible at the old limit and silent-free with a one second buffer`() {
        val stall = { now: Long -> now > 5_000 && now % 6_000 < 800 }
        val old = music(0).also { play(it, 60_000, stalled = stall) }
        val deep = music(1000).also { play(it, 60_000, stalled = stall) }
        assertTrue("the old limit must reproduce the stutter", old.rebanks > 0)
        assertEquals(0L, deep.rebanks)
        assertEquals(0L, deep.concealedFrames)
        assertEquals(0L, deep.droppedFrames)
    }

    @Test fun `every preset rides out a stall just inside its reserve for both codecs`() {
        for (ms in listOf(500, 1000, 1500, 2000)) for (frames in listOf(1024, 2048)) {
            val buffer = music(ms)
            play(buffer, 90_000, frames) { it > 8_000 && it % 10_000 < ms - 120 }
            assertEquals("ms=$ms frames=$frames", 0L, buffer.rebanks)
            assertEquals("ms=$ms frames=$frames", 0L, buffer.droppedFrames)
        }
    }

    @Test fun `steady music starts after the reserve and is neither compressed nor drained`() {
        for (ms in listOf(500, 1000, 1500, 2000)) {
            val buffer = music(ms)
            val first = play(buffer, 120_000)
            assertTrue("ms=$ms first=$first", first in (ms - 60L)..(ms + 60L))
            assertEquals(0L, buffer.rebanks)
            assertEquals(0L, buffer.compressedFrames)
            assertTrue(buffer.depthFrames() >= (ms - 60) * 48)
        }
    }

    @Test fun `a stall longer than the reserve recovers and returns near the target`() {
        val buffer = music(1000)
        play(buffer, 240_000) { it in 20_000L..22_500L }
        assertEquals(1L, buffer.rebanks)
        assertTrue("depth=${buffer.depthFrames()}", buffer.depthFrames() < 1_200 * 48)
    }

    @Test fun `prompts ignore the music buffer`() {
        val prompt = AdaptivePcmBuffer(latencyMultiplier = 8, isMediaSink = false, musicBufferMs = 2000)
        assertEquals(200 * 48, prompt.targetFrames())
    }

    @Test fun `send window outlasts the reserve and Off keeps the upstream window`() {
        assertEquals(SinkQueueOverflowPolicy.UNACKED_WINDOW_CHUNKS, MusicBufferPolicy.unackedWindow(0))
        for (ms in listOf(500, 1000, 1500, 2000))
            assertTrue(MusicBufferPolicy.unackedWindow(ms) * 1024L * 1000 / 48000 > ms)
        assertEquals(1000, MusicBufferPolicy.sanitize(777))
    }
}
