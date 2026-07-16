package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemAccountBinding
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import java.text.DateFormat
import java.util.Date

class AccountsAdapter(
    private val onEdit: (AccountListItem) -> Unit,
    private val onApprove: (AccountListItem) -> Unit,
    private val onReject: (AccountListItem) -> Unit,
    private val onMarkPaid: (String) -> Unit
) : ListAdapter<AccountListItem, AccountsAdapter.AccountViewHolder>(Diff) {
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
        fun bind(item: AccountListItem): Unit {
            val account = item.account
            val metrics = item.metrics
            binding.accountNameText.text = account.displayName
            val digits: String = account.lastDigits?.let { value ->
                binding.root.context.getString(R.string.accounts_digits_masked, value)
            } ?: binding.root.context.getString(R.string.accounts_digits_unknown)
            binding.accountMetaText.text = binding.root.context.getString(
                R.string.accounts_meta_format,
                account.kind,
                digits
            )
            val metricsParts: MutableList<String> = mutableListOf()
            metrics.outstandingMinor?.let { outstanding ->
                metricsParts.add(
                    binding.root.context.getString(
                        R.string.accounts_outstanding_format,
                        MoneyFormats.formatAbsolute(outstanding, account.currencyCode)
                    )
                )
            }
            metrics.nextDueEpochMs?.let { dueAt ->
                val dueLabel: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                    .format(Date(dueAt))
                val status: String = metrics.nextDueStatus?.lowercase().orEmpty()
                metricsParts.add(
                    binding.root.context.getString(
                        R.string.accounts_next_due_format,
                        dueLabel,
                        status
                    )
                )
            }
            metrics.utilizationPct?.let { pct ->
                metricsParts.add(
                    binding.root.context.getString(R.string.accounts_utilization_format, pct)
                )
            }
            binding.accountMetricsText.isVisible = metricsParts.isNotEmpty()
            binding.accountMetricsText.text = metricsParts.joinToString(" · ")
            binding.pendingChip.isVisible = !account.isApproved
            binding.archivedChip.isVisible = account.isArchived
            binding.pendingActions.isVisible = !account.isApproved
            binding.editAccountButton.isVisible = account.isApproved
            val canMarkPaid: Boolean =
                account.isApproved && metrics.openStatementId != null
            binding.markPaidButton.isVisible = canMarkPaid
            binding.markPaidButton.contentDescription =
                binding.root.context.getString(R.string.action_mark_paid_content_description)
            binding.approveAccountButton.setOnClickListener { onApprove(item) }
            binding.rejectAccountButton.setOnClickListener { onReject(item) }
            binding.editAccountButton.setOnClickListener { onEdit(item) }
            binding.markPaidButton.setOnClickListener {
                metrics.openStatementId?.let(onMarkPaid)
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<AccountListItem>() {
        override fun areItemsTheSame(oldItem: AccountListItem, newItem: AccountListItem): Boolean {
            return oldItem.account.id == newItem.account.id
        }

        override fun areContentsTheSame(oldItem: AccountListItem, newItem: AccountListItem): Boolean {
            return oldItem == newItem
        }
    }
}
