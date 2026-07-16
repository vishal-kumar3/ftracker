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
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private val adapter: HomeRecentAdapter = HomeRecentAdapter { item ->
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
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
        val isEmpty: Boolean = state.recentItems.isEmpty()
        viewBinding.recentEmptyState.root.isVisible = isEmpty
        viewBinding.recentList.isVisible = !isEmpty
        adapter.submitList(state.recentItems)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            is HomeEffect.ShowMessage -> {
                val viewBinding: FragmentHomeBinding = binding ?: return
                Snackbar.make(
                    viewBinding.root,
                    effect.messageResId,
                    Snackbar.LENGTH_LONG
                ).show()
            }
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
