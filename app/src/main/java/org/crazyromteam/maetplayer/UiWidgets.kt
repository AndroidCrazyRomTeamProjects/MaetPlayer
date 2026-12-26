package org.crazyromteam.maetplayer

import android.content.Context
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.Switch
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.SwitchCompat

internal object UiWidgets {
    fun editText(context: Context): EditText =
        if (OneUiAppearance.isOneUi) AppCompatEditText(context) else EditText(context)
    fun checkBox(context: Context): CheckBox =
        if (OneUiAppearance.isOneUi) AppCompatCheckBox(context) else CheckBox(context)
    fun switch(context: Context): CompoundButton =
        if (OneUiAppearance.isOneUi) SwitchCompat(context) else Switch(context)

}
