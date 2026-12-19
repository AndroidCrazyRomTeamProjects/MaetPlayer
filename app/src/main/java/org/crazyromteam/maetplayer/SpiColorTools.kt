package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object SpiColorTools {

    /**
     * Extracts up to [maxColors] dominant visible colors from [bitmap] for quick color switching.
     */
    fun extractDominantColors(bitmap: Bitmap, maxColors: Int = 10): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return intArrayOf()

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val step = max(1, pixels.size / 12000)
        // 5-bit quantized bucket key -> [count, sumR, sumG, sumB]
        val buckets = HashMap<Int, LongArray>()

        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a >= 24) {
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                val entry = buckets[key]
                if (entry == null) {
                    buckets[key] = longArrayOf(1L, r.toLong(), g.toLong(), b.toLong())
                } else {
                    entry[0] += 1L
                    entry[1] += r.toLong()
                    entry[2] += g.toLong()
                    entry[3] += b.toLong()
                }
            }
            i += step
        }

        if (buckets.isEmpty()) return intArrayOf()

        val sorted = buckets.values.sortedByDescending { it[0] }
        val result = ArrayList<Int>(maxColors)

        for (entry in sorted) {
            val cnt = entry[0]
            val avgColor = Color.rgb(
                (entry[1] / cnt).toInt(),
                (entry[2] / cnt).toInt(),
                (entry[3] / cnt).toInt()
            )
            // Merge visually near-identical swatches
            var tooClose = false
            for (existing in result) {
                if (colorDistanceRgb(avgColor, existing) < 28f) {
                    tooClose = true
                    break
                }
            }
            if (!tooClose) {
                result.add(avgColor)
                if (result.size >= maxColors) break
            }
        }
        return result.toIntArray()
    }

    fun colorDistanceRgb(c1: Int, c2: Int): Float {
        val dr = (Color.red(c1) - Color.red(c2)).toFloat()
        val dg = (Color.green(c1) - Color.green(c2)).toFloat()
        val db = (Color.blue(c1) - Color.blue(c2)).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    /**
     * Switches [fromColor] to [toColor] across [source], with configurable RGB [tolerance] (0..180),
     * optional [preserveShading] (preserves brightness gradients and anti-aliased edges), and
     * optional [makeTransparent] (turns matched pixels transparent).
     */
    fun switchColor(
        source: Bitmap,
        fromColor: Int,
        toColor: Int,
        tolerance: Int,
        preserveShading: Boolean,
        makeTransparent: Boolean
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val fromR = Color.red(fromColor)
        val fromG = Color.green(fromColor)
        val fromB = Color.blue(fromColor)

        val toR = Color.red(toColor)
        val toG = Color.green(toColor)
        val toB = Color.blue(toColor)
        val toA = Color.alpha(toColor)

        val fromHsv = FloatArray(3)
        Color.RGBToHSV(fromR, fromG, fromB, fromHsv)
        val toHsv = FloatArray(3)
        Color.RGBToHSV(toR, toG, toB, toHsv)

        val maxDist = max(4f, tolerance.toFloat() * 1.8f)
        val softEdge = maxDist * 0.78f
        val pxHsv = FloatArray(3)

        for (idx in pixels.indices) {
            val c = pixels[idx]
            val a = Color.alpha(c)
            if (a == 0) continue

            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)

            val dr = (r - fromR).toFloat()
            val dg = (g - fromG).toFloat()
            val db = (b - fromB).toFloat()
            val dist = sqrt(dr * dr + dg * dg + db * db)

            if (dist <= maxDist) {
                val blend = if (dist <= softEdge || maxDist <= softEdge) {
                    1f
                } else {
                    1f - ((dist - softEdge) / (maxDist - softEdge))
                }

                if (makeTransparent) {
                    val newA = (a * (1f - blend)).roundToInt().coerceIn(0, 255)
                    pixels[idx] = Color.argb(newA, r, g, b)
                } else {
                    val targetRgb = if (preserveShading) {
                        Color.RGBToHSV(r, g, b, pxHsv)
                        val fromV = max(0.06f, fromHsv[2])
                        val vRatio = pxHsv[2] / fromV
                        val outV = (toHsv[2] * vRatio).coerceIn(0f, 1f)
                        val outS = if (fromHsv[1] > 0.12f) {
                            (toHsv[1] * (pxHsv[1] / fromHsv[1]).coerceIn(0.4f, 1.3f)).coerceIn(0f, 1f)
                        } else {
                            toHsv[1]
                        }
                        Color.HSVToColor(a, floatArrayOf(toHsv[0], outS, outV))
                    } else {
                        Color.argb(a, toR, toG, toB)
                    }

                    val tr = Color.red(targetRgb)
                    val tg = Color.green(targetRgb)
                    val tb = Color.blue(targetRgb)
                    val outR = (r + (tr - r) * blend).roundToInt().coerceIn(0, 255)
                    val outG = (g + (tg - g) * blend).roundToInt().coerceIn(0, 255)
                    val outB = (b + (tb - b) * blend).roundToInt().coerceIn(0, 255)
                    val targetAlpha = (a * toA) / 255
                    val outA = (a + (targetAlpha - a) * blend).roundToInt().coerceIn(0, 255)
                    pixels[idx] = Color.argb(outA, outR, outG, outB)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Iterative flood fill from ([startX], [startY]) replacing connected pixels within [tolerance].
     */
    fun floodFill(
        source: Bitmap,
        startX: Int,
        startY: Int,
        fillColor: Int,
        tolerance: Int
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (startX !in 0 until w || startY !in 0 until h) return source.copy(Bitmap.Config.ARGB_8888, true)

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val seed = pixels[startY * w + startX]
        if (seed == fillColor) return source.copy(Bitmap.Config.ARGB_8888, true)

        val seedA = Color.alpha(seed)
        val seedR = Color.red(seed)
        val seedG = Color.green(seed)
        val seedB = Color.blue(seed)
        val maxDist = tolerance.toFloat() * 1.8f

        val visited = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        stack[sp++] = startY * w + startX
        visited[startY * w + startX] = true

        while (sp > 0) {
            val pos = stack[--sp]
            val px = pos % w
            val py = pos / w

            val c = pixels[pos]
            val da = abs(Color.alpha(c) - seedA)
            val dr = (Color.red(c) - seedR).toFloat()
            val dg = (Color.green(c) - seedG).toFloat()
            val db = (Color.blue(c) - seedB).toFloat()
            val dist = sqrt(dr * dr + dg * dg + db * db)

            if (dist <= maxDist && da <= max(24, tolerance * 2)) {
                pixels[pos] = fillColor

                if (px > 0 && !visited[pos - 1]) {
                    visited[pos - 1] = true
                    stack[sp++] = pos - 1
                }
                if (px + 1 < w && !visited[pos + 1]) {
                    visited[pos + 1] = true
                    stack[sp++] = pos + 1
                }
                if (py > 0 && !visited[pos - w]) {
                    visited[pos - w] = true
                    stack[sp++] = pos - w
                }
                if (py + 1 < h && !visited[pos + w]) {
                    visited[pos + w] = true
                    stack[sp++] = pos + w
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Applies global hue shift (-180..180), saturation multiplier (0..2), brightness delta (-100..100),
     * optional invert, and optional tint color overlay.
     */
    fun applyAdjustments(
        source: Bitmap,
        hueShiftDeg: Float,
        satScale: Float,
        brightnessDelta: Float,
        invert: Boolean,
        tintColor: Int? = null,
        tintStrength: Float = 0f
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val hsv = FloatArray(3)
        val tintHsv = FloatArray(3)
        if (tintColor != null) {
            Color.RGBToHSV(Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor), tintHsv)
        }
        val bOffset = brightnessDelta / 100f

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a == 0) continue

            var r = Color.red(c)
            var g = Color.green(c)
            var b = Color.blue(c)

            if (invert) {
                r = 255 - r
                g = 255 - g
                b = 255 - b
            }

            if (hueShiftDeg != 0f || satScale != 1f || bOffset != 0f) {
                Color.RGBToHSV(r, g, b, hsv)
                hsv[0] = ((hsv[0] + hueShiftDeg) % 360f + 360f) % 360f
                hsv[1] = (hsv[1] * satScale).coerceIn(0f, 1f)
                hsv[2] = (hsv[2] + bOffset).coerceIn(0f, 1f)
                val adjusted = Color.HSVToColor(a, hsv)
                r = Color.red(adjusted)
                g = Color.green(adjusted)
                b = Color.blue(adjusted)
            }

            if (tintColor != null && tintStrength > 0f) {
                val tr = Color.red(tintColor)
                val tg = Color.green(tintColor)
                val tb = Color.blue(tintColor)
                r = (r + (tr - r) * tintStrength).roundToInt().coerceIn(0, 255)
                g = (g + (tg - g) * tintStrength).roundToInt().coerceIn(0, 255)
                b = (b + (tb - b) * tintStrength).roundToInt().coerceIn(0, 255)
            }

            pixels[i] = Color.argb(a, r, g, b)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun flipBitmap(source: Bitmap, horizontal: Boolean, vertical: Boolean): Bitmap {
        val m = Matrix()
        m.postScale(if (horizontal) -1f else 1f, if (vertical) -1f else 1f, source.width / 2f, source.height / 2f)
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(source, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun rotateBitmap90(source: Bitmap, clockwise: Boolean): Bitmap {
        val m = Matrix()
        m.postRotate(if (clockwise) 90f else -90f)
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    fun resizeBitmap(source: Bitmap, newWidth: Int, newHeight: Int): Bitmap {
        val safeW = max(1, newWidth)
        val safeH = max(1, newHeight)
        return Bitmap.createScaledBitmap(source, safeW, safeH, true)
    }
}
