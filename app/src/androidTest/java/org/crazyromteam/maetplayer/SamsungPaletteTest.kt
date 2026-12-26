package org.crazyromteam.maetplayer

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in device check: inheriting OneUITheme alone does not prove palette registration. */
@RunWith(AndroidJUnit4::class)
class SamsungPaletteTest {
    @Test
    fun installedAppReceivesSamsungPaletteOverlay() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifySamsungPalette") == "true")
        assumeTrue(Build.MANUFACTURER.equals("samsung", ignoreCase = true) && Build.VERSION.SDK_INT >= 31)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val frameworkOverlays = shell("cmd overlay list --user current android")
        assertTrue("Enable Samsung Colour palette before running this opt-in check.\n$frameworkOverlays",
            frameworkOverlays.lineSequence().any { it.trim() == "[x] android:SemWT_G_MonetPalette" })

        val packageName = context.packageName
        val appOverlays = shell("cmd overlay list --user current $packageName")
        assertTrue("Samsung has not registered an enabled palette overlay for $packageName.\n$appOverlays",
            appOverlays.lineSequence().any { it.trim() == "[x] android:SemWT_$packageName" })

        // Compare with the overlay manager, not a second instance of the same app theme.
        val lookup = shell("cmd overlay lookup --user current $packageName $packageName:color/sesl_primary_color_light")
        val hex = Regex("#[0-9a-fA-F]{8}").findAll(lookup).lastOrNull()?.value
        assertTrue("Overlay manager did not resolve the SESL primary color: $lookup", hex != null)
        val expected = hex!!.substring(1).toLong(16).toInt()
        @Suppress("DEPRECATION")
        val actual = context.resources.getColor(androidx.appcompat.R.color.sesl_primary_color_light)
        assertEquals("App resources must receive Samsung's registered palette color", expected, actual)
    }

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }
}
