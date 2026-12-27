package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.core.graphics.ColorUtils

/** Shows transparency behind the displayed bitmap without changing its pixels. */
internal class TransparencyBackground(private val image: ImageView) : Drawable() {
    private val imageBounds = RectF()
    private val paint = Paint().apply {
        val context = image.context
        val cell = maxOf(1, (8 * context.resources.displayMetrics.density).toInt())
        val surface = OneUiAppearance.color(context, androidx.appcompat.R.attr.colorBackgroundFloating)
        val foreground = OneUiAppearance.color(context, android.R.attr.textColorSecondary)
        val tile = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
        val tileCanvas = Canvas(tile)
        tileCanvas.drawColor(surface)
        val alternate = Paint().apply { color = ColorUtils.blendARGB(surface, foreground, 0.18f) }
        tileCanvas.drawRect(0f, 0f, cell.toFloat(), cell.toFloat(), alternate)
        tileCanvas.drawRect(cell.toFloat(), cell.toFloat(), cell * 2f, cell * 2f, alternate)
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(canvas: Canvas) {
        // Leave placeholders and the space around a fitted image on the normal surface.
        val bitmap = image.drawable as? BitmapDrawable ?: return
        imageBounds.set(bitmap.bounds)
        image.imageMatrix.mapRect(imageBounds)
        val save = canvas.save()
        canvas.translate(image.paddingLeft.toFloat(), image.paddingTop.toFloat())
        canvas.clipRect(0, 0, image.width - image.paddingLeft - image.paddingRight,
            image.height - image.paddingTop - image.paddingBottom)
        canvas.drawRect(imageBounds, paint)
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Suppress("DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
