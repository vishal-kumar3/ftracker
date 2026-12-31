package com.ftracker.mobile.feature.home.presentation

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.ftracker.mobile.R
import kotlin.math.min

/** Running total by day with a dashed budget line. The host view carries the spoken takeaway. */
class RunningSpendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private var totals: List<Long> = emptyList()
    private var days: Int = 0
    private var budgetMinor: Long? = null
    private var budgetLabel: String = ""
    private val barPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val linePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.card_on_ink)
        strokeWidth = resources.getDimension(R.dimen.comp_stroke)
        val dash: Float = resources.getDimension(R.dimen.space_2)
        pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
    }
    private val textPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_on_ink)
        textSize = resources.getDimension(R.dimen.home_chart_label_size)
        typeface = ResourcesCompat.getFont(context, R.font.geist_regular)
    }
    private val emptyPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.card_on_ink)
        textSize = resources.getDimension(R.dimen.home_chart_label_size)
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.geist_regular)
    }

    var inkColor: Int = ContextCompat.getColor(context, R.color.card_on_ink)
        set(value: Int) {
            field = value
            linePaint.color = value
            textPaint.color = value
            emptyPaint.color = value
            invalidate()
        }

    fun submit(runningTotals: List<Long>, periodDays: Int, capMinor: Long?, capLabel: String): Unit {
        totals = runningTotals
        days = periodDays
        budgetMinor = capMinor?.takeIf { value -> value > 0L }
        budgetLabel = capLabel
        invalidate()
    }

    override fun onDraw(canvas: Canvas): Unit {
        super.onDraw(canvas)
        if (days <= 0 || width <= 0 || height <= 0) {
            return
        }
        if (totals.isEmpty()) {
            val message: String = context.getString(R.string.home_chart_no_data)
            val baseline: Float = (height - emptyPaint.ascent() - emptyPaint.descent()) / 2f
            canvas.drawText(message, width / 2f, baseline, emptyPaint)
            return
        }
        val cap: Long? = budgetMinor
        val headroom: Float = if (cap == null) 0f else textPaint.fontSpacing
        val peak: Long = maxOf(totals.maxOrNull() ?: 0L, cap ?: 0L, 1L)
        val slot: Float = width.toFloat() / days
        val barWidth: Float = min(slot * BAR_FRACTION, resources.getDimension(R.dimen.space_4))
        val bottom: Float = height - barWidth / 2f
        val span: Float = (bottom - headroom - barWidth / 2f).coerceAtLeast(0f)
        barPaint.strokeWidth = barWidth
        for (index: Int in 0 until days) {
            val total: Long? = totals.getOrNull(index)
            barPaint.color = when {
                total == null -> ContextCompat.getColor(context, R.color.home_paper_future)
                cap != null && total > cap -> ContextCompat.getColor(context, R.color.home_paper_over)
                else -> inkColor
            }
            val x: Float = slot * index + slot / 2f
            val barHeight: Float = if (total == null) barWidth else maxOf(span * total / peak, 1f)
            canvas.drawLine(x, bottom, x, bottom - barHeight, barPaint)
        }
        if (cap != null) {
            val y: Float = bottom - span * cap / peak
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
            canvas.drawText(budgetLabel, 0f, y - textPaint.descent() - linePaint.strokeWidth, textPaint)
        }
    }

    private companion object {
        const val BAR_FRACTION: Float = 0.55f
    }
}
