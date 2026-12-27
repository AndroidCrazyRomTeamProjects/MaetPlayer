package org.crazyromteam.maetplayer

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.view.View
import android.util.TypedValue
import androidx.appcompat.widget.AppCompatButton
import dev.oneuiproject.oneui.layout.ToolbarLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Catches missing runtime helpers and theme attributes that compilation cannot validate. */
@RunWith(AndroidJUnit4::class)
class UiStartupTest {
    @Test
    fun playerAndEditorInflateForTheDeviceVersion() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

        fun launch(name: String): Activity = instrumentation.startActivitySync(
            Intent().setClassName(context.packageName, "${context.packageName}.$name")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ).also { instrumentation.waitForIdleSync() }

        val player = launch(if (modern) "MainActivity" else "DevicePlayerActivity")
        try {
            assertNotNull(player.findViewById<View>(R.id.fileListContainer))
            assertNotNull(player.findViewById<View>(R.id.btnOpenEditor))
            // Preview is part of Library. The Editor tab opens a separate activity.
            assertEquals(player.findViewById<View>(R.id.librarySection),
                player.findViewById<View>(R.id.previewSection).parent)
            if (modern) {
                assertTrue(player.findViewById<View>(R.id.customSpiPath) is AppCompatButton)
                val expectedTheme = androidx.appcompat.view.ContextThemeWrapper(player,
                    dev.oneuiproject.oneui.design.R.style.OneUITheme)
                for (attribute in intArrayOf(androidx.appcompat.R.attr.colorPrimary,
                    androidx.appcompat.R.attr.colorPrimaryDark,
                    androidx.appcompat.R.attr.colorAccent,
                    androidx.appcompat.R.attr.colorControlActivated,
                    androidx.appcompat.R.attr.colorBackgroundFloating,
                    androidx.appcompat.R.attr.colorButtonNormal)) {
                    assertEquals("Theme must inherit SESL attribute $attribute",
                        themeColor(expectedTheme, attribute), themeColor(player, attribute))
                }
                for (attribute in intArrayOf(androidx.appcompat.R.attr.buttonStyle,
                    androidx.appcompat.R.attr.seekBarStyle)) {
                    val actual = TypedValue()
                    val expected = TypedValue()
                    assertTrue(player.theme.resolveAttribute(attribute, actual, true))
                    assertTrue(expectedTheme.theme.resolveAttribute(attribute, expected, true))
                    assertEquals("Widget must use SESL style $attribute", expected.resourceId, actual.resourceId)
                }
                @Suppress("DEPRECATION")
                val appInfo = player.packageManager.getApplicationInfo(player.packageName,
                    android.content.pm.PackageManager.GET_META_DATA)
                assertEquals("theming_meta_maetplayer", appInfo.metaData.getString("theming-meta"))
                assertEquals("Companion XML reference must match the metadata filename",
                    R.xml.theming_meta_maetplayer, appInfo.metaData.getInt("theming-meta-xml"))
                val metadata = player.resources.getXml(R.xml.theming_meta_maetplayer)
                var includesSesl = false
                while (metadata.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (metadata.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && metadata.name == "Include")
                        includesSesl = includesSesl || metadata.getAttributeValue(null, "RefName") == "SESL"
                    metadata.next()
                }
                metadata.close()
                assertTrue("Samsung palette metadata must include SESL", includesSesl)
                instrumentation.runOnMainSync {
                    val toolbar = player.findViewById<ToolbarLayout>(R.id.toolbarLayout)
                    val navigation = player.findViewById<BottomNavigationView>(R.id.bottomNavigation)
                    val accent = themeColor(player, androidx.appcompat.R.attr.colorControlActivated)
                    val checked = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_checked)
                    for (colors in listOf(navigation.itemIconTintList, navigation.itemTextColor)) {
                        assertEquals(accent, colors?.getColorForState(checked, 0))
                        assertEquals(themeColor(player, android.R.attr.textColorPrimary), colors?.defaultColor)
                    }
                    assertTrue("Primary destinations must not overflow", !navigation.seslHasOverflowButton())
                    for (id in intArrayOf(R.id.navLibrary, R.id.navEditor, R.id.navTools, R.id.navSettings)) {
                        assertNotNull(navigation.menu.findItem(id)?.icon)
                        assertTrue("Missing visible destination ${player.resources.getResourceEntryName(id)}",
                            navigation.findViewById<View>(id)?.getGlobalVisibleRect(android.graphics.Rect()) == true)
                    }
                    assertTrue("Floating tabs must be visible below the expanded header",
                        navigation.getGlobalVisibleRect(android.graphics.Rect()))
                    renderLayout(player, "oneui-library")
                    toolbar.toolbar.menu.performIdentifierAction(R.id.actionSearch, 0)
                    assertTrue(toolbar.isSearchMode)
                    toolbar.endSearchMode()
                }
            }
            fun selectTab(id: Int) {
                assertTrue(player.findViewById<View>(id).performClick())
            }
            instrumentation.runOnMainSync {
                selectTab(R.id.navTools)
                assertTrue(player.findViewById<View>(R.id.btnBatchConvert).isShown)
                assertEquals(View.GONE, player.findViewById<View>(R.id.settingsSection).visibility)
                selectTab(R.id.navSettings)
                assertEquals(View.GONE, player.findViewById<View>(R.id.toolsSection).visibility)
                assertTrue(player.findViewById<View>(R.id.btnStorageAccess).isShown)
                assertEquals(modern, player.findViewById<View>(R.id.btnAppearance).isShown)
                val toggle = player.findViewById<android.widget.CompoundButton>(R.id.switchThumbnailBlackTransparent)
                assertEquals(modern, toggle is androidx.appcompat.widget.SwitchCompat)
                val initial = toggle.isChecked
                try {
                    player.findViewById<View>(R.id.thumbnailRow).performClick()
                    assertEquals(!initial, toggle.isChecked)
                    assertEquals(!initial, player.getSharedPreferences("library", 0)
                        .getBoolean("thumbnail_black_transparent", initial))
                } finally {
                    toggle.isChecked = initial
                }
            }
            val editorName = "${context.packageName}.${if (modern) "SpiEditorActivity" else "DeviceEditorActivity"}"
            val monitor = instrumentation.addMonitor(editorName, null, false)
            try {
                instrumentation.runOnMainSync {
                    selectTab(R.id.navEditor)
                }
                val openedEditor = instrumentation.waitForMonitorWithTimeout(monitor, 5000)
                assertNotNull("Editor tab must open the editor", openedEditor)
                instrumentation.waitForIdleSync()
                assertNotNull(openedEditor.findViewById<View>(R.id.editorCanvas))
                instrumentation.runOnMainSync { openedEditor.finish() }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        } finally {
            instrumentation.runOnMainSync { player.finish() }
        }

        val editor = launch(if (modern) "SpiEditorActivity" else "DeviceEditorActivity")
        try {
            assertNotNull(editor.findViewById<View>(R.id.editorCanvas))
            if (modern) {
                val toolbar = editor.findViewById<ToolbarLayout>(R.id.editorToolbar)
                assertNotNull(toolbar.toolbar.menu.findItem(R.id.actionEditorExport))
                assertTrue(toolbar.showNavigationButtonAsBack)
            } else assertNotNull(editor.findViewById<View>(R.id.btnExportSpi))
            val hint = editor.findViewById<android.widget.TextView>(R.id.floatingHintText)
            assertEquals(themeColor(editor, if (modern) android.R.attr.textColorSecondary
                else android.R.attr.textColorPrimary), hint.currentTextColor)
            val pill = editor.findViewById<View>(R.id.floatingStatusPill)
            val pillColor = (pill.background as android.graphics.drawable.ColorDrawable).color
            assertEquals(themeColor(editor, if (modern) androidx.appcompat.R.attr.colorBackgroundFloating
                else android.R.attr.colorBackground), pillColor)
            if (modern) {
                val action = editor.findViewById<android.widget.Button>(R.id.btnApplyColorSwitch)
                assertEquals(action.currentTextColor, OneUiAppearance.onAccent(editor))
                for (id in intArrayOf(R.id.seekTolerance, R.id.seekOverlayScale, R.id.seekOverlayAlpha,
                    R.id.seekOverlayRotate, R.id.seekBrushSize, R.id.seekHue, R.id.seekSat, R.id.seekBright)) {
                    assertTrue("Editor must use Samsung's slider, not AppCompatSeekBar",
                        editor.findViewById<View>(id) is androidx.appcompat.widget.SeslSeekBar)
                }
                instrumentation.runOnMainSync {
                    val tabs = editor.findViewById<com.google.android.material.tabs.TabLayout>(R.id.editorToolTabs)
                    assertEquals(6, tabs.tabCount)
                    assertTrue("Tool navigation must remain on screen",
                        tabs.getGlobalVisibleRect(android.graphics.Rect()))
                    val canvas = editor.findViewById<View>(R.id.editorCanvas)
                    assertTrue("Workspace must leave room for the artwork", canvas.width > 0 && canvas.height > 0)
                    assertTrue("Primary action must remain visible outside the scrolling settings",
                        action.getGlobalVisibleRect(android.graphics.Rect()))
                    renderLayout(editor, "oneui-editor")
                    tabs.selectTab(tabs.getTabAt(2))
                    assertEquals(View.VISIBLE, editor.findViewById<View>(R.id.panelDraw).visibility)
                    tabs.selectTab(tabs.getTabAt(0))
                    assertEquals(View.VISIBLE, editor.findViewById<View>(R.id.panelColorSwitch).visibility)
                    assertTrue(UiWidgets.switch(editor) is androidx.appcompat.widget.SwitchCompat)
                    assertTrue(UiWidgets.editText(editor) is androidx.appcompat.widget.AppCompatEditText)
                    assertTrue(UiSlider(editor).view is androidx.appcompat.widget.SeslSeekBar)
                    val dialog = UiDialogBuilder(editor).setTitle(R.string.appearance_heading)
                        .setNegativeButton(android.R.string.cancel, null).create()
                    assertTrue(dialog is androidx.appcompat.app.AlertDialog)
                    dialog.show()
                    dialog.dismiss()
                }
                instrumentation.runOnMainSync {
                    editor.findViewById<com.google.android.material.tabs.TabLayout>(R.id.editorToolTabs)
                        .selectTab(editor.findViewById<com.google.android.material.tabs.TabLayout>(R.id.editorToolTabs).getTabAt(4))
                    editor.findViewById<View>(R.id.btnRotateR).performClick()
                }
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    val menu = editor.findViewById<ToolbarLayout>(R.id.editorToolbar).toolbar.menu
                    assertTrue("Editing must enable the toolbar Undo action", menu.findItem(R.id.actionEditorUndo).isEnabled)
                    menu.performIdentifierAction(R.id.actionEditorUndo, 0)
                }
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    assertTrue("Undo must enable the toolbar Redo action",
                        editor.findViewById<ToolbarLayout>(R.id.editorToolbar).toolbar.menu
                            .findItem(R.id.actionEditorRedo).isEnabled)
                }
            }
        } finally {
            instrumentation.runOnMainSync { editor.finish() }
        }
    }

    private fun themeColor(context: android.content.Context, attribute: Int): Int {
        val value = TypedValue()
        assertTrue(context.theme.resolveAttribute(attribute, value, true))
        @Suppress("DEPRECATION")
        return if (value.resourceId != 0) context.resources.getColorStateList(value.resourceId).defaultColor else value.data
    }

    /** Renders only our app's measured views, allowing layout review while the phone is locked. */
    private fun renderLayout(activity: Activity, name: String) {
        val view = activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        java.io.File(activity.cacheDir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
