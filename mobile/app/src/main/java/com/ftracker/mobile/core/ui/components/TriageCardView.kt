package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentTriageCardBinding

enum class TriageKind { DEFAULT, DUPLICATE, CREDIT, UNKNOWN }

data class TriageCardModel(
    val bankCode: String?,
    val accountLabel: String,
    val timeLabel: String,
    val amount: AmountModel,
    val merchant: String,
    val isMerchantUnknown: Boolean,
    val meta: String,
    val kind: TriageKind,
    val duplicateBody: String? = null,
    /** "Same as …" button label naming the twin; null keeps the default label. */
    val duplicateSameAsLabel: String? = null,
    val creditPillText: String? = null,
    val rawAlert: String? = null,
    val alertSource: String? = null
)

class TriageCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    private val binding: ComponentTriageCardBinding = ComponentTriageCardBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var isAlertExpanded: Boolean = false
    private var swipeProgress: Float = 0f
    var isCompact: Boolean = false
        set(value) {
            field = value
            applyAlert()
        }
    private var onKeepBothClick: (() -> Unit)? = null
    private var onDiscardDuplicateClick: (() -> Unit)? = null
    private var onAddMerchantClick: (() -> Unit)? = null
    private var onWhichAccountClick: (() -> Unit)? = null

    init {
        binding.triageKeepBoth.setOnClickListener { onKeepBothClick?.invoke() }
        binding.triageDiscardDuplicate.setOnClickListener { onDiscardDuplicateClick?.invoke() }
        binding.triageUnknown.setOnClickListener { onAddMerchantClick?.invoke() }
        binding.triageAccountPrompt.setOnClickListener { onWhichAccountClick?.invoke() }
        binding.triageAlertToggle.setOnClickListener {
            isAlertExpanded = !isAlertExpanded
            applyAlert()
        }
        binding.revealStart.clipToOutline = true
        binding.revealEnd.clipToOutline = true
    }

    fun setRevealCategory(label: String?): Unit {
        val hasLabel: Boolean = !label.isNullOrBlank()
        binding.revealStartSubtitle.isVisible = hasLabel
        if (hasLabel) {
            binding.revealStartSubtitle.text = context.getString(R.string.component_swipe_as, label)
        }
    }

    fun setOnKeepBothClick(listener: (() -> Unit)?): Unit {
        onKeepBothClick = listener
    }

    fun setOnDiscardDuplicateClick(listener: (() -> Unit)?): Unit {
        onDiscardDuplicateClick = listener
    }

    fun setOnAddMerchantClick(listener: (() -> Unit)?): Unit {
        onAddMerchantClick = listener
    }
    fun setOnWhichAccountClick(listener: (() -> Unit)?): Unit {
        onWhichAccountClick = listener
    }
    fun setAccountPromptVisible(isVisible: Boolean): Unit {
        binding.triageAccountPrompt.isVisible = isVisible
    }

    fun bind(model: TriageCardModel): Unit {
        isAlertExpanded = false
        binding.triageBank.bind(model.bankCode)
        binding.triageAccount.text = model.accountLabel
        binding.triageTime.text = model.timeLabel
        binding.triageAmount.size = AmountSize.HERO
        binding.triageAmount.bind(model.amount)
        binding.triageMerchant.text = if (model.isMerchantUnknown) {
            context.getString(R.string.component_unknown_merchant)
        } else {
            model.merchant
        }
        TextViewCompat.setTextAppearance(
            binding.triageMerchant,
            if (model.isMerchantUnknown) {
                R.style.TextAppearance_Ftracker_Display_Italic
            } else {
                R.style.TextAppearance_Ftracker_Display_M
            }
        )
        binding.triageMeta.text = model.meta
        binding.triageDuplicate.isVisible = model.kind == TriageKind.DUPLICATE
        binding.triageDuplicateBody.text = model.duplicateBody.orEmpty()
        binding.triageDiscardDuplicate.text = model.duplicateSameAsLabel
            ?: context.getString(R.string.component_discard_this)
        binding.triageCreditPill.isVisible = model.kind == TriageKind.CREDIT && !model.creditPillText.isNullOrBlank()
        if (binding.triageCreditPill.isVisible) {
            binding.triageCreditPill.bindStatus(StatusTone.CREDIT, model.creditPillText.orEmpty())
        }
        binding.triageUnknown.isVisible = model.kind == TriageKind.UNKNOWN || model.isMerchantUnknown
        val hasAlert: Boolean = !model.rawAlert.isNullOrBlank()
        binding.triageAlertToggle.isVisible = hasAlert
        binding.triageAlertText.text = model.rawAlert.orEmpty()
        binding.triageAlertCollapsed.text = model.rawAlert.orEmpty()
        binding.triageAlertSource.text = model.alertSource.orEmpty()
        binding.triageAlertSource.isVisible = !model.alertSource.isNullOrBlank()
        applyAlert()
    }

    fun setSwipeProgress(progress: Float): Unit {
        swipeProgress = progress.coerceIn(-1f, 1f)
        applySwipe()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int): Unit {
        super.onSizeChanged(w, h, oldw, oldh)
        applySwipe()
    }

    private fun applySwipe(): Unit {
        val clamped: Float = swipeProgress
        binding.triageCard.translationX = clamped * width
        val distancePx: Float = resources.getDimension(R.dimen.comp_swipe_rotate_distance)
        val dragPx: Float = clamped * width
        binding.triageCard.rotation = if (!android.animation.ValueAnimator.areAnimatorsEnabled() || distancePx <= 0f) {
            0f
        } else {
            (dragPx / distancePx).coerceIn(-1f, 1f) * MAX_CARD_ROTATION_DEGREES
        }
        binding.revealStart.isVisible = clamped > 0f
        binding.revealEnd.isVisible = clamped < 0f
        binding.revealStart.alpha = clamped.coerceAtLeast(0f)
        binding.revealEnd.alpha = (-clamped).coerceAtLeast(0f)
    }

    private fun applyAlert(): Unit {
        val hasAlert: Boolean = binding.triageAlertToggle.isVisible
        binding.triageAlertCollapsed.isVisible = hasAlert && !isAlertExpanded && !isCompact
        binding.triageAlertExpanded.isVisible = hasAlert && isAlertExpanded
        // ponytail: cap expanded alert lines so a long body cannot cover the action row. Upgrade: open the full alert in a sheet.
        binding.triageAlertText.maxLines = if (isCompact) COMPACT_ALERT_MAX_LINES else Int.MAX_VALUE
        binding.triageAlertChevron.setImageResource(
            if (isAlertExpanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right
        )
        binding.triageAlertToggle.contentDescription = context.getString(R.string.component_original_alert)
    }

    private companion object {
        private const val MAX_CARD_ROTATION_DEGREES: Float = 4f
        private const val COMPACT_ALERT_MAX_LINES: Int = 4
    }
}
