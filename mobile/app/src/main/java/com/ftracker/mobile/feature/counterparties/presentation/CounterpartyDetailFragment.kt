package com.ftracker.mobile.feature.counterparties.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ListRowView
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentCounterpartyDetailBinding
import com.ftracker.mobile.databinding.ItemCounterpartyIdentifierBinding
import com.ftracker.mobile.databinding.ItemCounterpartySpendBinding
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.presentation.CategorySheets
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class CounterpartyDetailFragment : Fragment() {
    private var binding: FragmentCounterpartyDetailBinding? = null
    private val viewModel: CounterpartyDetailViewModel by viewModels()
    private val counterpartyId: String
        get() = requireArguments().getString(ARG_COUNTERPARTY_ID).orEmpty()
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentCounterpartyDetailBinding.inflate(inflater, container, false)
        return binding!!.root
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentCounterpartyDetailBinding = binding!!
        viewBinding.counterpartyDetailToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        viewBinding.counterpartyMergeButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showMergePicker()
        }
        viewBinding.counterpartySplitButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showSplitPicker()
        }
        viewBinding.counterpartyForgetButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            confirmForget()
        }
        viewBinding.counterpartyRenameButton.setOnClickListener { promptRename() }
        viewBinding.counterpartyLinkVpaButton.setOnClickListener { promptLinkVpa() }
        viewBinding.counterpartyCategoryChip.setOnClickListener {
            val state: CounterpartyDetailUiState = viewModel.uiState.value
            CategorySheets.showCategoryPicker(this, state.categories, state.categoryId) { categoryId ->
                viewModel.onEvent(CounterpartyDetailEvent.SetDefaultCategory(categoryId))
            }
        }
        viewBinding.counterpartyAutoApproveRow.setOnCheckedChange { isChecked ->
            viewModel.onEvent(CounterpartyDetailEvent.SetAutoApprove(isChecked))
        }
        viewModel.load(counterpartyId)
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
    private fun render(state: CounterpartyDetailUiState): Unit {
        val viewBinding: FragmentCounterpartyDetailBinding = binding ?: return
        viewBinding.counterpartyMissingText.isVisible = state.isMissing
        viewBinding.counterpartyDetailName.text = state.name
        viewBinding.counterpartyDetailToolbar.title = state.name.ifBlank {
            getString(R.string.counterparty_detail_title)
        }
        viewBinding.counterpartyKindChip.text = state.kindLabel
        viewBinding.counterpartyCategoryChip.isEnabled = state.canEdit
        viewBinding.counterpartyCategoryChip.text = state.categoryLabel.orEmpty()
        viewBinding.counterpartyMonthAmount.text = state.monthTotal
        viewBinding.counterpartyMonthMeta.text = state.monthMeta
        viewBinding.counterpartyMonthSummary.text = state.monthSummary
        renderAutoApprove(viewBinding.counterpartyAutoApproveRow, state)
        viewBinding.counterpartyRenameButton.isVisible = state.canEdit
        viewBinding.counterpartyLinkVpaButton.isVisible = state.canEdit
        viewBinding.counterpartyMergeButton.isVisible = state.canEdit
        viewBinding.counterpartySplitButton.isVisible = state.canEdit && state.identifierIds.size > 1
        viewBinding.counterpartyForgetButton.isVisible = state.canEdit && state.identifierIds.isNotEmpty()
        viewBinding.counterpartyIdentifierRows.removeAllViews()
        val inflater: LayoutInflater = layoutInflater
        for (row: CounterpartyIdentifierRow in state.identifiers) {
            val item: ItemCounterpartyIdentifierBinding =
                ItemCounterpartyIdentifierBinding.inflate(inflater, viewBinding.counterpartyIdentifierRows, true)
            item.counterpartyIdentifierType.text = row.typeLabel
            item.counterpartyIdentifierValue.text = row.value
            item.counterpartyIdentifierRemove.isVisible = state.canEdit
            item.counterpartyIdentifierRemove.contentDescription =
                getString(R.string.organise_counterparty_remove_identifier, row.value)
            item.counterpartyIdentifierRemove.setOnClickListener {
                row.identifierIds.forEach { id ->
                    viewModel.onEvent(CounterpartyDetailEvent.ForgetIdentifier(id))
                }
            }
        }
        viewBinding.counterpartySpendRows.removeAllViews()
        viewBinding.counterpartySpendsSection.isVisible = state.spendRows.isNotEmpty()
        for (row: CounterpartySpendRow in state.spendRows) {
            val item: ItemCounterpartySpendBinding =
                ItemCounterpartySpendBinding.inflate(inflater, viewBinding.counterpartySpendRows, true)
            item.counterpartySpendDate.text = row.dateLabel
            item.counterpartySpendAccount.text = row.accountLabel
            item.counterpartySpendAmount.text = row.amountLabel
        }
    }

    private fun renderAutoApprove(row: ListRowView, state: CounterpartyDetailUiState): Unit {
        row.isEnabled = state.canEdit
        row.bind(
            ListRowModel(
                title = getString(R.string.organise_counterparty_auto_title),
                subtitle = getString(
                    if (state.isAutoFileOn) {
                        R.string.organise_counterparty_auto_summary
                    } else {
                        R.string.organise_counterparty_auto_summary_global_off
                    }
                ),
                iconRes = R.drawable.ic_sparkles,
                trailing = if (state.isAutoFileOn) ListRowTrailing.SWITCH else ListRowTrailing.VALUE,
                value = getString(R.string.organise_counterparty_auto_off),
                isChecked = state.isAutoApproveAllowed
            )
        )
        row.setOnClickListener {
            if (state.isAutoFileOn) {
                row.findViewById<View>(R.id.listRowSwitch).performClick()
            } else {
                findNavController().navigate(R.id.action_global_settings)
            }
        }
    }

    private fun promptRename(): Unit {
        val input = EditText(requireContext()).apply {
            setText(viewModel.uiState.value.name)
            hint = getString(R.string.organise_counterparty_rename_hint)
            minHeight = resources.getDimensionPixelSize(R.dimen.min_touch_target)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.organise_counterparty_rename)
            .setView(input)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.organise_counterparty_rename_save) { _, _ ->
                viewModel.onEvent(CounterpartyDetailEvent.Rename(input.text?.toString().orEmpty()))
            }
            .show()
    }

    private fun promptLinkVpa(): Unit {
        LinkVpaSheet.showAdd(this, viewModel.uiState.value.name) { vpa, applyToPast ->
            viewModel.onEvent(CounterpartyDetailEvent.LinkVpa(vpa, applyToPast))
        }
    }
    private fun handleEffect(effect: CounterpartyDetailEffect): Unit {
        when (effect) {
            is CounterpartyDetailEffect.ShowUndo -> showAnchoredSnackbar(
                effect.message,
                actionLabelRes = R.string.action_undo,
                onAction = { viewModel.onEvent(effect.undo) }
            )
            is CounterpartyDetailEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
            is CounterpartyDetailEffect.OpenSurvivor -> openSurvivor(effect)
            CounterpartyDetailEffect.Close -> findNavController().popBackStack()
        }
    }
    private fun confirmForget(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.counterparty_forget_title)
            .setMessage(R.string.counterparty_forget_body)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.counterparty_forget_confirm) { _, _ ->
                viewModel.onEvent(CounterpartyDetailEvent.Forget)
            }
            .show()
    }
    private fun openSurvivor(effect: CounterpartyDetailEffect.OpenSurvivor): Unit {
        val host: MainActivity = requireActivity() as MainActivity
        val app: FtrackerApplication = host.application as FtrackerApplication
        val nav: NavController = findNavController()
        nav.popBackStack()
        nav.navigate(
            R.id.action_global_counterpartyDetail,
            bundleOf(ARG_COUNTERPARTY_ID to effect.intoId)
        )
        host.window.decorView.post {
            host.showFeedbackToast(
                ToastModel(ToastType.UNDO, effect.message, host.getString(R.string.action_undo))
            ) {
                host.lifecycleScope.launch {
                    app.counterpartyRepository.undoMerge(effect.undo)
                }
            }
        }
    }
    private fun showMergePicker(): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val app: FtrackerApplication = requireActivity().application as FtrackerApplication
            val options: List<PickerOption> = app.pickerOptionsRepository.counterparties()
                .filter { option -> option.id != counterpartyId }
            OptionPickerDialog.show(
                fragment = this@CounterpartyDetailFragment,
                title = getString(R.string.counterparty_merge),
                options = options
            ) { option, _ ->
                val intoId: String = option?.id ?: return@show
                viewModel.onEvent(CounterpartyDetailEvent.MergeInto(intoId))
            }
        }
    }
    private fun showSplitPicker(): Unit {
        val state: CounterpartyDetailUiState = viewModel.uiState.value
        if (state.identifierIds.isEmpty()) {
            return
        }
        val checked: BooleanArray = BooleanArray(state.identifierIds.size)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.counterparty_split_pick)
            .setMultiChoiceItems(state.identifierChoices.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.counterparty_split) { _, _ ->
                val selected: List<String> = state.identifierIds.filterIndexed { index, _ -> checked[index] }
                if (selected.isEmpty()) {
                    return@setPositiveButton
                }
                promptSplitName(selected)
            }
            .show()
    }
    private fun promptSplitName(identifierIds: List<String>): Unit {
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.counterparty_split_name)
            minHeight = resources.getDimensionPixelSize(R.dimen.min_touch_target)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.counterparty_split)
            .setView(input)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.counterparty_split) { _, _ ->
                viewModel.onEvent(
                    CounterpartyDetailEvent.Split(identifierIds, input.text?.toString().orEmpty())
                )
            }
            .show()
    }
    companion object {
        const val ARG_COUNTERPARTY_ID: String = "counterpartyId"
    }
}
