package org.crazyromteam.maetplayer

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Uses generated pixels so scrolling can be checked without Samsung's codec. */
@RunWith(AndroidJUnit4::class)
class LibraryGridTest {
    @Test
    fun scrollingFilesKeepsPreviewPinnedAndSelectionSurvivesRecycling() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = if (Build.VERSION.SDK_INT >= 28) "MainActivity" else "DevicePlayerActivity"
        val activity = instrumentation.startActivitySync(Intent().setClassName(context.packageName,
            "${context.packageName}.$name").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val thumbnails = SpiThumbnailLoader { Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888) }
        try {
            val grid = activity.findViewById<RecyclerView>(R.id.fileListContainer)
            val preview = activity.findViewById<View>(R.id.previewSection)
            val adapter = SpiFileAdapter(thumbnails) {}
            val files = (0 until 80).map { File(context.cacheDir, "grid-fixture-$it.spi") }
            val ready = CountDownLatch(1)
            val before = IntArray(2)
            var previewHeight = 0
            instrumentation.runOnMainSync {
                activity.findViewById<View>(R.id.libraryEmptyView).visibility = View.GONE
                grid.visibility = View.VISIBLE
                grid.itemAnimator = null
                grid.adapter = adapter
                adapter.select(files.first())
                adapter.submitFiles(files) { ready.countDown() }
            }
            assertTrue("Grid items were committed", ready.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            fun afterLayout(action: () -> Unit) {
                val done = CountDownLatch(1)
                var failure: Throwable? = null
                val deadline = android.os.SystemClock.uptimeMillis() + 5000
                instrumentation.runOnMainSync {
                    grid.postOnAnimation(object : Runnable {
                        override fun run() {
                            val ready = preview.height > 0 && grid.height > 0 &&
                                !preview.isLayoutRequested && !grid.isLayoutRequested &&
                                grid.findViewHolderForAdapterPosition(0) != null
                            if (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
                                grid.postOnAnimation(this)
                                return
                            }
                            try {
                                assertTrue("Preview and grid cells finished measuring", ready)
                                action()
                            } catch (error: Throwable) { failure = error }
                            finally { done.countDown() }
                        }
                    })
                }
                assertTrue("Grid laid out", done.await(6, TimeUnit.SECONDS))
                failure?.let { throw it }
                instrumentation.waitForIdleSync()
            }
            afterLayout {
                preview.getLocationOnScreen(before)
                previewHeight = preview.height
                assertTrue("Preview and file grid have room", previewHeight > 0 && grid.height > 0)
                grid.scrollBy(0, 100000)
            }
            instrumentation.runOnMainSync {
                assertTrue("The file grid scrolled", grid.computeVerticalScrollOffset() > 0)
                assertFalse("The grid cannot scroll its ancestors", grid.isNestedScrollingEnabled)
                val after = IntArray(2)
                preview.getLocationOnScreen(after)
                assertArrayEquals("Preview position stays fixed", before, after)
                assertEquals("Preview height stays fixed", previewHeight, preview.height)
                grid.scrollToPosition(0)
            }
            afterLayout {
                assertTrue("Selected file remains highlighted after recycling",
                    grid.findViewHolderForAdapterPosition(0)?.itemView?.isSelected == true)
            }
        } finally {
            instrumentation.runOnMainSync { thumbnails.close(); activity.finish() }
        }
    }
}
