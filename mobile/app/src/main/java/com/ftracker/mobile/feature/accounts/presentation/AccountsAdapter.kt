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
import com.ftracker.mobile.feature.accounts.domain.CardLook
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
            binding.accountSwatch.setImageResource(
                when (CardLook.of(account.colorHex, account.id)) {
                    CardLook.INK -> R.drawable.art_card_ink
                    CardLook.PLUM -> R.drawable.art_card_plum
                    CardLook.EMBER -> R.drawable.art_card_ember
                    CardLook.TEAL -> R.drawable.art_card_teal
                }
            )
            binding.accountNameText.text = account.displayName
            binding.accountMetaText.text = AccountCopy.kindAndDigits(
                binding.root.context,
                account.kind,
                account.lastDigits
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
                val status: String = AccountCopy.statementStatusLabel(
                    binding.root.context,
                    metrics.nextDueStatus.orEmpty()
                )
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
            if (metrics.isAboveUtilizationTarget) {
                metrics.utilizationTargetPercent?.let { target ->
                    metricsParts.add(binding.root.context.getString(R.string.accounts_above_utilization_target, target))
                }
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
                binding.root.context.getString(
                    R.string.accounts_approve_card_content_description,
                    account.displayName
                )
            }
            binding.root.setOnClickListener { view ->
                performClick(view)
                if (account.isApproved) {
                    onOpen(item)
                } else {
                    onApprove(item)
                }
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
