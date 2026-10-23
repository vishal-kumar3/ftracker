package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.graphics.Paint
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StyleRes
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import androidx.core.widget.TextViewCompat
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ComponentAmountBinding
import java.util.Locale

enum class AmountTone { DEBIT, CREDIT, NEUTRAL, OVERDUE, ON_HERO }

enum class AmountSize(@StyleRes val wholeStyle: Int, @StyleRes val centsStyle: Int) {
    HERO(R.style.TextAppearance_Ftracker_Money_Hero, R.style.TextAppearance_Ftracker_Money_Cents),
    L(R.style.TextAppearance_Ftracker_Money_L, R.style.TextAppearance_Ftracker_Title_M),
    M(R.style.TextAppearance_Ftracker_Money_M, R.style.TextAppearance_Ftracker_Label_L),
    S(R.style.TextAppearance_Ftracker_Money_S, R.style.TextAppearance_Ftracker_Label_S)
}

data class AmountModel(
    val amountMinor: Long,
    val tone: AmountTone,
    val isSigned: Boolean = false,
    val isStruck: Boolean = false,
    val currencyCode: String = "INR"
)

class AmountView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val binding: ComponentAmountBinding = ComponentAmountBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    var size: AmountSize = AmountSize.M
        set(value) {
            field = value
            applySize()
        }

    init {
        orientation = HORIZONTAL
        isBaselineAligned = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        context.withStyledAttributes(attrs, R.styleable.AmountView) {
            size = AmountSize.entries[getInt(R.styleable.AmountView_amountSize, AmountSize.M.ordinal)]
        }
    }

    fun bind(model: AmountModel): Unit {
        val locale: Locale = Locale.getDefault()
        val absoluteMinor: Long = kotlin.math.abs(model.amountMinor)
        val type: TransactionType? = if (!model.isSigned) {
            null
        } else {
            when (model.tone) {
                AmountTone.CREDIT -> TransactionType.CREDIT
                AmountTone.DEBIT, AmountTone.OVERDUE -> TransactionType.DEBIT
                AmountTone.NEUTRAL, AmountTone.ON_HERO -> TransactionType.TRANSFER
            }
        }
        val formatted: String = MoneyFormats.formatSignedAmount(
            absoluteMinor,
            model.currencyCode,
            type,
            locale
        )
        val parts: AmountParts = AmountText.split(formatted, locale)
        binding.amountWhole.text = parts.whole
        binding.amountCents.text = parts.cents
        val wholeColor: Int = ContextCompat.getColor(
            context,
            when {
                model.isStruck -> R.color.c_text_tertiary
                model.tone == AmountTone.CREDIT -> R.color.c_money_credit
                model.tone == AmountTone.OVERDUE -> R.color.c_status_overdue
                model.tone == AmountTone.NEUTRAL -> R.color.c_text_primary
                model.tone == AmountTone.ON_HERO -> R.color.c_text_on_hero
                else -> R.color.c_money_debit
            }
        )
        val centsColor: Int = when {
            model.tone == AmountTone.ON_HERO -> wholeColor
            model.tone == AmountTone.CREDIT && !model.isStruck -> wholeColor
            else -> ContextCompat.getColor(context, R.color.c_text_tertiary)
        }
        binding.amountWhole.setTextColor(wholeColor)
        binding.amountCents.setTextColor(centsColor)
        listOf(binding.amountWhole, binding.amountCents).forEach { view: TextView ->
            view.paintFlags = if (model.isStruck) {
                view.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                view.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
        }
        val absolute: String = MoneyFormats.formatAbsolute(absoluteMinor, model.currencyCode, locale)
        contentDescription = context.getString(
            when (model.tone) {
                AmountTone.CREDIT -> R.string.component_amount_credit
                AmountTone.NEUTRAL -> R.string.component_amount_neutral
                else -> R.string.component_amount_debit
            },
            absolute
        )
    }

    private fun applySize(): Unit {
        TextViewCompat.setTextAppearance(binding.amountWhole, size.wholeStyle)
        TextViewCompat.setTextAppearance(binding.amountCents, size.centsStyle)
    }
}
