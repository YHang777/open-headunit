package com.andrerinas.openheadunit.view

/**
 * Where the phone battery percentage goes. Android Auto draws its own icon inside the video, so
 * the position is worked out from Android Auto's layout, in its own dp, and scaled to the screen.
 */
object PhoneBatteryPlacement {
    const val OFF = 0
    const val BESIDE_ICON = 1
    const val TOP_LEFT = 2
    const val TOP_RIGHT = 3
    const val BOTTOM_RIGHT = 4
    const val DEFAULT = BESIDE_ICON

    // Android Auto's bottom bar: just past the battery and signal icons, on their centre line.
    const val ICON_EDGE_DP = 107f
    const val ICON_CENTRE_FROM_BOTTOM_DP = 53f
    private const val CORNER_EDGE_DP = 16f
    private const val CORNER_CENTRE_DP = 20f
    const val TEXT_DP = 17f

    fun sanitize(value: Int): Int = if (value in OFF..BOTTOM_RIGHT) value else DEFAULT

    /** [edge] is the distance to the nearer side, [centre] to the top or bottom, all in px. */
    data class Spot(val right: Boolean, val bottom: Boolean, val edge: Int, val centre: Int, val textPx: Float)

    /** Screen px per Android Auto dp, or 0 while the session has no picture size yet. */
    fun pxPerDp(screenWidth: Int, pictureWidth: Int, dpi: Int): Float =
        if (screenWidth <= 0 || pictureWidth <= 0 || dpi <= 0) 0f
        else dpi / 160f * screenWidth / pictureWidth

    fun spot(position: Int, pxPerDp: Float, mirrored: Boolean): Spot? {
        if (position == OFF || pxPerDp <= 0f) return null
        val beside = position == BESIDE_ICON
        val right = position == TOP_RIGHT || position == BOTTOM_RIGHT
        return Spot(
            right = right != mirrored,
            bottom = beside || position == BOTTOM_RIGHT,
            edge = ((if (beside) ICON_EDGE_DP else CORNER_EDGE_DP) * pxPerDp).toInt(),
            centre = ((if (beside) ICON_CENTRE_FROM_BOTTOM_DP else CORNER_CENTRE_DP) * pxPerDp).toInt(),
            textPx = TEXT_DP * pxPerDp
        )
    }
}
