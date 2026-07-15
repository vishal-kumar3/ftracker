package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ItemAccountBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity

class AccountsAdapter(
    private val onEdit: (AccountEntity) -> Unit,
    private val onApprove: (AccountEntity) -> Unit,
    private val onReject: (AccountEntity) -> Unit
) : ListAdapter<AccountEntity, AccountsAdapter.AccountViewHolder>(Diff) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AccountViewHolder {
        val binding: ItemAccountBinding = ItemAccountBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AccountViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AccountViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    inner class AccountViewHolder(
        private val binding: ItemAccountBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(account: AccountEntity): Unit {
            binding.accountNameText.text = account.displayName
            val digits: String = account.lastDigits?.let { value ->
                binding.root.context.getString(R.string.accounts_digits_masked, value)
            } ?: binding.root.context.getString(R.string.accounts_digits_unknown)
            binding.accountMetaText.text = binding.root.context.getString(
                R.string.accounts_meta_format,
                account.kind,
                digits
            )
            binding.pendingChip.isVisible = !account.isApproved
            binding.archivedChip.isVisible = account.isArchived
            binding.pendingActions.isVisible = !account.isApproved
            binding.editAccountButton.isVisible = account.isApproved
            binding.approveAccountButton.setOnClickListener { onApprove(account) }
            binding.rejectAccountButton.setOnClickListener { onReject(account) }
            binding.editAccountButton.setOnClickListener { onEdit(account) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<AccountEntity>() {
        override fun areItemsTheSame(oldItem: AccountEntity, newItem: AccountEntity): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: AccountEntity, newItem: AccountEntity): Boolean {
            return oldItem == newItem
        }
    }
}
