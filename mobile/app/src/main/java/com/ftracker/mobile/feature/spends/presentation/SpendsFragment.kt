package com.ftracker.mobile.feature.spends.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.FragmentSpendsBinding

class SpendsFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_spends, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val binding: FragmentSpendsBinding = FragmentSpendsBinding.bind(view)
        binding.spendsOpenAccounts.setOnClickListener {
            findNavController().navigate(R.id.action_global_accounts)
        }
        binding.spendsOpenSettings.setOnClickListener {
            findNavController().navigate(R.id.action_global_settings)
        }
    }
}
