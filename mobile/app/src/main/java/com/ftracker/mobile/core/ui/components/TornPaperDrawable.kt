package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.ftracker.mobile.R

/** Cream receipt: rounded top corners and a zigzag torn bottom edge. */
class TornPaperDrawable(context: Context) : Drawable() {
    private val radius: Float = context.resources.getDimension(R.dimen.radius_group)
    private val tooth: Float = context.resources.getDimension(R.dimen.space_12)
    private val topColor: Int = ContextCompat.getColor(context, R.color.screens_paper_top)
    private val bottomColor: Int = ContextCompat.getColor(context, R.color.screens_paper_bottom)
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path: Path = Path()

    override fun onBoundsChange(bounds: Rect): Unit {
        val width: Float = bounds.width().toFloat()
        val height: Float = bounds.height().toFloat()
        val depth: Float = tooth / 2f
        val teeth: Int = (width / tooth).toInt().coerceAtLeast(1)
        val step: Float = width / teeth
        path.rewind()
        path.moveTo(0f, radius)
        path.quadTo(0f, 0f, radius, 0f)
        path.lineTo(width - radius, 0f)
        path.quadTo(width, 0f, width, radius)
        path.lineTo(width, height - depth)
        for (index: Int in teeth downTo 1) {
            path.lineTo((index - 0.5f) * step, height)
            path.lineTo((index - 1) * step, height - depth)
        }
        path.close()
        paint.shader = LinearGradient(0f, 0f, 0f, height, topColor, bottomColor, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas): Unit {
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int): Unit {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?): Unit {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
