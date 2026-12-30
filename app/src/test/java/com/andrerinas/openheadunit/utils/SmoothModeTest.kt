package com.andrerinas.openheadunit.utils

import android.app.Application
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SmoothModeTest {
    private lateinit var settings: Settings

    @Before fun fresh() {
        settings = Settings(RuntimeEnvironment.getApplication()).apply { smoothMode = SmoothMode.LIGHTEST; hudMirroring = false; viewMode = Settings.ViewMode.TEXTURE; fpsLimit = 60 }
    }

    private fun announced(resolution: Settings.Resolution, dpi: Int): HeadUnitScreenConfig.AnnouncedGeometry {
        settings.resolutionId = resolution.id
        settings.dpiPixelDensity = dpi
        val context = RuntimeEnvironment.getApplication()
        return HeadUnitScreenConfig.announceGeometry(Any(), context, context.resources.displayMetrics, settings)
    }

    @Test fun `it asks for less, and only ever lowers`() {
        assertEquals(30, settings.wantedFps)
        settings.fpsLimit = 20
        assertEquals(20, settings.wantedFps)
        settings.smoothMode = SmoothMode.OFF
        assertEquals(20, settings.wantedFps)
        settings.fpsLimit = 60
        assertEquals(60, settings.wantedFps)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `the full picture is left as it was set`() {
        settings.smoothMode = SmoothMode.FULL
        assertEquals(60, settings.wantedFps)
        assertEquals(1920, announced(Settings.Resolution._1920x1080, 240).width)
        assertEquals(Settings.ViewMode.SURFACE, settings.wantedViewMode)
    }

    @Test fun `automatic takes the first step the decoder claims, and trusts one that cannot be asked`() {
        fun upTo(pixelsPerSecond: Int) = SmoothMode.claimedStep(60) { w, h, fps -> w * h * fps <= pixelsPerSecond }
        assertEquals(SmoothMode.AS_SET, upTo(1920 * 1080 * 60))
        assertEquals(SmoothMode.FEWER_PIXELS, upTo(1920 * 1080 * 30))
        assertEquals(SmoothMode.FEWER_FRAMES, upTo(1280 * 720 * 30))
        assertEquals(SmoothMode.AS_SET, SmoothMode.claimedStep(60) { _, _, _ -> null })
    }

    @Test fun `an old chip starts at 720p with all its frames, whatever its decoder claims`() {
        assertTrue(SmoothMode.isWeakChip("mt8163", null))
        assertTrue(SmoothMode.isWeakChip("unknown", "ac8227l_demo"))
        assertFalse(SmoothMode.isWeakChip("qcom", "sm8550"))
        assertEquals(SmoothMode.FEWER_PIXELS, SmoothMode.claimedStep(60, weakChip = true) { _, _, _ -> true })
        assertEquals(SmoothMode.AS_SET, SmoothMode.claimedStep(30, weakChip = true) { _, _, _ -> true })
    }

    @Test fun `automatic steps down after a slow drive only, and forgets with a new choice`() {
        val slow = SmoothMode.SLOW_WINDOWS
        assertEquals(SmoothMode.AS_SET, SmoothMode.stepAfter(SmoothMode.AS_SET, 1080, slow - 1))
        assertEquals(SmoothMode.FEWER_PIXELS, SmoothMode.stepAfter(SmoothMode.AS_SET, 1080, slow))
        assertEquals(SmoothMode.FEWER_FRAMES, SmoothMode.stepAfter(SmoothMode.AS_SET, 720, slow))
        assertEquals(SmoothMode.FEWER_FRAMES, SmoothMode.stepAfter(SmoothMode.FEWER_PIXELS, 720, slow))
        settings.smoothMode = SmoothMode.AUTOMATIC
        settings.measuredSmoothStep = SmoothMode.FEWER_FRAMES
        assertEquals(30, settings.wantedFps)
        settings.smoothMode = SmoothMode.AUTOMATIC
        assertEquals(SmoothMode.AS_SET, settings.measuredSmoothStep)
    }

    @Test fun `it draws straight to the display unless that failed or the picture is mirrored`() {
        assertEquals(Settings.ViewMode.SURFACE, settings.wantedViewMode)
        settings.hudMirroring = true
        assertEquals(Settings.ViewMode.TEXTURE, settings.wantedViewMode)
        settings.hudMirroring = false
        settings.directDisplayFails = true
        assertEquals(Settings.ViewMode.TEXTURE, settings.wantedViewMode)
        settings.directDisplayFails = null
        settings.smoothMode = SmoothMode.OFF
        assertEquals(Settings.ViewMode.TEXTURE, settings.wantedViewMode)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun `a smaller picture keeps the layout of a density set by hand`() {
        settings.smoothMode = SmoothMode.OFF
        val full = announced(Settings.Resolution._1920x1080, 240)
        settings.smoothMode = SmoothMode.LIGHTEST
        val smooth = announced(Settings.Resolution._1920x1080, 240)
        assertEquals(1920, full.width)
        assertEquals(1280, smooth.width)
        val before = DisplayLayoutPolicy.dp(full.width, full.densityDecision.announced)
        val after = DisplayLayoutPolicy.dp(smooth.width, smooth.densityDecision.announced)
        assertTrue("$before dp became $after dp", kotlin.math.abs(before - after) <= 10)
        // One that is small enough already is left as it is.
        assertEquals(160, announced(Settings.Resolution._1280x720, 160).densityDecision.requested)
    }
}
