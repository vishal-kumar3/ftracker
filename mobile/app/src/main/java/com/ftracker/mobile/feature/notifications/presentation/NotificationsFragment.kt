package com.ftracker.mobile.feature.notifications.presentation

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
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import kotlinx.coroutines.launch

class NotificationsFragment : Fragment() {
    private var binding: FragmentNotificationsBinding? = null
    private val viewModel: NotificationsViewModel by viewModels()
    private val adapter: NotificationsAdapter = NotificationsAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentNotificationsBinding = binding!!
        viewBinding.notificationsList.adapter = adapter
        viewBinding.enableListenerButton.setOnClickListener {
            viewModel.onEvent(NotificationsEvent.OpenListenerSettings)
        }
        viewBinding.clearButton.setOnClickListener {
            viewModel.onEvent(NotificationsEvent.ClearItems)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        render(state)
                    }
                }
                launch {
                    viewModel.effects.collect { intent ->
                        startActivity(intent)
                    }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(NotificationsEvent.RefreshListenerStatus)
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        viewBinding.listenerStatusText.setText(
            if (state.isListenerEnabled) {
                com.ftracker.mobile.R.string.listener_enabled
            } else {
                com.ftracker.mobile.R.string.listener_disabled
            }
        )
        viewBinding.enableListenerButton.isVisible = !state.isListenerEnabled
        viewBinding.emptyText.isVisible = state.items.isEmpty()
        adapter.submitList(state.items)
    }
}
