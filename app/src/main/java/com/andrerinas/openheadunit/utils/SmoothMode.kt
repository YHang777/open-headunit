package com.andrerinas.openheadunit.utils

/**
 * How far the picture is lightened for a slow unit. Every choice but [OFF] draws it straight to the display instead
 * of through the graphics chip. The order is what is stored. Sound is never touched.
 */
enum class SmoothMode(val label: String) {
    AUTOMATIC("Automatic"), FULL("Full picture"), LIGHTEST("Lightest (720p, 30 fps)"), OFF("Off");

    companion object {
        /** The picture as set; then fewer pixels, as motion matters more than sharpness; then half the frames too. */
        const val AS_SET = 0
        const val FEWER_PIXELS = 1
        const val FEWER_FRAMES = 2

        /** 5-second windows in one drive in which the decoder held frames up, before it counts as too slow. */
        const val SLOW_WINDOWS = 6

        fun of(value: Int): SmoothMode = values().getOrElse(value) { AUTOMATIC }

        /** Old MediaTek car units. Their decoders accept 1080p at 60 fps, but were never seen to keep it up. */
        private val WEAK_CHIPS = listOf("8163", "8227", "8127", "8321", "6580", "6735", "6737")

        fun isWeakChip(vararg names: String?): Boolean = names.any { name -> name != null && WEAK_CHIPS.any { it in name } }

        /** The first step that the decoder says it manages. [manages] is null where it cannot be asked. */
        fun claimedStep(fps: Int, weakChip: Boolean = false, manages: (width: Int, height: Int, fps: Int) -> Boolean?): Int = when {
            !(weakChip && fps > 30) && manages(1920, 1080, fps) != false -> AS_SET
            manages(1280, 720, fps) != false -> FEWER_PIXELS
            else -> FEWER_FRAMES
        }

        /** The step after a drive on [step] with a picture of [rows] rows; one that would change nothing is passed over. */
        fun stepAfter(step: Int, rows: Int, slowWindows: Int): Int = when {
            slowWindows < SLOW_WINDOWS -> step
            step == AS_SET && rows > 720 -> FEWER_PIXELS
            else -> FEWER_FRAMES
        }
    }
}
