package com.andrerinas.openheadunit.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnaskedPauseTest {
    private val pause = UnaskedPause()
    private val wait = UnaskedPause.WAIT_MS

    @Test fun `music that stops by itself starts again, once`() {
        pause.playing(1_000)
        assertTrue(pause.paused(60_000, 0, null))
        assertFalse("still settling", pause.due(60_000 + wait - 1, 0, false))
        assertTrue(pause.due(60_000 + wait, 0, false))
        assertFalse(pause.due(60_001 + wait, 0, false))
    }

    @Test fun `opening and closing the phone are both undone`() {
        pause.playing(1_000)
        assertTrue(pause.paused(60_000, 0, null)); assertTrue(pause.due(62_000, 0, false))
        pause.playing(62_500)
        assertTrue(pause.paused(66_000, 0, null)); assertTrue(pause.due(68_000, 0, false))
    }

    @Test fun `a pause asked for here stays`() {
        pause.playing(1_000)
        assertFalse(pause.paused(60_000, 57_000, null))
        assertFalse(pause.due(70_000, 57_000, false))
    }

    @Test fun `the tap that started the music does not excuse a pause right after it`() {
        pause.playing(10_000)
        assertTrue(pause.paused(11_000, 9_000, null))
    }

    @Test fun `a touch while waiting, a call and a song that goes on call it off`() {
        pause.playing(1_000); assertTrue(pause.paused(60_000, 0, null)); assertFalse(pause.due(62_000, 61_000, false))
        pause.playing(70_000); assertTrue(pause.paused(90_000, 0, null)); assertFalse(pause.due(92_000, 0, true))
        pause.playing(100_000); assertTrue(pause.paused(120_000, 0, null)); pause.playing(120_500); assertFalse(pause.due(122_000, 0, false))
        assertTrue(pause.paused(130_000, 0, null)); pause.stopped(); assertFalse(pause.due(132_000, 0, false))
    }

    @Test fun `a second pause soon after is meant, and so is the end of the list`() {
        pause.playing(1_000); assertTrue(pause.paused(60_000, 0, null)); assertTrue(pause.due(62_000, 0, false))
        pause.playing(62_500); assertFalse(pause.paused(64_000, 0, null))
        pause.playing(100_000); assertFalse(pause.paused(200_000, 0, 3_000))
        pause.playing(300_000); assertTrue(pause.paused(400_000, 0, 90_000))
    }

    @Test fun `it gives up where the pauses do not end`() {
        var now = 0L; var undone = 0
        repeat(20) { pause.playing(now); now += 4_000; if (pause.paused(now, -1, null)) { now += wait; if (pause.due(now, -1, false)) undone++ } }
        assertTrue("$undone", undone in 1..UnaskedPause.MOST)
    }

    @Test fun `a pause at once after the start is tried once more, later`() {
        pause.playing(1_000); assertTrue(pause.paused(60_000, 0, null)); assertTrue(pause.due(60_000 + wait, 0, false))
        pause.playing(61_200)
        assertTrue(pause.paused(61_800, 0, null))
        assertEquals(UnaskedPause.SETTLE_MS, pause.waitMs)
        assertFalse(pause.due(61_800 + wait, 0, false))
        assertTrue(pause.due(63_800, 0, false))
        pause.playing(64_200); assertFalse("then it is meant", pause.paused(64_800, 0, null))
        pause.playing(90_000); assertTrue(pause.paused(120_000, 0, null)); assertEquals(wait, pause.waitMs)
    }
}
