package org.crazyromteam.maetplayer

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Leaves room for the artwork in landscape and when accessibility text is enlarged. */
class AdaptivePanelScrollView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ScrollView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availableHeight = (resources.configuration.screenHeightDp * resources.displayMetrics.density * 0.38f).toInt()
        val parentLimit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) availableHeight
            else MeasureSpec.getSize(heightMeasureSpec)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(minOf(availableHeight, parentLimit), MeasureSpec.AT_MOST))
    }
}
