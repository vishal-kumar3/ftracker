package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemAccountBinding
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import java.text.DateFormat
import java.util.Date

class AccountsAdapter(
    private val onOpen: (AccountListItem) -> Unit,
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
            val outstandingMinor: Long? = metrics.outstandingMinor
            binding.accountOutstandingText.isVisible = outstandingMinor != null
            if (outstandingMinor != null) {
                binding.accountOutstandingText.text = MoneyFormats.formatAbsolute(
                    outstandingMinor,
                    account.currencyCode
                )
            }
            val metricsParts: MutableList<String> = mutableListOf()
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
            binding.root.contentDescription = if (account.isApproved) {
                binding.root.context.getString(
                    R.string.accounts_open_card_content_description,
                    account.displayName
                )
            } else {
                account.displayName
            }
            binding.root.setOnClickListener { view ->
                if (!account.isApproved) {
                    return@setOnClickListener
                }
                performClick(view)
                onOpen(item)
            }
            binding.approveAccountButton.setOnClickListener { button ->
                performConfirm(button)
                onApprove(item)
            }
            binding.rejectAccountButton.setOnClickListener { button ->
                performClick(button)
                onReject(item)
            }
            binding.editAccountButton.setOnClickListener { button ->
                performClick(button)
                onEdit(item)
            }
            binding.markPaidButton.setOnClickListener { button ->
                performConfirm(button)
                metrics.openStatementId?.let(onMarkPaid)
            }
        }

        private fun performClick(view: View): Unit {
            HapticFeedbacks.performClick(view)
        }

        private fun performConfirm(view: View): Unit {
            HapticFeedbacks.performConfirm(view)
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
