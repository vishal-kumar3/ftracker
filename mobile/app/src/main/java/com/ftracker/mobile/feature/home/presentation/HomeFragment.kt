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
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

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
        viewBinding.enableCaptureButton.setOnClickListener {
            showListenerTrustDialog()
        }
        viewBinding.openInboxButton.setOnClickListener {
            viewModel.onEvent(HomeEvent.OpenInbox)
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
        viewBinding.openInboxButton.isVisible = state.pendingCount > 0
        val isEmpty: Boolean = state.recentItems.isEmpty()
        viewBinding.recentEmptyText.isVisible = isEmpty
        viewBinding.recentList.isVisible = !isEmpty
        adapter.submitList(state.recentItems)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            HomeEffect.NavigateToInbox -> findNavController().navigate(R.id.notificationsFragment)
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
