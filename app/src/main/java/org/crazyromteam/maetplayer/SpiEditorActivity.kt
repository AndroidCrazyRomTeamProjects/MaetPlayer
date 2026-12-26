package org.crazyromteam.maetplayer

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import com.google.android.material.tabs.TabLayout
import org.crazyromteam.maetplayer.databinding.ActivitySpiEditorBinding

/** A compact Samsung toolbar, an artwork workspace, and native SESL tool tabs. */
@androidx.annotation.RequiresApi(28)
class SpiEditorActivity : OneUiActivity() {
    companion object {
        const val EXTRA_SPI_PATH = "extra_spi_path"
        const val EXTRA_GRID_COLS = "extra_grid_cols"
        const val EXTRA_GRID_ROWS = "extra_grid_rows"
    }

    private lateinit var binding: ActivitySpiEditorBinding

    internal override fun createController(): UiController {
        binding = ActivitySpiEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.editorToolbar.apply {
            showNavigationButtonAsBack = true
            showNavigationButton = true
            setNavigationButtonTooltip(getString(R.string.action_back))
            setNavigationButtonOnClickListener { finish() }
        }
        return EditorController(this, EditorScreen())
    }

    private inner class EditorScreen : EditorChrome {
        private var canUndo = false
        private var canRedo = false
        override var documentTitle: String = getString(R.string.editor_title)
            set(value) { field = value; binding.editorToolbar.setTitle(value) }
        override var documentSubtitle: String = ""
            set(value) { field = value; binding.editorToolbar.setSubtitle(value) }

        override fun bindActions(undo: () -> Unit, redo: () -> Unit, open: () -> Unit, export: () -> Unit) {
            addMenuProvider(object : MenuProvider {
                override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
                    inflater.inflate(R.menu.editor_actions, menu)
                    onPrepareMenu(menu)
                }
                override fun onPrepareMenu(menu: Menu) {
                    menu.findItem(R.id.actionEditorUndo)?.isEnabled = canUndo
                    menu.findItem(R.id.actionEditorRedo)?.isEnabled = canRedo
                }
                override fun onMenuItemSelected(item: MenuItem): Boolean {
                    when (item.itemId) {
                        R.id.actionEditorUndo -> undo()
                        R.id.actionEditorRedo -> redo()
                        R.id.actionEditorOpen -> open()
                        R.id.actionEditorExport -> export()
                        else -> return false
                    }
                    return true
                }
            })
        }
        override fun bindTools(onSelected: (EditorTool) -> Unit) {
            binding.editorToolTabs.apply {
                seslSetSubTabStyle()
                EditorTool.entries.forEach { tool -> addTab(newTab().setText(tool.label), false) }
                addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                    override fun onTabSelected(tab: TabLayout.Tab) = onSelected(EditorTool.entries[tab.position])
                    override fun onTabUnselected(tab: TabLayout.Tab) {}
                    override fun onTabReselected(tab: TabLayout.Tab) {}
                })
            }
        }
        override fun selectTool(tool: EditorTool) {
            binding.editorActions.btnApplyColorSwitch.visibility =
                if (tool == EditorTool.COLOR_SWITCH) View.VISIBLE else View.GONE
            binding.editorActions.btnAdjustApply.visibility =
                if (tool == EditorTool.ADJUST) View.VISIBLE else View.GONE
            binding.editorToolTabs.apply {
                if (selectedTabPosition != tool.ordinal) selectTab(getTabAt(tool.ordinal))
            }
        }
        override fun setHistoryEnabled(undo: Boolean, redo: Boolean) {
            canUndo = undo
            canRedo = redo
            binding.editorToolbar.toolbar.menu.apply {
                findItem(R.id.actionEditorUndo)?.isEnabled = undo
                findItem(R.id.actionEditorRedo)?.isEnabled = redo
            }
        }
    }
}
