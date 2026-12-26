package org.crazyromteam.maetplayer

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.Button
import android.util.TypedValue
import androidx.appcompat.app.AppCompatDelegate

/** Shared appearance preference; OneUITheme supplies the Samsung widget styles. */
internal object OneUiAppearance {
    @get:androidx.annotation.ChecksSdkIntAtLeast(api = 28)
    val isOneUi: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    fun apply(context: Context) {
        if (!isOneUi) return
        AppCompatDelegate.setDefaultNightMode(mode(context))
    }

    fun mode(context: Context): Int = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        .getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun setMode(context: Context, mode: Int) {
        if (!isOneUi) return
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
            .putInt("night_mode", mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun accent(context: Context): Int {
        return color(context, if (isOneUi) androidx.appcompat.R.attr.colorPrimary else android.R.attr.colorAccent)
    }

    @Suppress("DEPRECATION")
    fun color(context: Context, @androidx.annotation.AttrRes attribute: Int): Int {
        // Generated rows use the same attributes as the library's XML widgets.
        val resolvedAttribute = if (isOneUi) attribute else when (attribute) {
            androidx.appcompat.R.attr.colorBackgroundFloating -> android.R.attr.colorBackground
            androidx.appcompat.R.attr.colorButtonNormal -> android.R.attr.colorButtonNormal
            androidx.appcompat.R.attr.colorControlHighlight -> android.R.attr.colorControlHighlight
            androidx.appcompat.R.attr.colorControlNormal -> android.R.attr.colorControlNormal
            else -> attribute
        }
        val value = TypedValue()
        check(context.theme.resolveAttribute(resolvedAttribute, value, true)) { "Missing theme color attribute: $resolvedAttribute" }
        return if (value.resourceId != 0) context.resources.getColorStateList(value.resourceId).defaultColor else value.data
    }

    @Suppress("DEPRECATION")
    fun onAccent(context: Context): Int = if (isOneUi) {
        context.resources.getColorStateList(dev.oneuiproject.oneui.design.R.color.oui_des_btn_contained_primary_text).defaultColor
    } else {
        color(context, android.R.attr.textColorPrimaryInverse)
    }

    fun checkPermission(context: Context, permission: String): Int =
        context.checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())

    fun requestPermissions(activity: Activity, permissions: Array<String>, requestCode: Int) {
        if (Build.VERSION.SDK_INT >= 23) activity.requestPermissions(permissions, requestCode)
    }

    fun button(context: Context): Button = if (isOneUi) OneUiButtons.create(context) else Button(context)

}
