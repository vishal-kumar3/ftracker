package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentTransactionRowBinding

enum class TransactionKind { DEFAULT, CREDIT, REFUND, DUPLICATE, UNKNOWN, PENDING, TRANSFER }

data class TransactionRowModel(
    val title: String,
    val subtitle: String,
    val amountMinor: Long,
    val kind: TransactionKind,
    val categoryId: String?,
    val caption: String? = null,
    val isAmountMissing: Boolean = false,
    val emoji: String? = null
)

class TransactionRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ConstraintLayout(context, attrs) {
    private val binding: ComponentTransactionRowBinding = ComponentTransactionRowBinding.inflate(
        LayoutInflater.from(context),
        this
    )

    init {
        val horizontal: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        val vertical: Int = resources.getDimensionPixelSize(R.dimen.space_12)
        setPadding(horizontal, vertical, horizontal, vertical)
        minimumHeight = resources.getDimensionPixelSize(R.dimen.space_64)
    }

    fun bind(model: TransactionRowModel): Unit {
        val visual: CategoryVisual = when (model.kind) {
            TransactionKind.DUPLICATE -> CategoryVisual(
                R.drawable.ic_layers,
                R.color.c_status_duplicate,
                R.color.c_status_duplicate_subtle
            )
            TransactionKind.UNKNOWN -> CategoryVisual(
                R.drawable.ic_circle_dashed,
                R.color.c_text_tertiary,
                R.color.c_surface_sunken
            )
            else -> CategoryVisuals.forId(model.categoryId)
        }
        val usesCategoryGlyph: Boolean = model.kind != TransactionKind.DUPLICATE && model.kind != TransactionKind.UNKNOWN
        CategoryVisuals.bindTile(
            tile = binding.transactionTile,
            icon = binding.transactionIcon,
            emojiView = binding.transactionEmoji,
            visual = visual,
            emoji = model.emoji?.takeIf { usesCategoryGlyph }
        )
        binding.transactionTitle.text = model.title
        binding.transactionSubtitle.text = model.subtitle
        val tone: AmountTone = when (model.kind) {
            TransactionKind.CREDIT, TransactionKind.REFUND -> AmountTone.CREDIT
            TransactionKind.TRANSFER -> AmountTone.NEUTRAL
            else -> AmountTone.DEBIT
        }
        binding.transactionAmount.isVisible = !model.isAmountMissing
        if (!model.isAmountMissing) {
            binding.transactionAmount.size = AmountSize.S
            binding.transactionAmount.bind(
                AmountModel(
                    amountMinor = model.amountMinor,
                    tone = tone,
                    isSigned = true,
                    isStruck = model.kind == TransactionKind.DUPLICATE
                )
            )
        }
        val caption: String = model.caption ?: when (model.kind) {
            TransactionKind.DUPLICATE -> context.getString(R.string.component_not_counted)
            TransactionKind.UNKNOWN -> context.getString(R.string.component_add_merchant)
            TransactionKind.PENDING -> context.getString(R.string.component_needs_review)
            else -> ""
        }
        binding.transactionCaption.isVisible = caption.isNotEmpty()
        binding.transactionCaption.text = caption
        val captionColor: Int = when (model.kind) {
            TransactionKind.DUPLICATE -> R.color.c_status_duplicate
            TransactionKind.UNKNOWN, TransactionKind.PENDING -> R.color.c_accent_default
            else -> R.color.c_text_tertiary
        }
        binding.transactionCaption.setTextColor(ContextCompat.getColor(context, captionColor))
        contentDescription = joinContentDescription(
            listOf(
                model.title,
                if (model.isAmountMissing) model.caption else binding.transactionAmount.contentDescription?.toString(),
                caption,
                model.subtitle
            )
        )
    }
}
