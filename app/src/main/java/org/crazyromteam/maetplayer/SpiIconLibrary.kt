package org.crazyromteam.maetplayer

import androidx.annotation.StringRes
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class SpiIconDef(
    val id: String,
    @param:StringRes @get:StringRes val labelRes: Int
)

object SpiIconLibrary {

    val icons: List<SpiIconDef> = listOf(
        SpiIconDef("bolt", R.string.editor_icon_bolt),
        SpiIconDef("battery", R.string.editor_icon_battery),
        SpiIconDef("battery_charge", R.string.editor_icon_battery_charge),
        SpiIconDef("power", R.string.editor_icon_power),
        SpiIconDef("star", R.string.editor_icon_star),
        SpiIconDef("heart", R.string.editor_icon_heart),
        SpiIconDef("check", R.string.editor_icon_check),
        SpiIconDef("warning", R.string.editor_icon_warning),
        SpiIconDef("gear", R.string.editor_icon_gear),
        SpiIconDef("shield", R.string.editor_icon_shield),
        SpiIconDef("flame", R.string.editor_icon_flame),
        SpiIconDef("sparkle", R.string.editor_icon_sparkle),
        SpiIconDef("sun", R.string.editor_icon_sun),
        SpiIconDef("moon", R.string.editor_icon_moon),
        SpiIconDef("wifi", R.string.editor_icon_wifi),
        SpiIconDef("lock", R.string.editor_icon_lock),
        SpiIconDef("circle_ring", R.string.editor_icon_circle_ring),
        SpiIconDef("play", R.string.editor_icon_play),
        SpiIconDef("smile", R.string.editor_icon_smile),
        SpiIconDef("plus", R.string.editor_icon_plus)
    )

    fun renderIconBitmap(iconId: String, sizePx: Int, color: Int): Bitmap {
        val size = sizePx.coerceIn(32, 1024)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = size.toFloat()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = s * 0.09f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        when (iconId) {
            "bolt" -> {
                val p = Path().apply {
                    moveTo(s * 0.56f, s * 0.08f)
                    lineTo(s * 0.22f, s * 0.54f)
                    lineTo(s * 0.48f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.92f)
                    lineTo(s * 0.78f, s * 0.44f)
                    lineTo(s * 0.52f, s * 0.44f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "battery" -> {
                // Terminal cap
                canvas.drawRoundRect(
                    RectF(s * 0.39f, s * 0.08f, s * 0.61f, s * 0.16f),
                    s * 0.03f, s * 0.03f, fillPaint
                )
                // Outer body
                strokePaint.strokeWidth = s * 0.07f
                canvas.drawRoundRect(
                    RectF(s * 0.25f, s * 0.16f, s * 0.75f, s * 0.90f),
                    s * 0.08f, s * 0.08f, strokePaint
                )
                // Inner fill bars
                canvas.drawRoundRect(
                    RectF(s * 0.33f, s * 0.26f, s * 0.67f, s * 0.82f),
                    s * 0.04f, s * 0.04f, fillPaint
                )
            }
            "battery_charge" -> {
                canvas.drawRoundRect(
                    RectF(s * 0.39f, s * 0.08f, s * 0.61f, s * 0.16f),
                    s * 0.03f, s * 0.03f, fillPaint
                )
                strokePaint.strokeWidth = s * 0.07f
                canvas.drawRoundRect(
                    RectF(s * 0.25f, s * 0.16f, s * 0.75f, s * 0.90f),
                    s * 0.08f, s * 0.08f, strokePaint
                )
                val bolt = Path().apply {
                    moveTo(s * 0.54f, s * 0.28f)
                    lineTo(s * 0.36f, s * 0.55f)
                    lineTo(s * 0.50f, s * 0.55f)
                    lineTo(s * 0.46f, s * 0.78f)
                    lineTo(s * 0.64f, s * 0.50f)
                    lineTo(s * 0.50f, s * 0.50f)
                    close()
                }
                canvas.drawPath(bolt, fillPaint)
            }
            "power" -> {
                strokePaint.strokeWidth = s * 0.10f
                val arc = RectF(s * 0.18f, s * 0.20f, s * 0.82f, s * 0.84f)
                canvas.drawArc(arc, -52f, 284f, false, strokePaint)
                canvas.drawLine(s * 0.50f, s * 0.12f, s * 0.50f, s * 0.48f, strokePaint)
            }
            "star" -> {
                val p = Path()
                val cx = s * 0.5f
                val cy = s * 0.52f
                val outerR = s * 0.42f
                val innerR = s * 0.18f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = (-90.0 + i * 36.0) * PI / 180.0
                    val x = (cx + r * cos(angle)).toFloat()
                    val y = (cy + r * sin(angle)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                canvas.drawPath(p, fillPaint)
            }
            "heart" -> {
                val p = Path().apply {
                    moveTo(s * 0.50f, s * 0.84f)
                    cubicTo(s * 0.12f, s * 0.60f, s * 0.08f, s * 0.24f, s * 0.30f, s * 0.18f)
                    cubicTo(s * 0.42f, s * 0.15f, s * 0.48f, s * 0.26f, s * 0.50f, s * 0.32f)
                    cubicTo(s * 0.52f, s * 0.26f, s * 0.58f, s * 0.15f, s * 0.70f, s * 0.18f)
                    cubicTo(s * 0.92f, s * 0.24f, s * 0.88f, s * 0.60f, s * 0.50f, s * 0.84f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "check" -> {
                strokePaint.strokeWidth = s * 0.08f
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.38f, strokePaint)
                val p = Path().apply {
                    moveTo(s * 0.30f, s * 0.52f)
                    lineTo(s * 0.44f, s * 0.66f)
                    lineTo(s * 0.71f, s * 0.36f)
                }
                canvas.drawPath(p, strokePaint)
            }
            "warning" -> {
                strokePaint.strokeWidth = s * 0.08f
                val tri = Path().apply {
                    moveTo(s * 0.50f, s * 0.14f)
                    lineTo(s * 0.88f, s * 0.84f)
                    lineTo(s * 0.12f, s * 0.84f)
                    close()
                }
                canvas.drawPath(tri, strokePaint)
                canvas.drawLine(s * 0.50f, s * 0.38f, s * 0.50f, s * 0.60f, strokePaint)
                canvas.drawCircle(s * 0.50f, s * 0.72f, s * 0.045f, fillPaint)
            }
            "gear" -> {
                val cx = s * 0.5f
                val cy = s * 0.5f
                val outerR = s * 0.40f
                val innerR = s * 0.29f
                val p = Path()
                val teeth = 8
                for (i in 0 until teeth * 4) {
                    val r = if ((i % 4) == 0 || (i % 4) == 1) outerR else innerR
                    val angle = (i * (360.0 / (teeth * 4))) * PI / 180.0
                    val x = (cx + r * cos(angle)).toFloat()
                    val y = (cy + r * sin(angle)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                p.addCircle(cx, cy, s * 0.14f, Path.Direction.CCW)
                p.fillType = Path.FillType.EVEN_ODD
                canvas.drawPath(p, fillPaint)
            }
            "shield" -> {
                val p = Path().apply {
                    moveTo(s * 0.50f, s * 0.10f)
                    lineTo(s * 0.84f, s * 0.24f)
                    lineTo(s * 0.84f, s * 0.50f)
                    cubicTo(s * 0.84f, s * 0.72f, s * 0.66f, s * 0.85f, s * 0.50f, s * 0.91f)
                    cubicTo(s * 0.34f, s * 0.85f, s * 0.16f, s * 0.72f, s * 0.16f, s * 0.50f)
                    lineTo(s * 0.16f, s * 0.24f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "flame" -> {
                val p = Path().apply {
                    moveTo(s * 0.52f, s * 0.09f)
                    cubicTo(s * 0.68f, s * 0.28f, s * 0.82f, s * 0.44f, s * 0.78f, s * 0.66f)
                    cubicTo(s * 0.75f, s * 0.82f, s * 0.64f, s * 0.91f, s * 0.50f, s * 0.91f)
                    cubicTo(s * 0.34f, s * 0.91f, s * 0.22f, s * 0.79f, s * 0.22f, s * 0.62f)
                    cubicTo(s * 0.22f, s * 0.46f, s * 0.36f, s * 0.35f, s * 0.40f, s * 0.24f)
                    cubicTo(s * 0.44f, s * 0.35f, s * 0.49f, s * 0.38f, s * 0.52f, s * 0.09f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "sparkle" -> {
                val p = Path().apply {
                    moveTo(s * 0.5f, s * 0.08f)
                    quadTo(s * 0.5f, s * 0.5f, s * 0.92f, s * 0.5f)
                    quadTo(s * 0.5f, s * 0.5f, s * 0.5f, s * 0.92f)
                    quadTo(s * 0.5f, s * 0.5f, s * 0.08f, s * 0.5f)
                    quadTo(s * 0.5f, s * 0.5f, s * 0.5f, s * 0.08f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "sun" -> {
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.22f, fillPaint)
                strokePaint.strokeWidth = s * 0.07f
                for (i in 0 until 8) {
                    val angle = (i * 45.0) * PI / 180.0
                    val x1 = (s * 0.5f + s * 0.30f * cos(angle)).toFloat()
                    val y1 = (s * 0.5f + s * 0.30f * sin(angle)).toFloat()
                    val x2 = (s * 0.5f + s * 0.42f * cos(angle)).toFloat()
                    val y2 = (s * 0.5f + s * 0.42f * sin(angle)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
            }
            "moon" -> {
                val p = Path().apply {
                    addCircle(s * 0.52f, s * 0.50f, s * 0.34f, Path.Direction.CW)
                }
                val cut = Path().apply {
                    addCircle(s * 0.66f, s * 0.40f, s * 0.28f, Path.Direction.CW)
                }
                p.op(cut, Path.Op.DIFFERENCE)
                canvas.drawPath(p, fillPaint)
            }
            "wifi" -> {
                strokePaint.strokeWidth = s * 0.08f
                canvas.drawCircle(s * 0.5f, s * 0.78f, s * 0.06f, fillPaint)
                canvas.drawArc(RectF(s * 0.32f, s * 0.56f, s * 0.68f, s * 0.92f), -135f, 90f, false, strokePaint)
                canvas.drawArc(RectF(s * 0.18f, s * 0.40f, s * 0.82f, s * 1.04f), -135f, 90f, false, strokePaint)
                canvas.drawArc(RectF(s * 0.05f, s * 0.24f, s * 0.95f, s * 1.14f), -135f, 90f, false, strokePaint)
            }
            "lock" -> {
                strokePaint.strokeWidth = s * 0.08f
                canvas.drawArc(RectF(s * 0.32f, s * 0.14f, s * 0.68f, s * 0.52f), 180f, 180f, false, strokePaint)
                canvas.drawLine(s * 0.32f, s * 0.33f, s * 0.32f, s * 0.46f, strokePaint)
                canvas.drawLine(s * 0.68f, s * 0.33f, s * 0.68f, s * 0.46f, strokePaint)
                canvas.drawRoundRect(RectF(s * 0.20f, s * 0.44f, s * 0.80f, s * 0.86f), s * 0.08f, s * 0.08f, fillPaint)
            }
            "circle_ring" -> {
                strokePaint.strokeWidth = s * 0.11f
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.36f, strokePaint)
            }
            "play" -> {
                val p = Path().apply {
                    moveTo(s * 0.26f, s * 0.16f)
                    lineTo(s * 0.84f, s * 0.50f)
                    lineTo(s * 0.26f, s * 0.84f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            "smile" -> {
                strokePaint.strokeWidth = s * 0.075f
                canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.38f, strokePaint)
                canvas.drawCircle(s * 0.37f, s * 0.41f, s * 0.045f, fillPaint)
                canvas.drawCircle(s * 0.63f, s * 0.41f, s * 0.045f, fillPaint)
                canvas.drawArc(RectF(s * 0.32f, s * 0.36f, s * 0.68f, s * 0.72f), 25f, 130f, false, strokePaint)
            }
            else -> { // plus
                strokePaint.strokeWidth = s * 0.13f
                canvas.drawLine(s * 0.5f, s * 0.16f, s * 0.5f, s * 0.84f, strokePaint)
                canvas.drawLine(s * 0.16f, s * 0.5f, s * 0.84f, s * 0.5f, strokePaint)
            }
        }
        return bmp
    }

    /**
     * Renders text onto a tightly fitted transparent ARGB_8888 bitmap for placement as an overlay.
     */
    fun renderTextBitmap(text: String, color: Int, bold: Boolean = true, withShadow: Boolean = true): Bitmap {
        val safeText = text.ifEmpty { "TEXT" }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = 120f
            isFakeBoldText = bold
            if (withShadow) {
                setShadowLayer(8f, 0f, 4f, Color.argb(180, 0, 0, 0))
            }
        }
        val textW = paint.measureText(safeText).coerceAtLeast(32f)
        val fm = paint.fontMetrics
        val textH = (fm.descent - fm.ascent).coerceAtLeast(32f)
        val pad = 24f
        val bmpW = (textW + pad * 2).toInt().coerceIn(32, 2048)
        val bmpH = (textH + pad * 2).toInt().coerceIn(32, 1024)
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawText(safeText, pad, pad - fm.ascent, paint)
        return bmp
    }
}
