package org.crazyromteam.maetplayer

import android.content.Context
import android.view.View
import android.widget.SeekBar
import androidx.appcompat.widget.SeslSeekBar

/** SESL's slider is a separate View, not a subclass of the framework SeekBar. */
internal class UiSlider(val view: View) {
    constructor(context: Context) : this(if (OneUiAppearance.isOneUi) SeslSeekBar(context) else SeekBar(context))

    var max: Int
        get() = if (view is SeekBar) view.max else (view as SeslSeekBar).max
        set(value) { if (view is SeekBar) view.max = value else (view as SeslSeekBar).max = value }
    var progress: Int
        get() = if (view is SeekBar) view.progress else (view as SeslSeekBar).progress
        set(value) { if (view is SeekBar) view.progress = value else (view as SeslSeekBar).progress = value }

    fun setOnChange(listener: (Int, Boolean) -> Unit) {
        if (view is SeekBar) view.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = listener(progress, fromUser)
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        }) else (view as SeslSeekBar).setOnSeekBarChangeListener(object : SeslSeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeslSeekBar?, progress: Int, fromUser: Boolean) = listener(progress, fromUser)
            override fun onStartTrackingTouch(bar: SeslSeekBar?) {}
            override fun onStopTrackingTouch(bar: SeslSeekBar?) {}
        })
    }
}
