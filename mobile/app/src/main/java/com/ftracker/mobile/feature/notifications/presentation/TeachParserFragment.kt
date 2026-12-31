package com.ftracker.mobile.feature.notifications.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TemplateSlot
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentTeachParserBinding
import com.ftracker.mobile.databinding.ItemTeachSlotBinding
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch

class TeachParserFragment : Fragment() {
    private var binding: FragmentTeachParserBinding? = null
    private val viewModel: TeachParserViewModel by viewModels()
    private val alertId: String
        get() = requireArguments().getString(ARG_ALERT_ID).orEmpty()
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentTeachParserBinding.inflate(inflater, container, false)
        return binding!!.root
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        // The dock is hidden here, so this screen clears the gesture bar itself.
        view.applySystemBarInsets(applyTop = false)
        val viewBinding: FragmentTeachParserBinding = binding!!
        viewBinding.teachToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        viewBinding.teachSaveButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(TeachParserEvent.Save)
        }
        viewBinding.teachNotTransactionButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(TeachParserEvent.NotTransaction)
        }
        viewBinding.teachCopySampleButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(TeachParserEvent.CopySample)
        }
        bindSlot(viewBinding.teachAmountRow, R.string.teach_slot_amount, TemplateSlot.AMOUNT)
        bindSlot(viewBinding.teachDirectionRow, R.string.teach_slot_direction, TemplateSlot.DIRECTION)
        bindSlot(viewBinding.teachAccountRow, R.string.teach_slot_account, TemplateSlot.ACCOUNT)
        bindSlot(viewBinding.teachPayeeRow, R.string.teach_slot_payee, TemplateSlot.PAYEE)
        bindSlot(viewBinding.teachReferenceRow, R.string.teach_slot_reference, TemplateSlot.REF)
        viewModel.load(alertId)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect { state -> render(state) } }
                launch { viewModel.effects.collect { effect -> handleEffect(effect) } }
            }
        }
    }
    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }
    private fun bindSlot(row: ItemTeachSlotBinding, labelRes: Int, slot: TemplateSlot): Unit {
        row.teachSlotLabel.setText(labelRes)
        row.root.setOnClickListener { view ->
            HapticFeedbacks.performClick(view)
            viewModel.onEvent(TeachParserEvent.SelectSlot(slot))
        }
        row.root.contentDescription = getString(labelRes)
    }
    private fun render(state: TeachParserUiState): Unit {
        val viewBinding: FragmentTeachParserBinding = binding ?: return
        viewBinding.teachMissingText.isVisible = state.isMissing
        viewBinding.teachRawAlert.isVisible = !state.isMissing
        viewBinding.teachTokenGroup.isVisible = !state.isMissing
        viewBinding.teachPartsCard.isVisible = !state.isMissing
        viewBinding.teachActions.isVisible = !state.isMissing
        viewBinding.teachPrivacyText.isVisible = !state.isMissing
        viewBinding.teachTapHint.isVisible = !state.isMissing
        if (state.isMissing) {
            return
        }
        viewBinding.teachRawAlert.text = state.rawAlert
        viewBinding.teachPrivacyText.text = getString(R.string.teach_privacy, state.sender)
        viewBinding.teachTapHint.text = hintFor(state)
        renderTokens(state)
        renderSlot(viewBinding.teachAmountRow, state, TemplateSlot.AMOUNT)
        renderSlot(viewBinding.teachDirectionRow, state, TemplateSlot.DIRECTION)
        renderSlot(viewBinding.teachAccountRow, state, TemplateSlot.ACCOUNT)
        renderSlot(viewBinding.teachPayeeRow, state, TemplateSlot.PAYEE)
        renderSlot(viewBinding.teachReferenceRow, state, TemplateSlot.REF)
        viewBinding.teachSaveButton.isEnabled = state.canSave
        viewBinding.teachCopySampleButton.isEnabled = state.canSave
    }
    private fun hintFor(state: TeachParserUiState): String {
        val slot: TemplateSlot = state.selectedSlot ?: return getString(R.string.teach_tap_hint)
        val slotName: String = slotLabel(slot)
        return if (state.pendingStart == null) {
            getString(R.string.teach_tap_start, slotName)
        } else {
            getString(R.string.teach_tap_end, slotName)
        }
    }
    private fun renderTokens(state: TeachParserUiState): Unit {
        val group = binding?.teachTokenGroup ?: return
        group.removeAllViews()
        for (token in state.tokens) {
            val chip: Chip = Chip(requireContext())
            chip.text = token.text
            chip.isCheckable = false
            chip.isClickable = true
            chip.minHeight = resources.getDimensionPixelSize(R.dimen.min_touch_target)
            chip.minWidth = resources.getDimensionPixelSize(R.dimen.min_touch_target)
            val assigned: TemplateSlot? = state.spans.firstOrNull { span ->
                token.start >= span.start && token.end <= span.end
            }?.slot
            val isPending: Boolean = state.pendingStart?.start == token.start
            chip.isSelected = assigned != null || isPending
            chip.contentDescription = when {
                assigned != null -> "${token.text}, ${slotLabel(assigned)}"
                isPending -> getString(R.string.teach_token_start, token.text)
                else -> token.text
            }
            chip.setOnClickListener { view ->
                HapticFeedbacks.performClick(view)
                viewModel.onEvent(TeachParserEvent.TapToken(token))
            }
            group.addView(chip)
        }
    }
    private fun renderSlot(row: ItemTeachSlotBinding, state: TeachParserUiState, slot: TemplateSlot): Unit {
        val value: String? = state.valueFor(slot)
        val selected: Boolean = state.selectedSlot == slot
        row.root.isSelected = selected
        row.teachSlotLabel.isSelected = selected
        row.root.contentDescription = if (selected) {
            getString(R.string.teach_slot_selected, slotLabel(slot))
        } else {
            slotLabel(slot)
        }
        row.teachSlotValue.text = when {
            value == null -> getString(R.string.teach_slot_empty)
            slot == TemplateSlot.DIRECTION -> when (UserTemplateMatcher.directionOf(value)) {
                com.ftracker.mobile.core.transactions.TransactionType.DEBIT -> getString(R.string.teach_money_out)
                com.ftracker.mobile.core.transactions.TransactionType.CREDIT -> getString(R.string.teach_money_in)
                else -> value
            }
            else -> value
        }
    }
    private fun slotLabel(slot: TemplateSlot): String {
        return when (slot) {
            TemplateSlot.AMOUNT -> getString(R.string.teach_slot_amount)
            TemplateSlot.DIRECTION -> getString(R.string.teach_slot_direction)
            TemplateSlot.ACCOUNT -> getString(R.string.teach_slot_account)
            TemplateSlot.PAYEE -> getString(R.string.teach_slot_payee)
            TemplateSlot.REF -> getString(R.string.teach_slot_reference)
        }
    }
    private fun handleEffect(effect: TeachParserEffect): Unit {
        when (effect) {
            TeachParserEffect.Close -> findNavController().popBackStack()
            is TeachParserEffect.CopySample -> {
                val clipboard: ClipboardManager =
                    requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("sample", effect.sample))
                showAnchoredSnackbar(getString(R.string.teach_sample_copied))
            }
            is TeachParserEffect.ShowMessage -> showAnchoredSnackbar(getString(effect.messageResId))
        }
    }
    companion object {
        const val ARG_ALERT_ID: String = "alertId"
    }
}
