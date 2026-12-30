package com.ftracker.mobile.core.ui.components

import android.animation.ValueAnimator
import android.animation.ValueAnimator.areAnimatorsEnabled
import android.animation.ValueAnimator.ofInt
import android.content.Context
import android.graphics.Paint
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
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
import java.math.BigInteger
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
    val currencyCode: String = "INR",
    val hideZeroPaise: Boolean = false
)

class AmountView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private var boundModel: AmountModel? = null
    private var displayedAmountMinor: Long? = null
    private var amountAnimator: ValueAnimator? = null
    private var wholeTextSize: Float = 0f
    private var centsTextSize: Float = 0f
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
        val previous: AmountModel? = boundModel
        boundModel = model
        amountAnimator?.cancel()
        if (previous != null && previous.amountMinor != model.amountMinor && areAnimatorsEnabled()) {
            val startAmountMinor: Long = displayedAmountMinor ?: previous.amountMinor
            val animator: ValueAnimator = ofInt(0, AMOUNT_ROLL_STEPS)
            animator.duration = AMOUNT_ROLL_DURATION_MS
            animator.addUpdateListener { valueAnimator: ValueAnimator ->
                val progress: Int = valueAnimator.animatedValue as Int
                render(
                    model,
                    interpolateAmount(startAmountMinor, model.amountMinor, progress),
                    model.amountMinor
                )
            }
            amountAnimator = animator
            animator.start()
        } else {
            render(model, model.amountMinor, model.amountMinor)
        }
    }

    private fun render(model: AmountModel, amountMinor: Long, accessibilityAmountMinor: Long): Unit {
        displayedAmountMinor = amountMinor
        val locale: Locale = Locale.getDefault()
        val absoluteMinor: Long = kotlin.math.abs(amountMinor)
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
        val isWhole: Boolean = model.hideZeroPaise && model.amountMinor % 100L == 0L
        binding.amountCents.text = if (isWhole) "" else parts.cents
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
        val accessibleAmount: String = MoneyFormats.formatAbsolute(
            kotlin.math.abs(accessibilityAmountMinor),
            model.currencyCode,
            locale
        )
        contentDescription = context.getString(
            when (model.tone) {
                AmountTone.CREDIT -> R.string.component_amount_credit
                AmountTone.NEUTRAL -> R.string.component_amount_neutral
                else -> R.string.component_amount_debit
            },
            accessibleAmount
        )
    }

    private fun applySize(): Unit {
        TextViewCompat.setTextAppearance(binding.amountWhole, size.wholeStyle)
        TextViewCompat.setTextAppearance(binding.amountCents, size.centsStyle)
        wholeTextSize = binding.amountWhole.textSize
        centsTextSize = binding.amountCents.textSize
    }

    /** Shrinks both parts when the amount is wider than its space (large text), so paise are never cut off. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int): Unit {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            val needed: Float = naturalWidth(binding.amountWhole, wholeTextSize) +
                naturalWidth(binding.amountCents, centsTextSize)
            val available: Int = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            val scale: Float = if (needed > available && available > 0) (available - 2) / needed else 1f
            scaleText(binding.amountWhole, wholeTextSize * scale)
            scaleText(binding.amountCents, centsTextSize * scale)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun naturalWidth(view: TextView, textSize: Float): Float {
        val paint = TextPaint(view.paint)
        paint.textSize = textSize
        return paint.measureText(view.text.toString())
    }

    private fun scaleText(view: TextView, textSize: Float): Unit {
        if (view.textSize != textSize) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        }
    }

    override fun onDetachedFromWindow(): Unit {
        amountAnimator?.cancel()
        boundModel?.let { model: AmountModel -> render(model, model.amountMinor, model.amountMinor) }
        super.onDetachedFromWindow()
    }

    private fun interpolateAmount(start: Long, end: Long, progress: Int): Long {
        val scale: BigInteger = BigInteger.valueOf(AMOUNT_ROLL_STEPS.toLong())
        val startWeight: BigInteger = BigInteger.valueOf((AMOUNT_ROLL_STEPS - progress).toLong())
        val endWeight: BigInteger = BigInteger.valueOf(progress.toLong())
        return BigInteger.valueOf(start)
            .multiply(startWeight)
            .add(BigInteger.valueOf(end).multiply(endWeight))
            .divide(scale)
            .toLong()
    }

    private companion object {
        const val AMOUNT_ROLL_DURATION_MS: Long = 450L
        const val AMOUNT_ROLL_STEPS: Int = 1000
    }
}
