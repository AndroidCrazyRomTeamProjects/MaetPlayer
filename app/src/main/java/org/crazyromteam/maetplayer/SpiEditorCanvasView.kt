package org.crazyromteam.maetplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class SpiEditorCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class ToolMode {
        PAN,
        EYEDROPPER,
        BRUSH,
        ERASER,
        FILL,
        OVERLAY
    }

    data class ActiveOverlay(
        var bitmap: Bitmap,
        var centerX: Float,
        var centerY: Float,
        var scale: Float = 1f,
        var rotationDeg: Float = 0f,
        var alpha: Int = 255,
        var tintColor: Int? = null
    )

    var toolMode: ToolMode = ToolMode.PAN
        set(value) {
            field = value
            invalidate()
        }

    // This is an artwork paint value, not the canvas UI accent.
    var brushColor: Int = Color.parseColor("#38BDF8")
    var brushSizePx: Float = 16f
    var fillTolerance: Int = 28

    var onColorPicked: ((color: Int, x: Int, y: Int) -> Unit)? = null
    var onBeforeBitmapMutate: (() -> Unit)? = null
    var onBitmapMutated: (() -> Unit)? = null
    var onFloodFillTap: ((x: Int, y: Int) -> Unit)? = null
    var onOverlayChanged: ((ActiveOverlay?) -> Unit)? = null

    private var workingBitmap: Bitmap? = null
    private var activeOverlay: ActiveOverlay? = null

    // Viewport transform: image coordinates -> view coordinates
    private var viewScale = 1f
    private var viewOffsetX = 0f
    private var viewOffsetY = 0f
    private var initializedViewport = false

    private val checkerPaint: Paint by lazy {
        val tile = 24
        val bmp = Bitmap.createBitmap(tile * 2, tile * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val surface = OneUiAppearance.color(context, androidx.appcompat.R.attr.colorBackgroundFloating)
        val foreground = OneUiAppearance.color(context, android.R.attr.textColorSecondary)
        val dark = Paint().apply { color = surface }
        val light = Paint().apply { color = ColorUtils.blendARGB(surface, foreground, 0.12f) }
        c.drawRect(0f, 0f, tile.toFloat(), tile.toFloat(), light)
        c.drawRect(tile.toFloat(), 0f, tile * 2f, tile.toFloat(), dark)
        c.drawRect(0f, tile.toFloat(), tile.toFloat(), tile * 2f, dark)
        c.drawRect(tile.toFloat(), tile.toFloat(), tile * 2f, tile * 2f, light)
        Paint().apply {
            shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OneUiAppearance.color(context, androidx.appcompat.R.attr.colorControlNormal)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val overlayBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OneUiAppearance.accent(context)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }

    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OneUiAppearance.accent(context)
        style = Paint.Style.FILL
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OneUiAppearance.onAccent(context)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var strokePath: Path? = null
    private var lastImgX = 0f
    private var lastImgY = 0f

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var isMultiTouch = false
    private var draggingOverlay = false
    private var transformingOverlay = false
    private var overlayStartAngle = 0f
    private var overlayStartDist = 1f
    private var overlayInitialScale = 1f
    private var overlayInitialRot = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val factor = detector.scaleFactor
            val newScale = (viewScale * factor).coerceIn(0.15f, 24f)
            val actualFactor = newScale / viewScale
            viewOffsetX = detector.focusX - (detector.focusX - viewOffsetX) * actualFactor
            viewOffsetY = detector.focusY - (detector.focusY - viewOffsetY) * actualFactor
            viewScale = newScale
            invalidate()
            return true
        }
    })

    fun setBitmap(bitmap: Bitmap, resetViewport: Boolean = true) {
        workingBitmap = bitmap
        if (resetViewport) {
            initializedViewport = false
            fitToView()
        }
        invalidate()
    }

    fun getBitmap(): Bitmap? = workingBitmap

    fun setActiveOverlay(overlay: ActiveOverlay?) {
        activeOverlay = overlay
        if (overlay != null) {
            toolMode = ToolMode.OVERLAY
        }
        onOverlayChanged?.invoke(overlay)
        invalidate()
    }

    fun getActiveOverlay(): ActiveOverlay? = activeOverlay

    fun updateOverlayProperties(scale: Float? = null, rotationDeg: Float? = null, alpha: Int? = null, tintColor: Int? = null, clearTint: Boolean = false) {
        val ov = activeOverlay ?: return
        if (scale != null) ov.scale = scale.coerceIn(0.05f, 10f)
        if (rotationDeg != null) ov.rotationDeg = rotationDeg
        if (alpha != null) ov.alpha = alpha.coerceIn(0, 255)
        if (clearTint) ov.tintColor = null else if (tintColor != null) ov.tintColor = tintColor
        invalidate()
    }

    fun commitOverlay(): Boolean {
        val bmp = workingBitmap ?: return false
        val ov = activeOverlay ?: return false
        onBeforeBitmapMutate?.invoke()

        val canvas = Canvas(bmp)
        val matrix = buildOverlayMatrix(ov)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ov.alpha
            ov.tintColor?.let { tint ->
                colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            }
        }
        canvas.drawBitmap(ov.bitmap, matrix, paint)
        activeOverlay = null
        toolMode = ToolMode.PAN
        onOverlayChanged?.invoke(null)
        onBitmapMutated?.invoke()
        invalidate()
        return true
    }

    fun discardOverlay() {
        activeOverlay = null
        if (toolMode == ToolMode.OVERLAY) {
            toolMode = ToolMode.PAN
        }
        onOverlayChanged?.invoke(null)
        invalidate()
    }

    fun fitToView() {
        val bmp = workingBitmap ?: return
        if (width <= 0 || height <= 0) return

        val pad = 32f
        val availW = max(64f, width - pad * 2)
        val availH = max(64f, height - pad * 2)
        viewScale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat()).coerceIn(0.15f, 16f)
        viewOffsetX = (width - bmp.width * viewScale) / 2f
        viewOffsetY = (height - bmp.height * viewScale) / 2f
        initializedViewport = true
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!initializedViewport && workingBitmap != null) {
            fitToView()
        }
    }

    private fun buildOverlayMatrix(ov: ActiveOverlay): Matrix {
        val m = Matrix()
        val halfW = ov.bitmap.width / 2f
        val halfH = ov.bitmap.height / 2f
        m.postTranslate(-halfW, -halfH)
        m.postScale(ov.scale, ov.scale)
        m.postRotate(ov.rotationDeg)
        m.postTranslate(ov.centerX, ov.centerY)
        return m
    }

    private fun viewToImage(vx: Float, vy: Float): Pair<Float, Float> {
        return Pair((vx - viewOffsetX) / viewScale, (vy - viewOffsetY) / viewScale)
    }

    private fun imageToView(ix: Float, iy: Float): Pair<Float, Float> {
        return Pair(ix * viewScale + viewOffsetX, iy * viewScale + viewOffsetY)
    }

    private fun getOverlayHandleViewPos(ov: ActiveOverlay): Pair<Float, Float> {
        val halfW = (ov.bitmap.width * ov.scale) / 2f
        val halfH = (ov.bitmap.height * ov.scale) / 2f
        val rad = Math.toRadians(ov.rotationDeg.toDouble())
        val rx = (halfW * cos(rad) - halfH * sin(rad)).toFloat()
        val ry = (halfW * sin(rad) + halfH * cos(rad)).toFloat()
        return imageToView(ov.centerX + rx, ov.centerY + ry)
    }

    private fun isPointInOverlay(ix: Float, iy: Float, ov: ActiveOverlay): Boolean {
        val dx = ix - ov.centerX
        val dy = iy - ov.centerY
        val rad = Math.toRadians(-ov.rotationDeg.toDouble())
        val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
        val halfW = (ov.bitmap.width * ov.scale) / 2f + (16f / viewScale)
        val halfH = (ov.bitmap.height * ov.scale) / 2f + (16f / viewScale)
        return lx in -halfW..halfW && ly in -halfH..halfH
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = workingBitmap ?: return

        canvas.save()
        canvas.translate(viewOffsetX, viewOffsetY)
        canvas.scale(viewScale, viewScale)

        val imgRect = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
        canvas.drawRect(imgRect, checkerPaint)
        canvas.drawBitmap(bmp, 0f, 0f, bitmapPaint)

        // Draw active freehand preview stroke if drawing
        val path = strokePath
        if (path != null && (toolMode == ToolMode.BRUSH || toolMode == ToolMode.ERASER)) {
            if (toolMode == ToolMode.ERASER) {
                // Show subtle dashed preview for eraser while live-erasing onto bitmap
                strokePaint.xfermode = null
                strokePaint.color = ColorUtils.setAlphaComponent(
                    OneUiAppearance.color(context, android.R.attr.textColorPrimary), 128)
                strokePaint.strokeWidth = 2f / viewScale
                canvas.drawPath(path, strokePaint)
            }
        }

        // Draw active overlay if any
        val ov = activeOverlay
        if (ov != null) {
            val m = buildOverlayMatrix(ov)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = ov.alpha
                ov.tintColor?.let { tint ->
                    colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                }
            }
            canvas.drawBitmap(ov.bitmap, m, p)
        }

        canvas.restore()

        // Draw crisp border around image in view space
        val topLeft = imageToView(0f, 0f)
        val bottomRight = imageToView(bmp.width.toFloat(), bmp.height.toFloat())
        canvas.drawRect(topLeft.first, topLeft.second, bottomRight.first, bottomRight.second, borderPaint)

        // Draw overlay bounding box & resize/rotate handle in view space
        if (ov != null) {
            val halfW = (ov.bitmap.width * ov.scale) / 2f
            val halfH = (ov.bitmap.height * ov.scale) / 2f
            val corners = floatArrayOf(
                -halfW, -halfH,
                 halfW, -halfH,
                 halfW,  halfH,
                -halfW,  halfH
            )
            val m = Matrix()
            m.postRotate(ov.rotationDeg)
            m.postTranslate(ov.centerX, ov.centerY)
            m.postScale(viewScale, viewScale)
            m.postTranslate(viewOffsetX, viewOffsetY)
            m.mapPoints(corners)

            val box = Path().apply {
                moveTo(corners[0], corners[1])
                lineTo(corners[2], corners[3])
                lineTo(corners[4], corners[5])
                lineTo(corners[6], corners[7])
                close()
            }
            canvas.drawPath(box, overlayBoxPaint)

            // Corner handle at bottom-right (corners[4], corners[5])
            val hx = corners[4]
            val hy = corners[5]
            canvas.drawCircle(hx, hy, 18f, handleFillPaint)
            canvas.drawCircle(hx, hy, 18f, handleStrokePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bmp = workingBitmap ?: return false
        scaleDetector.onTouchEvent(event)

        if (event.pointerCount > 1) {
            isMultiTouch = true
            strokePath = null
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isMultiTouch = false
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                lastTouchY = event.y

                val (ix, iy) = viewToImage(event.x, event.y)

                val ov = activeOverlay
                if (toolMode == ToolMode.OVERLAY && ov != null) {
                    val (hx, hy) = getOverlayHandleViewPos(ov)
                    if (hypot(event.x - hx, event.y - hy) <= 44f) {
                        transformingOverlay = true
                        val (cx, cy) = imageToView(ov.centerX, ov.centerY)
                        overlayStartDist = max(10f, hypot(event.x - cx, event.y - cy))
                        overlayStartAngle = Math.toDegrees(atan2((event.y - cy).toDouble(), (event.x - cx).toDouble())).toFloat()
                        overlayInitialScale = ov.scale
                        overlayInitialRot = ov.rotationDeg
                        return true
                    } else if (isPointInOverlay(ix, iy, ov)) {
                        draggingOverlay = true
                        return true
                    }
                }

                when (toolMode) {
                    ToolMode.EYEDROPPER -> {
                        pickColorAt(bmp, ix, iy)
                    }
                    ToolMode.FILL -> {
                        val px = ix.toInt()
                        val py = iy.toInt()
                        if (px in 0 until bmp.width && py in 0 until bmp.height) {
                            onFloodFillTap?.invoke(px, py)
                        }
                    }
                    ToolMode.BRUSH, ToolMode.ERASER -> {
                        onBeforeBitmapMutate?.invoke()
                        lastImgX = ix
                        lastImgY = iy
                        strokePath = Path().apply { moveTo(ix, iy) }
                        drawSegmentOnBitmap(bmp, ix, iy, ix, iy)
                        invalidate()
                    }
                    else -> {}
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (isMultiTouch || scaleDetector.isInProgress) {
                    // Two-finger pan
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    if (hypot(dx, dy) < 160f) {
                        viewOffsetX += dx
                        viewOffsetY += dy
                        invalidate()
                    }
                    lastTouchX = event.x
                    lastTouchY = event.y
                    return true
                }

                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val ex = event.getX(idx)
                val ey = event.getY(idx)
                val dx = ex - lastTouchX
                val dy = ey - lastTouchY
                lastTouchX = ex
                lastTouchY = ey

                val ov = activeOverlay
                if (transformingOverlay && ov != null) {
                    val (cx, cy) = imageToView(ov.centerX, ov.centerY)
                    val curDist = max(10f, hypot(ex - cx, ey - cy))
                    val curAngle = Math.toDegrees(atan2((ey - cy).toDouble(), (ex - cx).toDouble())).toFloat()
                    ov.scale = (overlayInitialScale * (curDist / overlayStartDist)).coerceIn(0.05f, 10f)
                    ov.rotationDeg = overlayInitialRot + (curAngle - overlayStartAngle)
                    onOverlayChanged?.invoke(ov)
                    invalidate()
                    return true
                }

                if (draggingOverlay && ov != null) {
                    ov.centerX += dx / viewScale
                    ov.centerY += dy / viewScale
                    onOverlayChanged?.invoke(ov)
                    invalidate()
                    return true
                }

                when (toolMode) {
                    ToolMode.PAN, ToolMode.OVERLAY -> {
                        viewOffsetX += dx
                        viewOffsetY += dy
                        invalidate()
                    }
                    ToolMode.EYEDROPPER -> {
                        val (ix, iy) = viewToImage(ex, ey)
                        pickColorAt(bmp, ix, iy)
                    }
                    ToolMode.BRUSH, ToolMode.ERASER -> {
                        val (ix, iy) = viewToImage(ex, ey)
                        strokePath?.lineTo(ix, iy)
                        drawSegmentOnBitmap(bmp, lastImgX, lastImgY, ix, iy)
                        lastImgX = ix
                        lastImgY = iy
                        invalidate()
                    }
                    else -> {}
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if ((toolMode == ToolMode.BRUSH || toolMode == ToolMode.ERASER) && strokePath != null && !isMultiTouch) {
                    onBitmapMutated?.invoke()
                }
                strokePath = null
                draggingOverlay = false
                transformingOverlay = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                isMultiTouch = false
                invalidate()
            }
        }
        return true
    }

    private fun pickColorAt(bmp: Bitmap, ix: Float, iy: Float) {
        val x = ix.toInt()
        val y = iy.toInt()
        if (x in 0 until bmp.width && y in 0 until bmp.height) {
            val color = bmp.getPixel(x, y)
            onColorPicked?.invoke(color, x, y)
        }
    }

    private fun drawSegmentOnBitmap(bmp: Bitmap, x1: Float, y1: Float, x2: Float, y2: Float) {
        val canvas = Canvas(bmp)
        strokePaint.strokeWidth = brushSizePx
        if (toolMode == ToolMode.ERASER) {
            strokePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            strokePaint.color = Color.TRANSPARENT
        } else {
            strokePaint.xfermode = null
            strokePaint.color = brushColor
        }
        if (x1 == x2 && y1 == y2) {
            canvas.drawPoint(x1, y1, strokePaint)
        } else {
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
        }
    }
}
