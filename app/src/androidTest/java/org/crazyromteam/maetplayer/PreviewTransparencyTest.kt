package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreviewTransparencyTest {
    @Test
    fun samsungBatteryThumbnailsOnLightSurface() {
        val files = listOf("battery_error.spi", "battery_low.spi").map { File("/system/media", it) }
        org.junit.Assume.assumeTrue(files.all { it.canRead() })
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val decoder = MaetDecoder()
        val loader = SpiThumbnailLoader { decoder.decodeSpiToBitmap(it.absolutePath) }
        val rendered = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
        try {
            rendered.eraseColor(Color.WHITE)
            val canvas = Canvas(rendered)
            for ((column, file) in files.withIndex()) {
                for (keyed in listOf(false, true)) {
                    val done = CountDownLatch(1)
                    var result: Bitmap? = null
                    loader.treatBlackAsTransparent = keyed
                    loader.load(file) { result = it; done.countDown() }
                    assertTrue(done.await(10, TimeUnit.SECONDS))
                    val image = requireNotNull(result)
                    if (keyed) {
                        assertEquals(0, Color.alpha(image.getPixel(0, 0)))
                        assertTrue("Artwork remains visible", (0 until image.height).any { y ->
                            Color.alpha(image.getPixel(image.width / 2, y)) > 0
                        })
                    }
                    val left = column * 320
                    val top = if (keyed) 160 else 0
                    val target = android.graphics.RectF(left.toFloat(), top.toFloat(), left + 320f, top + 160f)
                    val matrix = android.graphics.Matrix()
                    matrix.setRectToRect(android.graphics.RectF(0f, 0f, image.width.toFloat(), image.height.toFloat()),
                        target, android.graphics.Matrix.ScaleToFit.CENTER)
                    canvas.drawBitmap(image, matrix, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                }
            }
            File(context.cacheDir, "battery-thumbnails.png").outputStream().use {
                rendered.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            loader.close()
            rendered.recycle()
        }
    }

    @Test
    fun spiBitmapDecodingPreservesAlphaAndOpaqueBlack() {
        val source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.TRANSPARENT)
        for (y in 16 until 48) for (x in 16 until 48) source.setPixel(x, y, Color.BLACK)
        try {
            val decoder = MaetDecoder()
            val bytes = decoder.encodeBitmapToSpiBytes(source)
            assumeNotNull(bytes) // The proprietary codec is available only on supported Samsung devices.
            val decoded = requireNotNull(decoder.decodeSpiBytesToBitmap(requireNotNull(bytes)))
            val frames = requireNotNull(decoder.decodeSpiBytesFrames(bytes))
            try {
                assertTrue("Preview frames were decoded", frames.isNotEmpty())
                for (bitmap in listOf(decoded) + frames) {
                    assertTrue("Decoded bitmaps support transparency", bitmap.hasAlpha())
                    assertEquals("Transparent pixels retain alpha", 0, Color.alpha(bitmap.getPixel(0, 0)))
                    assertEquals("Opaque black is artwork", Color.BLACK, bitmap.getPixel(32, 32))
                }
            } finally {
                decoded.recycle()
                frames.forEach { it.recycle() }
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun checkerboardShowsThroughTransparentPixelsButPreservesOpaqueBlack() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val source = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        val rendered = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        try {
            for (y in 0 until 32) for (x in 16 until 64) {
                source.setPixel(x, y, when (x / 16) {
                    1 -> Color.argb(128, 255, 0, 0)
                    2 -> Color.BLACK
                    else -> Color.GREEN
                })
            }
            instrumentation.runOnMainSync {
                val context = android.view.ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_MaetPlayer)
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = TransparencyBackground(this)
                    setImageBitmap(source)
                    measure(View.MeasureSpec.makeMeasureSpec(256, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(256, View.MeasureSpec.EXACTLY))
                    layout(0, 0, 256, 256)
                }
                rendered.eraseColor(Color.MAGENTA)
                image.draw(Canvas(rendered))
                assertEquals("Letterboxing keeps the surrounding surface", Color.MAGENTA, rendered.getPixel(8, 8))
                val backgroundColors = mutableSetOf<Int>()
                for (y in 80 until 144) for (x in 0 until 32) backgroundColors.add(rendered.getPixel(x, y))
                assertEquals("Transparent pixels reveal both checkerboard colors", 2, backgroundColors.size)
                assertFalse("The checkerboard covers the transparent image area", backgroundColors.contains(Color.MAGENTA))
                assertEquals("Opaque black remains black", Color.BLACK, rendered.getPixel(160, 128))
                assertEquals("Opaque color is preserved", Color.GREEN, rendered.getPixel(224, 128))
                assertEquals("The source retains its alpha", 0, Color.alpha(source.getPixel(0, 0)))
                image.setImageDrawable(null)
                rendered.eraseColor(Color.MAGENTA)
                image.draw(Canvas(rendered))
                assertEquals("Empty previews have no checkerboard", Color.MAGENTA, rendered.getPixel(128, 128))
            }
        } finally {
            source.recycle()
            rendered.recycle()
        }
    }

    @Test
    fun thumbnailSettingKeysOnlyPureBlackAndSeparatesCachedVariants() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            setPixel(10, 10, Color.BLACK)
            setPixel(20, 20, Color.rgb(1, 1, 1))
            setPixel(30, 30, Color.RED)
            setPixel(40, 40, Color.argb(128, 0, 0, 255))
        }
        val loader = SpiThumbnailLoader { source.copy(Bitmap.Config.ARGB_8888, true) }
        val file = File(context.cacheDir, "thumbnail-alpha-fixture.spi")
        fun load(): Bitmap {
            val done = CountDownLatch(1)
            var result: Bitmap? = null
            loader.load(file) { result = it; done.countDown() }
            assertTrue("Thumbnail decoded", done.await(5, TimeUnit.SECONDS))
            return requireNotNull(result)
        }
        try {
            val original = load()
            assertEquals(Color.BLACK, original.getPixel(10, 10))
            assertEquals(0, Color.alpha(original.getPixel(0, 0)))
            loader.treatBlackAsTransparent = true
            val transparentBlack = load()
            assertEquals(0, Color.alpha(transparentBlack.getPixel(10, 10)))
            assertEquals(Color.rgb(1, 1, 1), transparentBlack.getPixel(20, 20))
            assertEquals(Color.RED, transparentBlack.getPixel(30, 30))
            assertEquals(128, Color.alpha(transparentBlack.getPixel(40, 40)))
            assertEquals("The original artwork is unchanged", Color.BLACK, source.getPixel(10, 10))
            assertEquals("Existing thumbnails are unchanged", Color.BLACK, original.getPixel(10, 10))
            loader.treatBlackAsTransparent = false
            assertSame("Disabling the setting restores the original cached thumbnail", original, load())
        } finally {
            loader.close()
            source.recycle()
        }
    }

    @Test
    fun thumbnailSettingSurvivesReopeningThePlayer() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val preferences = context.getSharedPreferences("library", android.content.Context.MODE_PRIVATE)
        val original = preferences.getBoolean("thumbnail_black_transparent", false)
        val hadSetting = preferences.contains("thumbnail_black_transparent")
        val name = if (android.os.Build.VERSION.SDK_INT >= 28) "MainActivity" else "DevicePlayerActivity"
        fun launch() = instrumentation.startActivitySync(android.content.Intent()
            .setClassName(context.packageName, "${context.packageName}.$name")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        var activity: android.app.Activity? = null
        try {
            preferences.edit().putBoolean("thumbnail_black_transparent", false).commit()
            activity = launch()
            instrumentation.runOnMainSync {
                activity!!.findViewById<android.widget.CompoundButton>(R.id.switchThumbnailBlackTransparent).apply {
                    assertFalse(isChecked)
                    isChecked = true
                }
                activity!!.finish()
            }
            instrumentation.waitForIdleSync()
            activity = launch()
            instrumentation.runOnMainSync {
                assertTrue("The saved thumbnail setting is restored", activity!!
                    .findViewById<android.widget.CompoundButton>(R.id.switchThumbnailBlackTransparent).isChecked)
            }
        } finally {
            instrumentation.runOnMainSync { activity?.finish() }
            preferences.edit().apply {
                if (hadSetting) putBoolean("thumbnail_black_transparent", original)
                else remove("thumbnail_black_transparent")
            }.commit()
        }
    }
}
