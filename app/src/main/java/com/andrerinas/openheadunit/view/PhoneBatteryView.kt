package com.andrerinas.openheadunit.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import com.andrerinas.openheadunit.utils.Settings

/** The phone's battery over the projection: filled as far as it is charged, with the number inside. Touches pass through. */
@SuppressLint("ViewConstructor")
class PhoneBatteryView(context: Context, private val settings: Settings) : View(context) {
    private var level: Int? = null
    private var hiddenByHost = false
    private var covered = false
    private var placed: PhoneBatteryPlacement.Spot? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val body = RectF()

    init { visibility = GONE }

    fun show(percent: Int?) { level = percent; update() }
    fun setHiddenByHost(hidden: Boolean) { hiddenByHost = hidden; update() }
    /** While lyrics are over the whole screen, there is no bar for it to belong to. */
    fun setCovered(on: Boolean) { covered = on; update() }

    /** Safe to call often: it only touches the layout when something changed. */
    fun update() {
        val host = parent as? FrameLayout ?: return
        val percent = level
        val dpi = HeadUnitScreenConfig.densityDecision().announced
        val pictureWidth = HeadUnitScreenConfig.getNegotiatedWidth() - HeadUnitScreenConfig.getWidthMargin()
        val pictureHeight = HeadUnitScreenConfig.getNegotiatedHeight() - HeadUnitScreenConfig.getHeightMargin()
        val spot = if (percent == null || hiddenByHost || covered) null else PhoneBatteryPlacement.spot(
            settings.phoneBatteryPosition,
            PhoneBatteryPlacement.pxPerDp(host.width - host.paddingLeft - host.paddingRight, pictureWidth, dpi),
            settings.hudMirroring,
            PhoneBatteryPlacement.hasRail(pictureWidth, pictureHeight, dpi),
            settings.rightHandDrive
        )
        if (spot == null) { visibility = GONE; return }
        contentDescription = "$percent%"
        scaleX = if (settings.hudMirroring) -1f else 1f
        if (placed != spot) {
            placed = spot
            AppLog.i("Phone battery placed: $spot picture=${pictureWidth}x$pictureHeight dpi=$dpi")
            layoutParams = FrameLayout.LayoutParams(spot.width, spot.height,
                (if (spot.right) Gravity.RIGHT else Gravity.LEFT) or (if (spot.bottom) Gravity.BOTTOM else Gravity.TOP)
            ).apply {
                val outer = (spot.centre - spot.height / 2).coerceAtLeast(0)
                if (spot.right) rightMargin = spot.edge else leftMargin = spot.edge
                if (spot.bottom) bottomMargin = outer else topMargin = outer
            }
        }
        visibility = VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val percent = level ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val tip = w * 0.05f
        val round = h * 0.32f
        // The knob at the end, then the body: dark, so that it also reads on a light map.
        paint.color = EMPTY
        body.set(w - tip * 2, h * 0.33f, w, h * 0.67f)
        canvas.drawRoundRect(body, tip * 0.7f, tip * 0.7f, paint)
        body.set(0f, 0f, w - tip * 1.4f, h)
        canvas.drawRoundRect(body, round, round, paint)
        canvas.save()
        canvas.clipRect(0f, 0f, body.right * percent / 100f, h)
        paint.color = if (percent <= LOW_PERCENT) LOW else FULL
        canvas.drawRoundRect(body, round, round, paint)
        canvas.restore()
        // White on every part of it: digits of two colours cannot be read at a glance.
        number.textSize = h * 0.76f
        canvas.drawText("$percent", body.centerX(), h / 2f - (number.ascent() + number.descent()) / 2f, number)
    }

    private companion object {
        const val LOW_PERCENT = 15
        const val EMPTY = 0xFF45484E.toInt()
        const val FULL = 0xFF2E8B57.toInt()
        const val LOW = 0xFFD9383E.toInt()
    }
}
