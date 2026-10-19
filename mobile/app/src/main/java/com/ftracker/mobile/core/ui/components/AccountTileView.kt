package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ComponentAccountTileBinding
import com.google.android.material.card.MaterialCardView
import java.util.Locale

enum class AccountTileState { UPCOMING, DUE_SOON, OVERDUE, PAID, NEEDS_LIMIT }

data class AccountTileModel(
    val bankCode: String?,
    val name: String,
    val subtitle: String,
    val state: AccountTileState,
    val statusText: String,
    val dueMinor: Long,
    val minLine: String?,
    val usedMinor: Long,
    val limitMinor: Long?
)

class AccountTileView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle
) : MaterialCardView(context, attrs, defStyleAttr) {
    private val binding: ComponentAccountTileBinding = ComponentAccountTileBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var onMarkPaidClick: (() -> Unit)? = null
    private var onUndoPaidClick: (() -> Unit)? = null
    private var onAddLimitClick: (() -> Unit)? = null
    private var onDetailsClick: (() -> Unit)? = null
    private var boundState: AccountTileState = AccountTileState.UPCOMING

    init {
        val pad: Int = resources.getDimensionPixelSize(R.dimen.space_20)
        setContentPadding(pad, pad, pad, pad)
        cardElevation = 0f
        radius = resources.getDimension(R.dimen.radius_lg)
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.c_surface_raised))
        binding.accountPrimaryAction.setOnClickListener {
            if (boundState == AccountTileState.NEEDS_LIMIT) {
                onAddLimitClick?.invoke()
            } else {
                onMarkPaidClick?.invoke()
            }
        }
        binding.accountSecondaryAction.setOnClickListener {
            if (boundState == AccountTileState.PAID) {
                onUndoPaidClick?.invoke()
            } else {
                onDetailsClick?.invoke()
            }
        }
    }

    fun setOnMarkPaidClick(listener: (() -> Unit)?): Unit {
        onMarkPaidClick = listener
    }

    fun setOnUndoPaidClick(listener: (() -> Unit)?): Unit {
        onUndoPaidClick = listener
    }

    fun setOnAddLimitClick(listener: (() -> Unit)?): Unit {
        onAddLimitClick = listener
    }

    fun setOnDetailsClick(listener: (() -> Unit)?): Unit {
        onDetailsClick = listener
    }

    fun bind(model: AccountTileModel): Unit {
        boundState = model.state
        val locale: Locale = Locale.getDefault()
        binding.accountBank.bind(model.bankCode)
        binding.accountName.text = model.name
        binding.accountSubtitle.text = model.subtitle
        val tone: StatusTone = when (model.state) {
            AccountTileState.UPCOMING -> StatusTone.NEUTRAL
            AccountTileState.DUE_SOON -> StatusTone.WARNING
            AccountTileState.OVERDUE -> StatusTone.OVERDUE
            AccountTileState.PAID -> StatusTone.NEUTRAL
            AccountTileState.NEEDS_LIMIT -> StatusTone.ACCENT
        }
        binding.accountStatus.bindStatus(tone, model.statusText)
        val amountTone: AmountTone = when (model.state) {
            AccountTileState.OVERDUE -> AmountTone.OVERDUE
            AccountTileState.PAID -> AmountTone.NEUTRAL
            else -> AmountTone.DEBIT
        }
        binding.accountDue.size = AmountSize.L
        binding.accountDue.bind(
            AmountModel(
                amountMinor = model.dueMinor,
                tone = amountTone,
                isStruck = model.state == AccountTileState.PAID
            )
        )
        binding.accountMinLine.isVisible = !model.minLine.isNullOrBlank()
        binding.accountMinLine.text = model.minLine.orEmpty()
        val limit: Long? = model.limitMinor?.takeIf { value: Long -> value > 0L }
        val needsLimit: Boolean = model.state == AccountTileState.NEEDS_LIMIT || limit == null
        binding.accountUtilisation.isVisible = !needsLimit
        binding.accountLimitPrompt.isVisible = model.state == AccountTileState.NEEDS_LIMIT
        if (limit != null && !needsLimit) {
            val progress: BudgetProgress = BudgetProgress.of(model.usedMinor, limit)
            val shown: Int = progress.percent.coerceAtMost(100)
            binding.accountTrack.setIndicatorColor(
                ContextCompat.getColor(
                    context,
                    if (model.state == AccountTileState.OVERDUE) R.color.c_status_overdue else R.color.c_accent_default
                )
            )
            binding.accountTrack.progress = shown
            val used: String = MoneyFormats.formatAbsolute(model.usedMinor, "INR", locale)
            val cap: String = MoneyFormats.formatAbsolute(limit, "INR", locale)
            binding.accountUsed.text = context.getString(R.string.component_used, used)
            binding.accountLimit.text = context.getString(R.string.component_of_limit, cap)
            binding.accountTrack.contentDescription = binding.accountUsed.text
        }
        val isOverdue: Boolean = model.state == AccountTileState.OVERDUE
        strokeWidth = if (isOverdue) resources.getDimensionPixelSize(R.dimen.comp_stroke_alert) else 0
        strokeColor = ContextCompat.getColor(context, R.color.c_status_overdue)
        when (model.state) {
            AccountTileState.NEEDS_LIMIT -> {
                binding.accountPrimaryAction.isVisible = true
                binding.accountPrimaryAction.text = context.getString(R.string.component_add_limit)
                binding.accountSecondaryAction.text = context.getString(R.string.component_details)
            }
            AccountTileState.PAID -> {
                binding.accountPrimaryAction.isVisible = false
                binding.accountSecondaryAction.text = context.getString(R.string.component_undo_paid)
            }
            else -> {
                binding.accountPrimaryAction.isVisible = true
                binding.accountPrimaryAction.text = context.getString(R.string.component_mark_paid)
                binding.accountSecondaryAction.text = context.getString(R.string.component_details)
            }
        }
    }
}
