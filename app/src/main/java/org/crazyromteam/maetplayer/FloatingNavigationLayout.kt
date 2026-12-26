package org.crazyromteam.maetplayer

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** Centers the SESL tabs as a floating pill, with a readable width on larger displays. */
class FloatingNavigationLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = (488 * resources.displayMetrics.density).toInt()
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) maxWidth
            else minOf(MeasureSpec.getSize(widthMeasureSpec), maxWidth)
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
    }
}
