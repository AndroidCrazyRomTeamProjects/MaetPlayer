package org.crazyromteam.maetplayer

import android.app.Activity
import android.widget.Button
import android.widget.TextView

internal enum class EditorTool(val label: Int, val panel: Int, val legacyTab: Int) {
    COLOR_SWITCH(R.string.editor_color_switch, R.id.panelColorSwitch, R.id.tabColorSwitch),
    ICONS(R.string.editor_icons_text, R.id.panelIcons, R.id.tabIcons),
    DRAW(R.string.editor_draw_fill, R.id.panelDraw, R.id.tabDraw),
    ADJUST(R.string.editor_adjust, R.id.panelAdjust, R.id.tabAdjust),
    TRANSFORM(R.string.editor_transform, R.id.panelTransform, R.id.tabTransform),
    PAN(R.string.editor_inspect, R.id.panelPan, R.id.tabPan)
}

/** Activities own navigation and menus; the editor supplies document actions and state. */
internal interface EditorChrome {
    var documentTitle: String
    var documentSubtitle: String
    fun bindActions(undo: () -> Unit, redo: () -> Unit, open: () -> Unit, export: () -> Unit)
    fun bindTools(onSelected: (EditorTool) -> Unit)
    fun selectTool(tool: EditorTool)
    fun setHistoryEnabled(undo: Boolean, redo: Boolean)
}

/** The API 21–27 screen keeps framework controls and DeviceDefault styling. */
internal class DeviceEditorChrome(private val activity: Activity) : EditorChrome {
    override var documentTitle: String
        get() = activity.findViewById<TextView>(R.id.editorTitle).text.toString()
        set(value) { activity.findViewById<TextView>(R.id.editorTitle).text = value }
    override var documentSubtitle: String
        get() = activity.findViewById<TextView>(R.id.editorSubtitle).text.toString()
        set(value) { activity.findViewById<TextView>(R.id.editorSubtitle).text = value }

    override fun bindActions(undo: () -> Unit, redo: () -> Unit, open: () -> Unit, export: () -> Unit) {
        activity.findViewById<android.view.View>(R.id.btnEditorBack).setOnClickListener { activity.finish() }
        activity.findViewById<android.view.View>(R.id.btnUndo).setOnClickListener { undo() }
        activity.findViewById<android.view.View>(R.id.btnRedo).setOnClickListener { redo() }
        activity.findViewById<Button>(R.id.btnSourceMenu).setOnClickListener { open() }
        activity.findViewById<Button>(R.id.btnExportSpi).setOnClickListener { export() }
        activity.findViewById<android.view.View>(R.id.btnEditorMenu).setOnClickListener { anchor ->
            android.widget.PopupMenu(activity, anchor).apply {
                menu.add(R.string.action_open).setOnMenuItemClickListener { open(); true }
                menu.add(R.string.editor_encode_spi).setOnMenuItemClickListener { export(); true }
                show()
            }
        }
    }

    override fun bindTools(onSelected: (EditorTool) -> Unit) {
        EditorTool.entries.forEach { tool ->
            activity.findViewById<Button>(tool.legacyTab).setOnClickListener { onSelected(tool) }
        }
    }
    override fun selectTool(tool: EditorTool) {
        EditorTool.entries.forEach { candidate ->
            activity.findViewById<Button>(candidate.legacyTab).apply {
                isSelected = candidate == tool
                setTextColor(OneUiAppearance.color(activity, if (isSelected) android.R.attr.colorAccent
                    else android.R.attr.textColorSecondary))
            }
        }
    }
    override fun setHistoryEnabled(undo: Boolean, redo: Boolean) {
        activity.findViewById<android.view.View>(R.id.btnUndo).isEnabled = undo
        activity.findViewById<android.view.View>(R.id.btnRedo).isEnabled = redo
    }
}
