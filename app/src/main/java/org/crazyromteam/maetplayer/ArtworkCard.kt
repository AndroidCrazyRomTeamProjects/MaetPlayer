package org.crazyromteam.maetplayer

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout

/** File rows can be rendered by both platform and OneUI activity hosts. */
internal class ArtworkCard(context: Context) : FrameLayout(context) {
    private var fill = OneUiAppearance.color(context, androidx.appcompat.R.attr.colorBackgroundFloating)
    var radius = 0f
        set(value) { field = value; updateBackground() }
    var strokeColor = 0
        set(value) { field = value; updateBackground() }
    var strokeWidth = 0
        set(value) { field = value; updateBackground() }
    var cardElevation: Float
        get() = elevation
        set(value) { elevation = value }
    fun setCardBackgroundColor(color: Int) { fill = color; updateBackground() }
    private fun updateBackground() {
        background = GradientDrawable().apply {
            cornerRadius = if (OneUiAppearance.isOneUi) radius else 0f
            setColor(fill)
            setStroke(strokeWidth, strokeColor)
        }
        val out = android.util.TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true) && out.resourceId != 0) {
            super.setForeground(context.getDrawable(out.resourceId))
        }
    }
}
