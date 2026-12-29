package com.andrerinas.openheadunit.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import com.andrerinas.openheadunit.utils.Settings

/** The phone's battery percentage over the projection. Not clickable, so touches pass through. */
@SuppressLint("ViewConstructor")
class PhoneBatteryView(context: Context, private val settings: Settings) : TextView(context) {
    private var level: Int? = null
    private var hiddenByHost = false
    private var logged: PhoneBatteryPlacement.Spot? = null

    init {
        setTextColor(Color.WHITE)
        setShadowLayer(4f, 0f, 1f, Color.BLACK)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }

    fun show(percent: Int?) { level = percent; update() }
    fun setHiddenByHost(hidden: Boolean) { hiddenByHost = hidden; update() }

    /** Safe to call often: it only touches the layout when something changed. */
    fun update() {
        val host = parent as? FrameLayout ?: return
        val percent = level
        val spot = if (percent == null || hiddenByHost) null else PhoneBatteryPlacement.spot(
            settings.phoneBatteryPosition,
            PhoneBatteryPlacement.pxPerDp(
                host.width - host.paddingLeft - host.paddingRight,
                HeadUnitScreenConfig.getNegotiatedWidth() - HeadUnitScreenConfig.getWidthMargin(),
                HeadUnitScreenConfig.densityDecision().announced
            ),
            settings.hudMirroring
        )
        if (spot == null) { visibility = View.GONE; return }
        text = "$percent%"
        setTextColor(if (percent!! <= LOW_PERCENT) Color.rgb(255, 110, 100) else Color.WHITE)
        scaleX = if (settings.hudMirroring) -1f else 1f
        if (logged != spot) {
            logged = spot
            AppLog.i("Phone battery percentage placed: $spot dpi=${HeadUnitScreenConfig.densityDecision().announced}")
            setTextSize(TypedValue.COMPLEX_UNIT_PX, spot.textPx)
            val high = (spot.textPx * 1.5f).toInt()
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, high,
                (if (spot.right) Gravity.RIGHT else Gravity.LEFT) or (if (spot.bottom) Gravity.BOTTOM else Gravity.TOP)
            ).apply {
                val outer = (spot.centre - high / 2).coerceAtLeast(0)
                if (spot.right) rightMargin = spot.edge else leftMargin = spot.edge
                if (spot.bottom) bottomMargin = outer else topMargin = outer
            }
        }
        visibility = View.VISIBLE
    }

    private companion object { const val LOW_PERCENT = 15 }
}
