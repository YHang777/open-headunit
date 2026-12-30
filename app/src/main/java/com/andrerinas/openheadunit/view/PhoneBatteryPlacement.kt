package com.andrerinas.openheadunit.view

import com.andrerinas.openheadunit.utils.DisplayLayoutPolicy
import com.andrerinas.openheadunit.utils.DisplayLayoutPolicy.Layout

/**
 * Where the phone's battery goes. Android Auto draws its bar inside the video, so the place is worked out
 * from the layout it picks for this screen, in its own dp, and scaled to the screen.
 */
object PhoneBatteryPlacement {
    const val OFF = 0
    const val AUTOMATIC = 1
    const val TOP_LEFT = 2
    const val TOP_RIGHT = 3
    const val BOTTOM_RIGHT = 4
    const val DEFAULT = AUTOMATIC

    // Android Auto's bottom bar: just past the battery and signal icons, on their centre line.
    private const val ICON_EDGE_DP = 107f
    private const val ICON_CENTRE_FROM_BOTTOM_DP = 53f
    // Its bar down the driver's side has icons to 90 dp, the clock to 120 dp and apps from 242 dp: just below the clock.
    private const val RAIL_CENTRE_DP = 38f
    private const val RAIL_CENTRE_FROM_TOP_DP = 146f
    private const val CORNER_EDGE_DP = 16f
    private const val CORNER_CENTRE_DP = 24f
    const val WIDTH_DP = 46f
    const val HEIGHT_DP = 23f

    fun sanitize(value: Int): Int = if (value in OFF..BOTTOM_RIGHT) value else DEFAULT

    /** [edge] is the distance to the nearer side, [centre] to the top or bottom, all in px. */
    data class Spot(val right: Boolean, val bottom: Boolean, val edge: Int, val centre: Int, val width: Int, val height: Int)

    /** Screen px per Android Auto dp, or 0 while the session has no picture size yet. */
    fun pxPerDp(screenWidth: Int, pictureWidth: Int, dpi: Int): Float =
        if (screenWidth <= 0 || pictureWidth <= 0 || dpi <= 0) 0f
        else dpi / 160f * screenWidth / pictureWidth

    /** Whether Android Auto has its bar down the driver's side rather than along the bottom. */
    fun hasRail(pictureWidth: Int, pictureHeight: Int, dpi: Int): Boolean =
        pictureWidth > 0 && pictureHeight > 0 && dpi > 0 &&
            DisplayLayoutPolicy.layoutOf(pictureWidth, pictureHeight, dpi).let { it == Layout.WIDESCREEN || it == Layout.VERTICAL_RAIL }

    fun spot(position: Int, pxPerDp: Float, mirrored: Boolean, rail: Boolean, driverRight: Boolean): Spot? {
        if (position == OFF || pxPerDp <= 0f) return null
        val cornerRight = position != TOP_LEFT
        // A corner on the bar's side would cover its icons, so that goes to the bar's free place too.
        val onRail = rail && (position == AUTOMATIC || cornerRight == driverRight)
        val beside = position == AUTOMATIC && !onRail
        val right = if (onRail) driverRight else !beside && cornerRight
        val edge = when { onRail -> RAIL_CENTRE_DP - WIDTH_DP / 2; beside -> ICON_EDGE_DP; else -> CORNER_EDGE_DP }
        val centre = when { onRail -> RAIL_CENTRE_FROM_TOP_DP; beside -> ICON_CENTRE_FROM_BOTTOM_DP; else -> CORNER_CENTRE_DP }
        return Spot(
            right = right != mirrored,
            bottom = !onRail && (beside || position == BOTTOM_RIGHT),
            edge = (edge * pxPerDp).toInt(),
            centre = (centre * pxPerDp).toInt(),
            width = (WIDTH_DP * pxPerDp).toInt(),
            height = (HEIGHT_DP * pxPerDp).toInt()
        )
    }
}
