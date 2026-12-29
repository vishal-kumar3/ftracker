package com.ftracker.mobile.feature.accounts.presentation

import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.databinding.SheetRecordPaymentBinding
import com.ftracker.mobile.databinding.SheetThingsToNoteBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class RecordPaymentSheet : BottomSheetDialogFragment() {
    private var _binding: SheetRecordPaymentBinding? = null
    private val binding: SheetRecordPaymentBinding
        get() = requireNotNull(_binding)
    private var statement: CardStatementEntity? = null
    private var account: AccountEntity? = null
    private var choice: PaymentChoice = PaymentChoice.FULL
    private var isSubmitting: Boolean = false
    private var showThingsAfterDismiss: Boolean = false
    private var thingsManager: FragmentManager? = null
    private val accountRepository: AccountRepository
        get() = (requireActivity().application as FtrackerApplication).accountRepository

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetRecordPaymentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        choice = PaymentChoice.FULL
        isSubmitting = false
        binding.paymentHeader.bind(getString(R.string.component_payment_title))
        binding.paymentHeader.setOnCloseClick { dismiss() }
        binding.paymentThingsToNoteText.paintFlags =
            binding.paymentThingsToNoteText.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        binding.paymentThingsToNoteButton.contentDescription =
            getString(R.string.component_payment_things_to_note)
        binding.paymentThingsToNoteButton.setOnClickListener { openThingsToNote() }
        binding.paymentFullTile.setOnClickListener { select(PaymentChoice.FULL) }
        binding.paymentOtherTile.setOnClickListener { select(PaymentChoice.OTHER) }
        binding.paymentSubmit.setOnClickListener { submitPayment() }
        binding.paymentNumpad.setOnAmountChangedListener { renderPayment() }
        binding.paymentMinimum.setOnClickListener {
            val current: CardStatementEntity? = statement
            if (current != null) {
                binding.paymentNumpad.setAmountMinor(remainingMinimumMinor(current))
            }
        }
        binding.paymentHalf.setOnClickListener {
            val current: CardStatementEntity? = statement
            if (current != null) {
                binding.paymentNumpad.setAmountMinor(remainingMinor(current) / 2L)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    accountRepository.observeStatements(),
                    accountRepository.observeAccounts()
                ) { statements: List<CardStatementEntity>, accounts: List<AccountEntity> ->
                    val statementId: String = requireArguments().getString(ARG_STATEMENT_ID).orEmpty()
                    val currentStatement: CardStatementEntity? = statements.firstOrNull { item: CardStatementEntity ->
                        item.id == statementId && item.deletedAtEpochMs == null
                    }
                    currentStatement to accounts.firstOrNull { item: AccountEntity ->
                        item.id == currentStatement?.accountId && item.deletedAtEpochMs == null
                    }
                }.collect { result: Pair<CardStatementEntity?, AccountEntity?> ->
                    if (result.first == null) {
                        dismissAllowingStateLoss()
                    } else {
                        statement = result.first
                        account = result.second
                        renderPayment()
                    }
                }
            }
        }
    }

    override fun onDismiss(dialog: DialogInterface): Unit {
        super.onDismiss(dialog)
        if (showThingsAfterDismiss) {
            showThingsAfterDismiss = false
            Handler(Looper.getMainLooper()).post {
                thingsManager?.let { manager: FragmentManager -> ThingsToNoteSheet.show(manager) }
                thingsManager = null
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding.paymentNumpad.setOnAmountChangedListener(null)
        _binding = null
        super.onDestroyView()
    }

    private fun select(paymentChoice: PaymentChoice): Unit {
        if (choice == paymentChoice) {
            return
        }
        choice = paymentChoice
        renderPayment()
    }

    private fun renderPayment(): Unit {
        val current: CardStatementEntity = statement ?: return
        val outstandingMinor: Long = remainingMinor(current)
        val currencyCode: String = account?.currencyCode ?: "INR"
        val isFull: Boolean = choice == PaymentChoice.FULL
        val amountMinor: Long = if (isFull) outstandingMinor else binding.paymentNumpad.amountMinor
        val amountText: String = MoneyFormats.formatAbsolute(amountMinor, currencyCode)
        val outstandingText: String = MoneyFormats.formatAbsolute(outstandingMinor, currencyCode)
        val dueDateText: String = formatDate(current.dueDateEpochMs, "d MMMM")
        val fullBackground: Int = ContextCompat.getColor(
            requireContext(),
            if (isFull) R.color.c_accent_default else R.color.c_surface_sunken
        )
        val fullText: Int = ContextCompat.getColor(
            requireContext(),
            if (isFull) R.color.c_text_on_accent else R.color.c_text_primary
        )
        val otherBackground: Int = ContextCompat.getColor(
            requireContext(),
            if (isFull) R.color.c_surface_sunken else R.color.c_accent_default
        )
        val otherText: Int = ContextCompat.getColor(
            requireContext(),
            if (isFull) R.color.c_text_primary else R.color.c_text_on_accent
        )
        binding.paymentFullTile.setCardBackgroundColor(fullBackground)
        binding.paymentFullLabel.setTextColor(fullText)
        binding.paymentFullAmount.setTextColor(fullText)
        binding.paymentFullIndicator.isVisible = isFull
        binding.paymentOtherTile.setCardBackgroundColor(otherBackground)
        binding.paymentOtherLabel.setTextColor(otherText)
        binding.paymentOtherAmount.setTextColor(otherText)
        binding.paymentOtherAmount.text = if (binding.paymentNumpad.amountMinor == 0L) {
            getString(R.string.component_payment_you_choose)
        } else {
            MoneyFormats.formatAbsolute(binding.paymentNumpad.amountMinor, currencyCode)
        }
        binding.paymentOtherIndicator.setCardBackgroundColor(otherBackground)
        binding.paymentOtherIndicator.strokeWidth = if (isFull) {
            resources.getDimensionPixelSize(R.dimen.comp_stroke)
        } else {
            0
        }
        binding.paymentOtherIndicator.setStrokeColor(ColorStateList.valueOf(
            ContextCompat.getColor(
                requireContext(),
                if (isFull) R.color.c_text_tertiary else R.color.c_accent_default
            )
        ))
        binding.paymentOtherCheck.isVisible = !isFull
        binding.paymentOtherCheck.imageTintList = ColorStateList.valueOf(otherText)
        binding.paymentShortcuts.isVisible = !isFull
        binding.paymentNumpad.isVisible = !isFull
        val minimumMinor: Long? = if (current.minimumDueMinor == null) {
            null
        } else {
            remainingMinimumMinor(current)
        }
        binding.paymentMinimum.isVisible = !isFull && minimumMinor != null && minimumMinor > 0L
        if (minimumMinor != null) {
            binding.paymentMinimum.text = getString(
                R.string.component_payment_minimum,
                MoneyFormats.formatAbsolute(minimumMinor, currencyCode)
            )
        }
        binding.paymentHalf.text = getString(
            R.string.component_payment_half,
            MoneyFormats.formatAbsolute(outstandingMinor / 2L, currencyCode)
        )
        binding.paymentFullTile.contentDescription = getString(
            R.string.component_payment_option_a11y,
            getString(R.string.component_payment_full_bill),
            outstandingText
        )
        binding.paymentOtherTile.contentDescription = getString(
            R.string.component_payment_option_a11y,
            getString(R.string.component_payment_other_amount),
            binding.paymentOtherAmount.text
        )
        ViewCompat.setStateDescription(
            binding.paymentFullTile,
            if (isFull) getString(R.string.component_selected) else null
        )
        ViewCompat.setStateDescription(
            binding.paymentOtherTile,
            if (!isFull) getString(R.string.component_selected) else null
        )
        val isOverOutstanding: Boolean = amountMinor > outstandingMinor
        val isPayable: Boolean = outstandingMinor > 0L && amountMinor > 0L && !isOverOutstanding
        binding.paymentSubmit.text = getString(R.string.component_payment_mark_paid, amountText)
        binding.paymentSubmit.isEnabled = !isSubmitting && isPayable
        binding.paymentEffectIcon.setImageResource(
            if (isFull || (outstandingMinor > 0L && amountMinor == outstandingMinor)) {
                R.drawable.ic_v3_check
            } else {
                R.drawable.ic_v3_info
            }
        )
        binding.paymentEffectIcon.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(
                requireContext(),
                if (isFull || (outstandingMinor > 0L && amountMinor == outstandingMinor)) {
                    R.color.c_money_credit
                } else {
                    R.color.c_status_warning
                }
            )
        )
        when {
            outstandingMinor == 0L -> {
                binding.paymentEffectTitle.text = getString(R.string.component_payment_already_paid)
                binding.paymentEffectBody.text = ""
            }
            isFull || amountMinor == outstandingMinor -> {
                binding.paymentEffectTitle.text = getString(R.string.component_payment_nothing_left)
                binding.paymentEffectBody.text = getString(
                    R.string.component_payment_reminders_stop,
                    dueDateText
                )
            }
            amountMinor <= 0L -> {
                binding.paymentEffectTitle.text = getString(R.string.component_payment_enter_amount)
                binding.paymentEffectBody.text = ""
            }
            isOverOutstanding -> {
                binding.paymentEffectTitle.text = getString(
                    R.string.component_payment_amount_too_large,
                    outstandingText
                )
                binding.paymentEffectBody.text = ""
            }
            else -> {
                val leftMinor: Long = outstandingMinor - amountMinor
                binding.paymentEffectTitle.text = getString(
                    R.string.component_payment_left_by,
                    MoneyFormats.formatAbsolute(leftMinor, currencyCode),
                    dueDateText
                )
                binding.paymentEffectBody.text = when {
                    minimumMinor == null || minimumMinor == 0L ->
                        getString(R.string.component_payment_partial_without_minimum)
                    amountMinor >= minimumMinor ->
                        getString(R.string.component_payment_partial_above_minimum)
                    else -> getString(R.string.component_payment_partial_below_minimum)
                }
            }
        }
        binding.paymentEffectBody.isVisible = binding.paymentEffectBody.text.isNotBlank()
        binding.paymentBankWarning.isVisible = isFull
        binding.paymentThingsToNoteButton.isVisible = isFull
        val accountName: String = account?.displayName ?: getString(R.string.component_payment_credit_card)
        val statementMonth: String = formatDate(
            current.statementDateEpochMs ?: current.dueDateEpochMs,
            "MMMM"
        )
        binding.paymentAccountName.text = getString(
            R.string.component_payment_bill_label,
            accountName,
            statementMonth
        )
        val look: CardLook = CardLook.of(account?.colorHex, current.accountId)
        binding.paymentCardArt.setImageResource(
            when (look) {
                CardLook.INK -> R.drawable.art_card_ink
                CardLook.PLUM -> R.drawable.art_card_plum
                CardLook.EMBER -> R.drawable.art_card_ember
                CardLook.TEAL -> R.drawable.art_card_teal
            }
        )
    }

    private fun submitPayment(): Unit {
        val current: CardStatementEntity = statement ?: return
        val outstandingMinor: Long = remainingMinor(current)
        val amountMinor: Long = if (choice == PaymentChoice.FULL) {
            outstandingMinor
        } else {
            binding.paymentNumpad.amountMinor
        }
        if (isSubmitting || amountMinor <= 0L || amountMinor > outstandingMinor) {
            return
        }
        isSubmitting = true
        renderPayment()
        val statementId: String = current.id
        val isFull: Boolean = choice == PaymentChoice.FULL
        val host: MainActivity? = activity as? MainActivity
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val previous: StatementPaymentUpdate? = if (isFull) {
                    accountRepository.markStatementPaid(statementId)
                    null
                } else {
                    accountRepository.recordStatementPayment(statementId, amountMinor)
                }
                if (!isFull && previous == null) {
                    isSubmitting = false
                    renderPayment()
                    showFailure(host)
                    return@launch
                }
                dismiss()
                if (host != null) {
                    showUndo(host, statementId, amountMinor, isFull, previous)
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                isSubmitting = false
                if (isAdded && _binding != null) {
                    renderPayment()
                }
                showFailure(host)
            }
        }
    }

    private fun showUndo(
        host: MainActivity,
        statementId: String,
        amountMinor: Long,
        isFull: Boolean,
        previous: StatementPaymentUpdate?
    ): Unit {
        val repository: AccountRepository = (host.application as FtrackerApplication).accountRepository
        val amountText: String = MoneyFormats.formatAbsolute(amountMinor, account?.currencyCode ?: "INR")
        val message: String = if (isFull) {
            host.getString(R.string.component_payment_saved_full, amountText)
        } else {
            host.getString(R.string.component_payment_saved_part, amountText)
        }
        host.showFeedbackToast(
            ToastModel(
                type = ToastType.UNDO,
                message = message,
                actionLabel = host.getString(R.string.component_payment_undo)
            )
        ) {
            host.lifecycleScope.launch {
                try {
                    if (isFull) {
                        repository.reopenStatement(statementId)
                    } else if (previous != null) {
                        repository.restoreStatementPayment(previous)
                    }
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    host.showFeedbackToast(
                        ToastModel(
                            type = ToastType.ERROR,
                            message = host.getString(R.string.component_payment_failed),
                            actionLabel = null
                        ),
                        null
                    )
                }
            }
        }
    }

    private fun showFailure(host: MainActivity?): Unit {
        host?.showFeedbackToast(
            ToastModel(
                type = ToastType.ERROR,
                message = getString(R.string.component_payment_failed),
                actionLabel = null
            ),
            null
        )
    }

    private fun openThingsToNote(): Unit {
        showThingsAfterDismiss = true
        thingsManager = parentFragmentManager
        dismiss()
    }

    private fun remainingMinor(current: CardStatementEntity): Long {
        return (current.totalDueMinor - current.paidMinor).coerceAtLeast(0L)
    }

    private fun remainingMinimumMinor(current: CardStatementEntity): Long {
        return ((current.minimumDueMinor ?: 0L) - current.paidMinor).coerceAtLeast(0L)
            .coerceAtMost(remainingMinor(current))
    }

    private fun formatDate(epochMs: Long, pattern: String): String {
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
            .withZone(IST)
            .format(Instant.ofEpochMilli(epochMs))
    }

    private enum class PaymentChoice { FULL, OTHER }

    private companion object {
        private const val ARG_STATEMENT_ID: String = "statement_id"
        private const val TAG_PREFIX: String = "record-payment:"
        private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

        fun newInstance(statementId: String): RecordPaymentSheet {
            return RecordPaymentSheet().apply {
                arguments = Bundle().apply { putString(ARG_STATEMENT_ID, statementId) }
            }
        }

        fun show(fragmentManager: FragmentManager, statementId: String): Unit {
            if (statementId.isBlank()) {
                return
            }
            val tag: String = "$TAG_PREFIX$statementId"
            if (fragmentManager.findFragmentByTag(tag) == null) {
                newInstance(statementId).show(fragmentManager, tag)
            }
        }
    }
}

private class ThingsToNoteSheet : BottomSheetDialogFragment() {
    private var _binding: SheetThingsToNoteBinding? = null
    private val binding: SheetThingsToNoteBinding
        get() = requireNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetThingsToNoteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        binding.thingsHeader.bind(getString(R.string.component_payment_things_to_note))
        binding.thingsHeader.setOnCloseClick { dismiss() }
        binding.thingsGotIt.setOnClickListener { dismiss() }
    }

    override fun onDestroyView(): Unit {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val TAG: String = "things-to-note"

        fun show(fragmentManager: FragmentManager): Unit {
            if (fragmentManager.findFragmentByTag(TAG) == null) {
                ThingsToNoteSheet().show(fragmentManager, TAG)
            }
        }
    }
}
