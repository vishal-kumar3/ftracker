package com.ftracker.mobile.core.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.Px
import androidx.recyclerview.widget.RecyclerView

/**
 * Draws consecutive rows with the same [groupOf] key as one outlined card with hairlines between rows, so long
 * grouped lists can stay virtualised. A null key (headers and other standalone views) draws nothing.
 */
class GroupedCardDecoration(
    @ColorInt fillColor: Int,
    @ColorInt strokeColor: Int,
    @Px private val radius: Float,
    @Px private val stroke: Int,
    @Px private val dividerInset: Int,
    @Px private val gapAfterGroup: Int,
    private val groupOf: (position: Int) -> Any?
) : RecyclerView.ItemDecoration() {
    private val fill: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val outline: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.STROKE
        strokeWidth = stroke.toFloat()
    }
    private val divider: Paint = Paint().apply { color = strokeColor }
    private val bounds: RectF = RectF()

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State): Unit {
        val position: Int = parent.getChildAdapterPosition(view)
        val group: Any = position.takeIf { it != RecyclerView.NO_POSITION }?.let(groupOf) ?: return
        outRect.bottom = if (isLast(position, group, parent)) gapAfterGroup else stroke
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State): Unit {
        drawCards(canvas, parent, fill, 0f)
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State): Unit {
        drawCards(canvas, parent, outline, stroke / 2f)
    }

    private fun drawCards(canvas: Canvas, parent: RecyclerView, paint: Paint, inset: Float): Unit {
        for (index: Int in 0 until parent.childCount) {
            val child: View = parent.getChildAt(index)
            val position: Int = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            val group: Any = groupOf(position) ?: continue
            val isFirst: Boolean = position == 0 || groupOf(position - 1) != group
            val isLast: Boolean = isLast(position, group, parent)
            val top: Float = child.top + child.translationY
            val bottom: Float = child.bottom + child.translationY + if (isLast) 0 else stroke
            // Open edges are pushed past the clip, so only a group's ends get corners and a border.
            val overshoot: Float = radius + stroke
            bounds.set(
                child.left + inset,
                if (isFirst) top + inset else top - overshoot,
                child.right - inset,
                if (isLast) bottom - inset else bottom + overshoot
            )
            canvas.save()
            canvas.clipRect(child.left.toFloat(), top, child.right.toFloat(), bottom)
            canvas.drawRoundRect(bounds, radius, radius, paint)
            canvas.restore()
            if (paint === outline && !isLast) {
                canvas.drawRect(
                    (child.left + dividerInset).toFloat(),
                    bottom - stroke,
                    (child.right - dividerInset).toFloat(),
                    bottom,
                    divider
                )
            }
        }
    }

    private fun isLast(position: Int, group: Any, parent: RecyclerView): Boolean =
        position >= (parent.adapter?.itemCount ?: 0) - 1 || groupOf(position + 1) != group
}
