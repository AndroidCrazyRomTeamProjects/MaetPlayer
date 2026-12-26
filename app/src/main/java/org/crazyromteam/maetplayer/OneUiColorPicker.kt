package org.crazyromteam.maetplayer

import android.content.Context
import android.graphics.Color
import androidx.picker3.app.SeslColorPickerDialog

/** Loaded only by the modern UI path. */
internal object OneUiColorPicker {
    fun show(
        context: Context,
        title: String,
        initialColor: Int,
        allowAlpha: Boolean,
        onPicked: (Int) -> Unit
    ) {
        fun opaque(color: Int) = Color.rgb(Color.red(color), Color.green(color), Color.blue(color))

        SeslColorPickerDialog(
            context,
            { color -> onPicked(if (allowAlpha) color else opaque(color)) },
            if (allowAlpha) initialColor else opaque(initialColor),
            intArrayOf(),
            allowAlpha
        ).apply {
            setTitle(title)
            setTransparencyControlEnabled(allowAlpha)
            show()
        }
    }
}
