package com.ftracker.mobile.feature.home.presentation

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
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private val adapter: HomeRecentAdapter = HomeRecentAdapter()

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
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(HomeEvent.OpenInbox)
        }
        viewBinding.openAccountsButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(HomeEvent.OpenAccounts)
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
        viewBinding.captureStatusText.setText(
            if (state.isListenerEnabled) {
                R.string.home_capture_on
            } else {
                R.string.home_capture_off
            }
        )
        viewBinding.captureDetailText.setText(
            if (state.isListenerEnabled) {
                R.string.home_capture_on_detail
            } else {
                R.string.home_capture_off_detail
            }
        )
        viewBinding.captureDetailText.isVisible = !state.isListenerEnabled
        viewBinding.enableCaptureButton.isVisible = !state.isListenerEnabled
        viewBinding.pendingCountText.text = if (state.pendingCount > 0) {
            resources.getQuantityString(
                R.plurals.home_pending_count,
                state.pendingCount,
                state.pendingCount
            )
        } else {
            getString(R.string.home_pending_none)
        }
        if (state.dueAttentionCount > 0) {
            viewBinding.duesSummaryText.text = resources.getQuantityString(
                R.plurals.home_dues_attention_count,
                state.dueAttentionCount,
                state.dueAttentionCount
            )
            val cardName: String = state.nextDueCardName
                ?: getString(R.string.accounts_digits_unknown)
            val amount: String = state.nextDueAmountMinor?.let { minor ->
                MoneyFormats.formatAbsolute(minor, "INR")
            } ?: getString(R.string.accounts_digits_unknown)
            val dueDate: String = state.nextDueEpochMs?.let { epochMs ->
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
            } ?: getString(R.string.accounts_digits_unknown)
            viewBinding.duesAmountText.isVisible = state.nextDueAmountMinor != null
            viewBinding.duesAmountText.text = amount
            viewBinding.duesDetailText.isVisible = true
            viewBinding.duesDetailText.text = getString(
                R.string.home_dues_next_format,
                cardName,
                amount,
                dueDate
            )
            viewBinding.openAccountsButton.setText(R.string.home_open_accounts)
        } else {
            viewBinding.duesSummaryText.text = getString(R.string.home_dues_none)
            viewBinding.duesAmountText.isVisible = false
            viewBinding.duesDetailText.isVisible = false
            viewBinding.openAccountsButton.setText(R.string.home_open_accounts)
        }
        val isEmpty: Boolean = state.recentItems.isEmpty()
        viewBinding.recentEmptyState.root.isVisible = isEmpty
        viewBinding.recentList.isVisible = !isEmpty
        adapter.submitList(state.recentItems)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            HomeEffect.NavigateToInbox -> findNavController().navigate(R.id.notificationsFragment)
            HomeEffect.NavigateToAccounts -> findNavController().navigate(R.id.accountsFragment)
        }
    }

    private fun showListenerTrustDialog(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.listener_trust_title)
            .setMessage(R.string.listener_trust_body)
            .setNegativeButton(R.string.listener_trust_cancel, null)
            .setPositiveButton(R.string.listener_trust_continue) { _, _ ->
                viewModel.onEvent(HomeEvent.OpenListenerSettings)
            }
            .show()
    }
}
