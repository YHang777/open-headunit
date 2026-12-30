package com.andrerinas.openheadunit.decoder.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldFrameNudgeTest {
    private val nudge = HeldFrameNudge().apply { begin(true) }

    /** One frame that the decoder keeps, unless a nudge [helps]. Returns how many nudges it got. */
    private fun frame(at: Long, helps: Boolean): Int {
        nudge.fed(at, at)
        var count = 0
        for (now in at..at + 300 step 10) if (nudge.due(now)) {
            count++
            nudge.nudged(now)
            if (helps) nudge.cameOut(at, now + 5)
        }
        return count
    }

    @Test fun `a frame that comes out by itself is left alone`() {
        for (i in 0L..100) {
            nudge.fed(i * 33, i * 33)
            nudge.cameOut(i * 33, i * 33 + 12)
            assertFalse(nudge.due(i * 33 + 30))
        }
        assertFalse(nudge.due(60_000))
        assertEquals(100L, nudge.pollMs(100))
        assertEquals("", nudge.told())
    }

    @Test fun `a steady stream is never nudged, even by a decoder that is a frame behind`() {
        for (i in 1L..100) {
            nudge.fed(i * 33, i * 33)
            nudge.cameOut((i - 1) * 33, i * 33 + 5)
            assertFalse(nudge.due(i * 33 + 32))
        }
    }

    @Test fun `a held frame is freed once, for as long as that works`() {
        for (i in 1L..50) assertEquals(1, frame(i * 1000, helps = true))
        assertEquals(", nudge 50/50", nudge.told())
    }

    @Test fun `a decoder that does not listen is soon left alone`() {
        assertEquals(HeldFrameNudge.TRIES, (1L..50).sumOf { frame(it * 1000, helps = false) })
        assertEquals(100L, nudge.pollMs(100))
        nudge.begin(true)
        assertEquals("a new decoder is the same component", 0, frame(90_000, helps = false))
    }

    @Test fun `a failure just after a nudge ends them, a later one does not`() {
        frame(1000, helps = true)
        assertFalse(nudge.failed(60_000))
        frame(61_000, helps = true)
        assertTrue(nudge.failed(61_500))
        assertEquals(0, frame(70_000, helps = true))
    }

    @Test fun `other units are never nudged`() {
        nudge.begin(false)
        assertEquals(0, frame(1000, helps = true))
    }
}
