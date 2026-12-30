package com.andrerinas.openheadunit.decoder.video

import com.andrerinas.openheadunit.decoder.video.VideoLateness.Part
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLatenessTest {
    @Test fun `each part is told by its worst, once, and kept for a minute`() {
        val late = VideoLateness()
        late.arrived(1_000_000, 500_000)
        late.arrived(1_033_000, 733_000)
        late.arrived(1_066_000, 570_000)
        late.decoded(20_000); late.decoded(45_000); late.decoded(-1)
        late.heard(100); late.heard(1000); late.heard(1020)
        late.replied(35); late.replied(20)
        val seen = Part(200, 45, 900, 35)
        assertEquals(VideoLateness.Report(seen), late.take())
        assertEquals(VideoLateness.Report(Part(), seen), late.take())
        repeat(57) { late.take() }
        assertEquals(seen, late.take().worst)
        assertEquals(Part(), late.take().worst)
        late.arrived(0, 90_000_000) // The phone's clock began again.
        assertEquals(0L, late.take().now.linkMs)
    }
}
