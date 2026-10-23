package com.ftracker.mobile.feature.notifications.presentation

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

class InboxItemTouchCallback(
    private val isEnabled: () -> Boolean,
    private val itemAt: (Int) -> TransactionInboxItem?,
    private val onApprove: (TransactionInboxItem) -> Unit,
    private val onReject: (String) -> Unit,
    private val onDismiss: (String) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
    private val textPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val fillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hasLabelSize: Boolean = false

    override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
        if (!isEnabled()) {
            return 0
        }
        val item: TransactionInboxItem = itemAt(viewHolder.bindingAdapterPosition) ?: return 0
        return if (item.hasParsedTransaction && item.transactionId != null) {
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        } else {
            ItemTouchHelper.LEFT
        }
    }

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        return false
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int): Unit {
        val position: Int = viewHolder.bindingAdapterPosition
        val item: TransactionInboxItem = itemAt(position) ?: return
        if (direction == ItemTouchHelper.RIGHT) {
            onApprove(item)
        } else if (item.transactionId != null) {
            onReject(item.transactionId)
        } else {
            onDismiss(item.alertId)
        }
        viewHolder.bindingAdapter?.notifyItemChanged(position)
    }

    override fun onChildDraw(
        canvas: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ): Unit {
        val itemView: View = viewHolder.itemView
        val context = itemView.context
        if (!hasLabelSize) {
            val typed: android.content.res.TypedArray = context.obtainStyledAttributes(
                R.style.TextAppearance_Ftracker_Label_L,
                intArrayOf(android.R.attr.textSize)
            )
            textPaint.textSize = typed.getDimension(0, textPaint.textSize)
            typed.recycle()
            hasLabelSize = true
        }
        textPaint.color = ContextCompat.getColor(context, R.color.c_text_on_accent)
        if (dX > 0f) {
            fillPaint.color = ContextCompat.getColor(context, R.color.c_swipe_approve)
            canvas.drawRect(
                itemView.left.toFloat(),
                itemView.top.toFloat(),
                itemView.left + dX,
                itemView.bottom.toFloat(),
                fillPaint
            )
            drawCenteredLabel(
                canvas,
                itemView,
                context.getString(R.string.inbox_swipe_approve),
                itemView.left + dX / 2f
            )
        } else if (dX < 0f) {
            fillPaint.color = ContextCompat.getColor(context, R.color.c_swipe_discard)
            canvas.drawRect(
                itemView.right + dX,
                itemView.top.toFloat(),
                itemView.right.toFloat(),
                itemView.bottom.toFloat(),
                fillPaint
            )
            drawCenteredLabel(
                canvas,
                itemView,
                context.getString(R.string.inbox_swipe_remove),
                itemView.right + dX / 2f
            )
        }
        super.onChildDraw(canvas, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
    }

    private fun drawCenteredLabel(canvas: Canvas, itemView: View, label: String, centerX: Float): Unit {
        val bounds: Rect = Rect()
        textPaint.getTextBounds(label, 0, label.length, bounds)
        val y: Float = itemView.top + itemView.height / 2f + bounds.height() / 2f
        canvas.drawText(label, centerX, y, textPaint)
    }
}
