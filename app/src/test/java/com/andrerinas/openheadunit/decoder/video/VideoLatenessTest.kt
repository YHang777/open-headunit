package com.andrerinas.openheadunit.decoder.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLatenessTest {
    @Test fun `each part is told by its worst frame, and only once`() {
        val late = VideoLateness()
        late.arrived(1_000_000, 500_000)
        late.arrived(1_033_000, 733_000)
        late.arrived(1_066_000, 570_000)
        late.decoded(20_000); late.decoded(45_000); late.decoded(-1)
        assertEquals(VideoLateness.Report(200, 45), late.take())
        assertEquals(VideoLateness.Report(null, null), late.take())
        late.arrived(0, 90_000_000) // The phone's clock began again.
        assertEquals(0L, late.take().linkMs)
    }
}
