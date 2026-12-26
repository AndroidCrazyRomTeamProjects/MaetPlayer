package org.crazyromteam.maetplayer

import android.content.Context
import android.widget.Button
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.AppCompatButton

/** Loaded only by the modern UI path. */
internal object OneUiButtons {
    fun create(context: Context): Button {
        return AppCompatButton(ContextThemeWrapper(context,
            dev.oneuiproject.oneui.design.R.style.OneUI_ContainedPrimaryColorButtonTheme), null,
            androidx.appcompat.R.attr.buttonStyle)
    }
}
