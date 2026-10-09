package com.ftracker.mobile.feature.home.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private var hasOfferedListenerTrust: Boolean = false
    private val adapter: HomeRecentAdapter = HomeRecentAdapter { item ->
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            onSave = { update -> viewModel.onEvent(HomeEvent.EditAndApprove(update)) }
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentHomeBinding = binding!!
        viewBinding.recentList.adapter = adapter
        viewBinding.recentEmptyState.emptyStateTitle.setText(R.string.home_recent_empty_title)
        viewBinding.recentEmptyState.emptyStateBody.setText(R.string.home_recent_empty)
        viewBinding.recentEmptyState.emptyStateAction.isVisible = false
        viewBinding.enableCaptureButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.openInboxButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(HomeEvent.OpenInbox)
        }
        viewBinding.openAccountsButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(HomeEvent.OpenAccounts)
        }
        viewBinding.addSpendButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            EditTransactionDialog.showCreate(
                fragment = this,
                accounts = viewModel.uiState.value.accounts,
                categories = viewModel.uiState.value.categories,
                onSave = { create -> viewModel.onEvent(HomeEvent.AddSpend(create)) }
            )
        }
        viewBinding.ledgerSearchInput.doAfterTextChanged { text ->
            viewModel.onEvent(HomeEvent.LedgerQueryChanged(text?.toString().orEmpty()))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        render(state)
                    }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        handleEffect(effect)
                    }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(HomeEvent.RefreshListenerStatus)
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        viewBinding.attentionHeadline.setText(
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = state.isListenerEnabled,
                pendingCount = state.pendingCount,
                dueAttentionCount = state.dueAttentionCount
            )
        )
        val isCapturePaused: Boolean = state.isListenerEnabled && !state.isCaptureLikelyAlive
        viewBinding.captureStatusText.setText(
            when {
                !state.isListenerEnabled -> R.string.home_capture_off
                isCapturePaused -> R.string.home_capture_paused
                else -> R.string.home_capture_on
            }
        )
        viewBinding.captureDetailText.setText(
            when {
                !state.isListenerEnabled -> R.string.home_capture_off_detail
                isCapturePaused -> R.string.home_capture_paused_detail
                else -> R.string.home_capture_on_detail
            }
        )
        viewBinding.captureDetailText.isVisible = !state.isListenerEnabled || isCapturePaused
        viewBinding.enableCaptureButton.isVisible = !state.isListenerEnabled
        viewBinding.captureStatusCard.isVisible = !state.isListenerEnabled || isCapturePaused
        renderPeriodSpend(state)
        renderAttentionCards(state)
        val searchText: String = viewBinding.ledgerSearchInput.text?.toString().orEmpty()
        if (searchText != state.ledgerQuery) {
            viewBinding.ledgerSearchInput.setText(state.ledgerQuery)
        }
        val isEmpty: Boolean = state.ledgerItems.isEmpty()
        viewBinding.recentEmptyState.root.isVisible = isEmpty
        viewBinding.recentList.isVisible = !isEmpty
        if (isEmpty) {
            if (state.ledgerQuery.isNotBlank()) {
                viewBinding.recentEmptyState.emptyStateTitle.setText(R.string.home_recent_empty_title)
                viewBinding.recentEmptyState.emptyStateBody.setText(R.string.home_ledger_empty_no_match)
            } else if (state.isListenerEnabled) {
                viewBinding.recentEmptyState.emptyStateTitle.setText(R.string.home_recent_empty_title)
                viewBinding.recentEmptyState.emptyStateBody.setText(R.string.home_recent_empty)
            } else {
                viewBinding.recentEmptyState.emptyStateTitle.setText(R.string.home_recent_empty_title)
                viewBinding.recentEmptyState.emptyStateBody.setText(
                    R.string.home_recent_empty_capture_off
                )
            }
            viewBinding.recentEmptyState.emptyStateAction.isVisible = false
        }
        adapter.submit(
            items = state.ledgerItems,
            labels = state.categories.associate { category -> category.id to category.label }
        )
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        maybeShowGrantedListenerTrust(state)
    }

    private fun renderPeriodSpend(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val summary = state.periodSpend
        if (summary == null) {
            viewBinding.periodSpendCard.isVisible = false
            return
        }
        val showHero: Boolean =
            summary.spendMinor > 0L || summary.comparison != PeriodSpendComparison.NONE
        viewBinding.periodSpendCard.isVisible = showHero
        if (!showHero) {
            return
        }
        viewBinding.periodSpendLabel.text = getString(
            R.string.home_period_spend_label,
            summary.monthLabel
        )
        val spendLabel: String = MoneyFormats.formatAbsolute(summary.spendMinor, "INR")
        viewBinding.periodSpendAmount.text = spendLabel
        val comparisonMinor: Long? = summary.comparisonMinor
        when (summary.comparison) {
            PeriodSpendComparison.BUDGET -> if (comparisonMinor != null) {
                viewBinding.periodSpendComparison.isVisible = true
                val remainingMinor: Long = summary.remainingMinor ?: comparisonMinor
                viewBinding.periodSpendComparison.text = if (remainingMinor < 0L) {
                    getString(
                        R.string.home_period_spend_over_budget,
                        MoneyFormats.formatAbsolute(-remainingMinor, "INR"),
                        MoneyFormats.formatAbsolute(comparisonMinor, "INR")
                    )
                } else {
                    getString(
                        R.string.home_period_spend_vs_budget,
                        MoneyFormats.formatAbsolute(comparisonMinor, "INR")
                    )
                }
            } else {
                viewBinding.periodSpendComparison.isVisible = false
            }
            PeriodSpendComparison.AVAILABLE -> if (comparisonMinor != null) {
                viewBinding.periodSpendComparison.isVisible = true
                viewBinding.periodSpendComparison.text = getString(
                    R.string.home_period_spend_vs_available,
                    MoneyFormats.formatAbsolute(comparisonMinor, "INR")
                )
            } else {
                viewBinding.periodSpendComparison.isVisible = false
            }
            PeriodSpendComparison.NONE -> {
                viewBinding.periodSpendComparison.isVisible = false
            }
        }
        viewBinding.periodSpendCard.contentDescription = listOfNotNull(
            viewBinding.periodSpendLabel.text?.toString(),
            spendLabel,
            viewBinding.periodSpendComparison.takeIf { view -> view.isVisible }?.text?.toString()
        ).joinToString(". ")
    }

    private fun renderAttentionCards(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        viewBinding.pendingCard.isVisible = state.pendingCount > 0
        viewBinding.duesCard.isVisible = state.dueAttentionCount > 0 || state.nextDue != null
        viewBinding.pendingCountText.text = if (state.pendingCount > 0) {
            resources.getQuantityString(
                R.plurals.home_pending_count,
                state.pendingCount,
                state.pendingCount
            )
        } else {
            getString(R.string.home_pending_none)
        }
        viewBinding.openInboxButton.isVisible = state.pendingCount > 0
        viewBinding.duesCountText.text = if (state.dueAttentionCount > 0) {
            resources.getQuantityString(
                R.plurals.home_dues_attention_count,
                state.dueAttentionCount,
                state.dueAttentionCount
            )
        } else {
            getString(R.string.home_dues_none)
        }
        val nextDue: HomeNextDue? = state.nextDue
        viewBinding.duesNextText.isVisible = nextDue != null
        if (nextDue != null) {
            viewBinding.duesNextText.text = getString(
                if (nextDue.isOverdue) R.string.home_dues_next_overdue_format else R.string.home_dues_next_format,
                nextDue.accountDisplayName,
                MoneyFormats.formatAbsolute(nextDue.outstandingMinor, nextDue.currencyCode),
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(nextDue.dueDateEpochMs))
            )
        }
        viewBinding.openAccountsButton.isVisible =
            nextDue != null || state.dueAttentionCount > 0
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            is HomeEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
            HomeEffect.OpenInbox -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId =
                    R.id.notificationsFragment
            }
            HomeEffect.OpenAccounts -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId =
                    R.id.accountsFragment
            }
        }
    }

    private fun maybeShowGrantedListenerTrust(state: HomeUiState): Unit {
        if (hasOfferedListenerTrust || !state.isListenerEnabled || !isAdded) {
            return
        }
        if (CaptureHeartbeat.hasSeenListenerTrust(requireContext())) {
            return
        }
        hasOfferedListenerTrust = true
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.listener_trust_title,
            bodyResId = R.string.listener_trust_body,
            continueResId = R.string.listener_trust_continue,
            cancelResId = R.string.listener_trust_cancel,
            onContinue = { CaptureHeartbeat.markListenerTrustSeen(requireContext()) },
            onCancel = { CaptureHeartbeat.markListenerTrustSeen(requireContext()) }
        )
    }

    private fun showListenerTrustDialog(): Unit {
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.listener_trust_title,
            bodyResId = R.string.listener_trust_body,
            continueResId = R.string.listener_trust_continue,
            cancelResId = R.string.listener_trust_cancel,
            onContinue = {
                CaptureHeartbeat.markListenerTrustSeen(requireContext())
                viewModel.onEvent(HomeEvent.OpenListenerSettings)
            }
        )
    }
}
