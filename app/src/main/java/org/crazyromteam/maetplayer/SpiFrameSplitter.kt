package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object SpiFrameSplitter {

    data class GridSpec(
        val cols: Int,
        val rows: Int,
        val tileWidth: Int,
        val tileHeight: Int
    ) {
        val frameCount: Int get() = cols * rows
        val isGrid: Boolean get() = cols > 1 || rows > 1
    }

    data class LoadedFrames(
        val frames: List<Bitmap>,
        val sheetBitmap: Bitmap,
        val gridSpec: GridSpec,
        val isMultiChunk: Boolean
    )

    /**
     * Exact sprite-sheet layouts confirmed from Samsung's /system/bin/lpm binary
     * and system media SPI assets.
     *
     * From lpm disassembly (0x24a08..0x24af0 & 0x22980..0x22b30):
     *  - charging_vi_level1..4.spi (OneUI 4.x): 11 cols x 4 rows = 44 frames, row-major
     *  - percentage.spi (0x23590):              10 cols x 1 row  = 10 digit frames
     *  - new_vi_level_*_*.spi (3300x1005):       5 cols x 5 rows = 25 frames, row-major
     */
    fun resolveKnownLpmGrid(fileName: String?, width: Int, height: Int): GridSpec? {
        if (fileName.isNullOrBlank() || width <= 0 || height <= 0) return null
        val name = fileName.lowercase()

        // OneUI 4.x charging VI sprite sheets (from lpm @ 0x24a08: cols=0xb, rows=0x4, total=0x2c)
        if (name.startsWith("charging_vi_level") && name.endsWith(".spi")) {
            if (width % 11 == 0 && height % 4 == 0) {
                return GridSpec(11, 4, width / 11, height / 4)
            }
        }

        // Newer OneUI charging pill sprite sheets (e.g. new_vi_level_0_1.spi = 3300x1005 -> 5x5 of 660x201)
        if (name.startsWith("new_vi_level_") && name.endsWith(".spi")) {
            if (width % 5 == 0 && height % 5 == 0) {
                return GridSpec(5, 5, width / 5, height / 5)
            }
        }

        // Digit sprite strip (from lpm @ 0x23590: 10 digits horizontally)
        if (name == "percentage.spi") {
            if (width % 10 == 0 && width > height * 2) {
                return GridSpec(10, 1, width / 10, height)
            }
        }

        // Known single-frame static LPM assets (never split)
        if (name.startsWith("new_vi_") && name.endsWith("_100.spi")) {
            return GridSpec(1, 1, width, height)
        }
        if (name == "charging_vi_100.spi" ||
            name == "battery_error.spi" ||
            name == "battery_low.spi" ||
            name == "battery_protection.spi" ||
            name == "battery_water_usb.spi" ||
            name == "incomplete_connect.spi" ||
            name == "slow_charging_usb.spi" ||
            name == "temperature_limit_usb.spi" ||
            name == "water_protection_usb.spi" ||
            name == "dock_error_usb.spi" ||
            name == "safety_timer_usb.spi" ||
            name.startsWith("battery_temperature_") ||
            name.startsWith("battery_lightning") ||
            name.startsWith("led_")
        ) {
            return GridSpec(1, 1, width, height)
        }

        return null
    }

    /**
     * Decodes a .spi file into individual animation frames.
     * Supports both multi-chunk .spi streams and sprite-sheet grid .spi bitmaps.
     */
    fun loadFramesFromSpi(decoder: MaetDecoder, spiPath: String): LoadedFrames? {
        val chunkBitmaps = decoder.decodeSpiFrames(spiPath) ?: return null
        if (chunkBitmaps.isEmpty()) return null

        if (chunkBitmaps.size > 1) {
            val list = chunkBitmaps.toList()
            val first = list[0]
            return LoadedFrames(
                frames = list,
                sheetBitmap = first,
                gridSpec = GridSpec(1, 1, first.width, first.height),
                isMultiChunk = true
            )
        }

        val sheet = chunkBitmaps[0]
        val fileName = File(spiPath).name
        val grid = detectSpriteGrid(sheet, fileName)
        val frames = if (grid.isGrid) {
            sliceFrames(sheet, grid.cols, grid.rows)
        } else {
            listOf(sheet)
        }
        return LoadedFrames(
            frames = frames,
            sheetBitmap = sheet,
            gridSpec = grid,
            isMultiChunk = false
        )
    }

    fun loadFramesFromBytes(decoder: MaetDecoder, bytes: ByteArray, fileName: String? = null): LoadedFrames? {
        val chunkBitmaps = decoder.decodeSpiBytesFrames(bytes) ?: return null
        if (chunkBitmaps.isEmpty()) return null

        if (chunkBitmaps.size > 1) {
            val list = chunkBitmaps.toList()
            val first = list[0]
            return LoadedFrames(
                frames = list,
                sheetBitmap = first,
                gridSpec = GridSpec(1, 1, first.width, first.height),
                isMultiChunk = true
            )
        }

        val sheet = chunkBitmaps[0]
        val grid = detectSpriteGrid(sheet, fileName)
        val frames = if (grid.isGrid) {
            sliceFrames(sheet, grid.cols, grid.rows)
        } else {
            listOf(sheet)
        }
        return LoadedFrames(
            frames = frames,
            sheetBitmap = sheet,
            gridSpec = grid,
            isMultiChunk = false
        )
    }

    /**
     * Resolves the sprite-sheet grid (cols x rows) on a decoded bitmap.
     * Uses exact Samsung LPM rules when [fileName] matches a known system asset,
     * otherwise falls back to pure-pixel periodic grid detection.
     */
    fun detectSpriteGrid(sheet: Bitmap, fileName: String? = null): GridSpec {
        val w = sheet.width
        val h = sheet.height
        resolveKnownLpmGrid(fileName, w, h)?.let { return it }

        if (w < 64 || h < 64) return GridSpec(1, 1, w, h)
        val pixels = IntArray(w * h)
        sheet.getPixels(pixels, 0, w, 0, 0, w, h)
        return detectSpriteGridFromPixels(pixels, w, h, fileName)
    }

    /**
     * Pure-Kotlin (JVM-testable) sprite-sheet grid detector.
     * Designed to detect both gapped and touching sprite tiles (e.g. 5x5 pills on 3300x1005,
     * 11x4 OneUI 4.x sheets, 10x1 digit strips) WITHOUT over-splitting a tile into halves/thirds.
     */
    fun detectSpriteGridFromPixels(pixels: IntArray, w: Int, h: Int, fileName: String? = null): GridSpec {
        val fallback = GridSpec(1, 1, w, h)
        resolveKnownLpmGrid(fileName, w, h)?.let { return it }
        if (w < 64 || h < 64 || pixels.size < w * h) return fallback

        fun alphaOf(c: Int): Int = (c ushr 24) and 0xFF
        fun redOf(c: Int): Int = (c ushr 16) and 0xFF
        fun greenOf(c: Int): Int = (c ushr 8) and 0xFF
        fun blueOf(c: Int): Int = c and 0xFF

        fun rgbDist(c1: Int, c2: Int): Float {
            val dr = (redOf(c1) - redOf(c2)).toFloat()
            val dg = (greenOf(c1) - greenOf(c2)).toFloat()
            val db = (blueOf(c1) - blueOf(c2)).toFloat()
            return sqrt(dr * dr + dg * dg + db * db)
        }

        fun pixelLuma(c: Int): Int {
            if (alphaOf(c) < 16) return 0
            return (redOf(c) * 299 + greenOf(c) * 587 + blueOf(c) * 114) / 1000
        }

        val corners = intArrayOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[(h - 1) * w + (w - 1)]
        )
        val transparentBg = corners.count { alphaOf(it) < 24 } >= 2
        val bgColor = corners[0]

        fun isForeground(c: Int): Boolean {
            val a = alphaOf(c)
            if (transparentBg) return a >= 24
            if (a < 24) return false
            return rgbDist(c, bgColor) > 22f
        }

        val validCols = (1..16).filter { w % it == 0 && (w / it) >= 32 }
        val validRows = (1..16).filter { h % it == 0 && (h / it) >= 32 }

        var bestGrid: GridSpec? = null
        var bestScore = -1e9f

        val sampleN = 16
        val seamSteps = 48

        for (cols in validCols) {
            for (rows in validRows) {
                val total = cols * rows
                if (total < 2 || total > 64) continue

                val tw = w / cols
                val th = h / rows
                if (cols > 1 && rows > 1 && (tw < 40 || th < 40)) continue

                var seamFgPenalty = 0f
                var axisBonus = 0f

                // Per-axis seam check: must be either a clean background seam or a real valley/dip
                // where pixels at the tile border are significantly emptier than inside the tile.
                if (cols > 1) {
                    var seamFg = 0
                    var midFg = 0
                    var seamDiffSum = 0
                    var midDiffSum = 0
                    var count = 0
                    for (k in 1 until cols) {
                        val sx = k * tw
                        val mx = sx - tw / 2
                        for (s in 0 until seamSteps) {
                            val y = ((s + 0.5f) * h / seamSteps).toInt().coerceIn(0, h - 1)
                            val rowBase = y * w
                            val sL = pixels[rowBase + sx - 1]
                            val sR = pixels[rowBase + sx]
                            val mL = pixels[rowBase + mx - 1]
                            val mR = pixels[rowBase + mx]
                            if (isForeground(sL) && isForeground(sR)) seamFg++
                            if (isForeground(mL) && isForeground(mR)) midFg++
                            seamDiffSum += abs(pixelLuma(sL) - pixelLuma(sR))
                            midDiffSum += abs(pixelLuma(mL) - pixelLuma(mR))
                            count++
                        }
                    }
                    val seamFgRatio = seamFg.toFloat() / max(1, count)
                    val midFgRatio = midFg.toFloat() / max(1, count)
                    val seamEdgeAvg = seamDiffSum.toFloat() / max(1, count)
                    val midEdgeAvg = midDiffSum.toFloat() / max(1, count)

                    val hasCleanSeam = seamFgRatio <= 0.30f
                    val hasStrongValley = midFgRatio > 0.25f && seamFgRatio <= midFgRatio * 0.85f
                    val hasEdgeSeam = seamEdgeAvg > 20f && seamEdgeAvg > midEdgeAvg * 2.0f
                    if (!hasCleanSeam && !hasStrongValley && !hasEdgeSeam) continue

                    seamFgPenalty += seamFgRatio * 6.0f
                    axisBonus += if (hasCleanSeam) 2.5f else 1.0f
                }

                if (rows > 1) {
                    var seamFg = 0
                    var midFg = 0
                    var seamDiffSum = 0
                    var midDiffSum = 0
                    var count = 0
                    for (k in 1 until rows) {
                        val sy = k * th
                        val my = sy - th / 2
                        for (s in 0 until seamSteps) {
                            val x = ((s + 0.5f) * w / seamSteps).toInt().coerceIn(0, w - 1)
                            val sT = pixels[(sy - 1) * w + x]
                            val sB = pixels[sy * w + x]
                            val mT = pixels[(my - 1) * w + x]
                            val mB = pixels[my * w + x]
                            if (isForeground(sT) && isForeground(sB)) seamFg++
                            if (isForeground(mT) && isForeground(mB)) midFg++
                            seamDiffSum += abs(pixelLuma(sT) - pixelLuma(sB))
                            midDiffSum += abs(pixelLuma(mT) - pixelLuma(mB))
                            count++
                        }
                    }
                    val seamFgRatio = seamFg.toFloat() / max(1, count)
                    val midFgRatio = midFg.toFloat() / max(1, count)
                    val seamEdgeAvg = seamDiffSum.toFloat() / max(1, count)
                    val midEdgeAvg = midDiffSum.toFloat() / max(1, count)

                    val hasCleanSeam = seamFgRatio <= 0.30f
                    val hasStrongValley = midFgRatio > 0.25f && seamFgRatio <= midFgRatio * 0.85f
                    val hasEdgeSeam = seamEdgeAvg > 20f && seamEdgeAvg > midEdgeAvg * 2.0f
                    if (!hasCleanSeam && !hasStrongValley && !hasEdgeSeam) continue

                    seamFgPenalty += seamFgRatio * 6.0f
                    axisBonus += if (hasCleanSeam) 2.5f else 1.0f
                }

                // Sample tile (0,0) as reference silhouette + luminance pattern
                val refMask = BooleanArray(sampleN * sampleN)
                val refLuma = IntArray(sampleN * sampleN)
                var refCount = 0
                var refMinLuma = 255
                var refMaxLuma = 0
                for (sy in 0 until sampleN) {
                    val py = ((sy + 0.5f) * th / sampleN).toInt().coerceIn(0, th - 1)
                    for (sx in 0 until sampleN) {
                        val px = ((sx + 0.5f) * tw / sampleN).toInt().coerceIn(0, tw - 1)
                        val c = pixels[py * w + px]
                        val fg = isForeground(c)
                        val lum = pixelLuma(c)
                        val idx = sy * sampleN + sx
                        refMask[idx] = fg
                        refLuma[idx] = lum
                        if (fg) {
                            refCount++
                            if (lum < refMinLuma) refMinLuma = lum
                            if (lum > refMaxLuma) refMaxLuma = lum
                        }
                    }
                }
                // Reject empty or completely flat solid blocks
                if (refCount < 8 || (refMaxLuma - refMinLuma) < 12) continue

                // Compare every other tile against tile (0,0) for silhouette IoU AND luma similarity
                var nonEmptyTiles = 1
                var iouSum = 0f
                var lumaSimSum = 0f
                var cmpCount = 0

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if (r == 0 && c == 0) continue
                        var inter = 0
                        var union = 0
                        var tileFg = 0
                        var absDiffSum = 0
                        val ox = c * tw
                        val oy = r * th
                        for (sy in 0 until sampleN) {
                            val py = oy + ((sy + 0.5f) * th / sampleN).toInt().coerceIn(0, th - 1)
                            for (sx in 0 until sampleN) {
                                val px = ox + ((sx + 0.5f) * tw / sampleN).toInt().coerceIn(0, tw - 1)
                                val col = pixels[py * w + px]
                                val fg = isForeground(col)
                                val lum = pixelLuma(col)
                                val idx = sy * sampleN + sx
                                if (fg) tileFg++
                                val ref = refMask[idx]
                                if (fg && ref) inter++
                                if (fg || ref) union++
                                absDiffSum += abs(lum - refLuma[idx])
                            }
                        }
                        if (tileFg >= 6) {
                            nonEmptyTiles++
                            if (union > 0) {
                                iouSum += inter.toFloat() / union
                                lumaSimSum += 1f - (absDiffSum.toFloat() / (sampleN * sampleN * 255f))
                                cmpCount++
                            }
                        }
                    }
                }

                if (nonEmptyTiles * 2 < total || cmpCount == 0) continue
                val meanIoU = iouSum / cmpCount
                val meanLumaSim = lumaSimSum / cmpCount

                // Reject grids where tiles do not share a consistent frame silhouette or layout
                if (meanIoU < 0.72f || meanLumaSim < 0.72f) continue

                // Score primarily on silhouette + luma consistency and low seam occupancy.
                // Do NOT blindly maximize frame count — that causes over-splitting (e.g. 10x5 on 5x5).
                val score = meanIoU * 14.0f + meanLumaSim * 12.0f + axisBonus - seamFgPenalty
                if (score > bestScore) {
                    bestScore = score
                    bestGrid = GridSpec(cols, rows, tw, th)
                }
            }
        }

        return bestGrid ?: fallback
    }

    fun sliceFrames(sheet: Bitmap, cols: Int, rows: Int): List<Bitmap> {
        val safeCols = max(1, cols)
        val safeRows = max(1, rows)
        if (safeCols == 1 && safeRows == 1) {
            return listOf(sheet.copy(Bitmap.Config.ARGB_8888, true))
        }
        val tw = max(1, sheet.width / safeCols)
        val th = max(1, sheet.height / safeRows)
        val out = ArrayList<Bitmap>(safeCols * safeRows)
        for (r in 0 until safeRows) {
            for (c in 0 until safeCols) {
                val x = (c * tw).coerceAtMost(sheet.width - 1)
                val y = (r * th).coerceAtMost(sheet.height - 1)
                val cw = min(tw, sheet.width - x)
                val ch = min(th, sheet.height - y)
                val tile = Bitmap.createBitmap(sheet, x, y, cw, ch)
                out.add(if (tile.isMutable && tile.config == Bitmap.Config.ARGB_8888) tile else tile.copy(Bitmap.Config.ARGB_8888, true))
            }
        }
        return out
    }

    fun assembleSheet(frames: List<Bitmap>, cols: Int, rows: Int): Bitmap {
        if (frames.isEmpty()) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val safeCols = max(1, cols)
        val safeRows = max(1, rows)
        val tw = frames[0].width
        val th = frames[0].height
        val out = Bitmap.createBitmap(tw * safeCols, th * safeRows, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (i in frames.indices) {
            if (i >= safeCols * safeRows) break
            val r = i / safeCols
            val c = i % safeCols
            canvas.drawBitmap(frames[i], (c * tw).toFloat(), (r * th).toFloat(), paint)
        }
        return out
    }
}
