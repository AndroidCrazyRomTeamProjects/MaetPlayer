package org.crazyromteam.maetplayer

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.view.View

/** Shared dialog actions with the widget implementation selected by the activity's UI path. */
internal class UiDialogBuilder(private val context: Context) {
    private var title: CharSequence? = null
    private var content: View? = null
    private var items: Array<out CharSequence>? = null
    private var itemClick: DialogInterface.OnClickListener? = null
    private var checkedItem: Int? = null
    private val buttons = mutableMapOf<Int, Pair<CharSequence, DialogInterface.OnClickListener?>>()

    fun setTitle(text: CharSequence) = apply { title = text }
    fun setTitle(resource: Int) = setTitle(context.getText(resource))
    fun setView(view: View) = apply { content = view }
    fun setItems(labels: Array<out CharSequence>, listener: DialogInterface.OnClickListener) = apply {
        items = labels; itemClick = listener; checkedItem = null
    }
    fun setSingleChoiceItems(labels: Array<out CharSequence>, checked: Int,
        listener: DialogInterface.OnClickListener) = apply {
        items = labels; itemClick = listener; checkedItem = checked
    }
    fun setPositiveButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        buttons[DialogInterface.BUTTON_POSITIVE] = text to listener
    }
    fun setNegativeButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        buttons[DialogInterface.BUTTON_NEGATIVE] = text to listener
    }
    fun setNegativeButton(resource: Int, listener: DialogInterface.OnClickListener?) =
        setNegativeButton(context.getText(resource), listener)
    fun setNeutralButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        buttons[DialogInterface.BUTTON_NEUTRAL] = text to listener
    }

    fun create(): Dialog {
        if (OneUiAppearance.isOneUi) {
            return androidx.appcompat.app.AlertDialog.Builder(context).apply {
                setTitle(title)
                content?.let { setView(it) }
                items?.let { labels ->
                    checkedItem?.let { setSingleChoiceItems(labels, it, itemClick) }
                        ?: setItems(labels, itemClick)
                }
                buttons[DialogInterface.BUTTON_POSITIVE]?.let { setPositiveButton(it.first, it.second) }
                buttons[DialogInterface.BUTTON_NEGATIVE]?.let { setNegativeButton(it.first, it.second) }
                buttons[DialogInterface.BUTTON_NEUTRAL]?.let { setNeutralButton(it.first, it.second) }
            }.create()
        }
        return android.app.AlertDialog.Builder(context).apply {
            setTitle(title)
            content?.let { setView(it) }
            items?.let { labels ->
                checkedItem?.let { setSingleChoiceItems(labels, it, itemClick) }
                    ?: setItems(labels, itemClick)
            }
            buttons[DialogInterface.BUTTON_POSITIVE]?.let { setPositiveButton(it.first, it.second) }
            buttons[DialogInterface.BUTTON_NEGATIVE]?.let { setNegativeButton(it.first, it.second) }
            buttons[DialogInterface.BUTTON_NEUTRAL]?.let { setNeutralButton(it.first, it.second) }
        }.create()
    }

    fun show(): Dialog = create().also { it.show() }
}
