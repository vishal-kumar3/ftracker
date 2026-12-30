package com.ftracker.mobile.feature.accounts.presentation

import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemScreensBillRowBinding
import com.ftracker.mobile.databinding.SheetScreensBillsBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.insights.domain.CardCycleRow
import com.ftracker.mobile.feature.insights.domain.CardCycles
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** All bills: open statements, cards not billed yet, and the last paid bill of each card. */
object BillsSheet {
    fun show(fragment: Fragment): Unit {
        val application: FtrackerApplication = fragment.requireActivity().application as FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val accounts: List<AccountEntity> = application.accountRepository.observeAccounts().first()
            val statements: List<CardStatementEntity> = application.accountRepository.observeStatements().first()
            val transactions: List<TransactionEntity> =
                application.accountRepository.observeActiveTransactions().first()
            render(fragment, accounts, statements, transactions)
        }
    }

    private fun render(
        fragment: Fragment,
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        transactions: List<TransactionEntity>
    ): Unit {
        val context: android.content.Context = fragment.requireContext()
        val dialog: BottomSheetDialog =
            BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val binding: SheetScreensBillsBinding = SheetScreensBillsBinding.inflate(fragment.layoutInflater)
        binding.billsHeader.bind(fragment.getString(R.string.home_bills_sheet_title))
        binding.billsHeader.setOnCloseClick { dialog.dismiss() }
        val nowEpochMs: Long = System.currentTimeMillis()
        val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
        val items: List<DueTimelineItem> = DueTimeline.build(statements, accounts, nowEpochMs)
            .flatMap { group -> group.items }
        val open: List<DueTimelineItem> =
            items.filter { item -> item.group != DueGroupId.PAID && item.outstandingMinor > 0L }
        val openAccountIds: Set<String> = open.map { item -> item.statement.accountId }.toSet()
        val unbilled: List<CardCycleRow> = CardCycles.rows(accounts, statements, transactions, nowEpochMs)
            .filter { row -> row.account.id !in openAccountIds && row.spendMinor > 0L }
        val paid: List<DueTimelineItem> = items.filter { item -> item.group == DueGroupId.PAID }
            .groupBy { item -> item.statement.accountId }
            .map { (_, rows) -> rows.maxBy { item -> item.statement.dueDateEpochMs } }
        val total: Long = open.sumOf { item -> item.outstandingMinor }
        binding.billsNote.text = if (open.isEmpty() && unbilled.isEmpty() && paid.isEmpty()) {
            fragment.getString(R.string.home_bills_empty)
        } else {
            fragment.getString(R.string.home_bills_sheet_note, MoneyFormats.formatAbsolute(total, "INR"))
        }
        val sections: List<Pair<Int, DueGroupId>> = listOf(
            R.string.home_bills_overdue to DueGroupId.OVERDUE,
            R.string.home_bills_due_soon to DueGroupId.DUE_SOON,
            R.string.home_bills_later to DueGroupId.LATER
        )
        for ((labelRes, groupId) in sections) {
            val rows: List<DueTimelineItem> = open.filter { item -> item.group == groupId }
            if (rows.isEmpty()) {
                continue
            }
            val group: LinearLayout = addSection(fragment, binding.billsSections, labelRes)
            for (item in rows) {
                val account: AccountEntity = item.account ?: continue
                addRow(
                    fragment = fragment,
                    dialog = dialog,
                    group = group,
                    account = account,
                    title = account.displayName,
                    detail = openDetail(fragment, item, today),
                    amountMinor = item.outstandingMinor,
                    isPaid = false
                )
            }
        }
        if (unbilled.isNotEmpty()) {
            val group: LinearLayout =
                addSection(fragment, binding.billsSections, R.string.screens_bills_not_billed)
            for (row in unbilled) {
                addRow(
                    fragment = fragment,
                    dialog = dialog,
                    group = group,
                    account = row.account,
                    title = row.account.displayName,
                    detail = fragment.getString(
                        R.string.screens_bills_comes,
                        format(row.cycle.endDateExclusive.minusDays(1), "d MMMM")
                    ),
                    amountMinor = row.spendMinor,
                    isPaid = false
                )
            }
        }
        if (paid.isNotEmpty()) {
            val group: LinearLayout = addSection(fragment, binding.billsSections, R.string.screens_bills_paid)
            for (item in paid) {
                val account: AccountEntity = item.account ?: continue
                val billed: Long = item.statement.statementDateEpochMs ?: item.statement.dueDateEpochMs
                addRow(
                    fragment = fragment,
                    dialog = dialog,
                    group = group,
                    account = account,
                    title = fragment.getString(
                        R.string.screens_bills_paid_name, account.displayName, format(date(billed), "MMMM")
                    ),
                    detail = fragment.getString(
                        R.string.screens_bills_was_due, format(date(item.statement.dueDateEpochMs), "d MMMM")
                    ),
                    amountMinor = item.statement.totalDueMinor,
                    isPaid = true
                )
            }
        }
        dialog.setContentView(binding.root)
        dialog.show()
    }

    private fun addSection(fragment: Fragment, container: LinearLayout, labelRes: Int): LinearLayout {
        val context: android.content.Context = fragment.requireContext()
        val heading: TextView = TextView(context)
        heading.setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
        heading.setTextColor(ContextCompat.getColor(context, R.color.c_text_primary))
        heading.setText(labelRes)
        ViewCompat.setAccessibilityHeading(heading, true)
        heading.setPadding(0, fragment.resources.getDimensionPixelSize(R.dimen.space_16), 0, 0)
        container.addView(heading)
        val group: LinearLayout = LinearLayout(context)
        group.orientation = LinearLayout.VERTICAL
        group.setBackgroundResource(R.drawable.bg_screens_sheet_group)
        group.clipToOutline = true
        group.dividerDrawable = ContextCompat.getDrawable(context, R.drawable.bg_screens_divider)
        group.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        val params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = fragment.resources.getDimensionPixelSize(R.dimen.space_8)
        container.addView(group, params)
        return group
    }

    private fun addRow(
        fragment: Fragment,
        dialog: BottomSheetDialog,
        group: LinearLayout,
        account: AccountEntity,
        title: String,
        detail: String,
        amountMinor: Long,
        isPaid: Boolean
    ): Unit {
        val row: ItemScreensBillRowBinding =
            ItemScreensBillRowBinding.inflate(fragment.layoutInflater, group, false)
        val amount: String = MoneyFormats.formatAbsolute(amountMinor, account.currencyCode)
        row.billSwatch.setImageResource(art(account))
        row.billName.text = title
        row.billDetail.text = detail
        row.billAmount.text = amount
        if (isPaid) {
            row.billTrailing.setImageResource(R.drawable.ic_check)
            row.root.contentDescription =
                fragment.getString(R.string.screens_bills_paid_row, title, detail, amount)
        }
        row.root.setOnClickListener { view ->
            HapticFeedbacks.performClick(view)
            dialog.dismiss()
            fragment.findNavController()
                .navigate(R.id.action_global_cardDetail, CardDetailFragment.args(account.id))
        }
        group.addView(row.root)
    }

    private fun openDetail(fragment: Fragment, item: DueTimelineItem, today: LocalDate): String {
        val due: LocalDate = date(item.statement.dueDateEpochMs)
        val day: String = format(due, "EEEE d MMMM")
        val daysLeft: Int = ChronoUnit.DAYS.between(today, due).toInt()
        return when {
            item.group == DueGroupId.OVERDUE -> fragment.getString(R.string.screens_bills_overdue, day)
            item.statement.paidMinor > 0L -> fragment.getString(
                R.string.screens_bills_part_paid,
                day,
                MoneyFormats.formatAbsolute(item.statement.paidMinor, item.account?.currencyCode ?: "INR")
            )
            daysLeft <= 0 -> fragment.getString(R.string.screens_bills_today, day)
            else -> fragment.getString(
                R.string.screens_bills_days_left,
                day,
                fragment.resources.getQuantityString(R.plurals.screens_bills_days, daysLeft, daysLeft)
            )
        }
    }

    private fun date(epochMs: Long): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(SpendPeriod.IST).toLocalDate()

    private fun format(date: LocalDate, pattern: String): String =
        DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(date)

    private fun art(account: AccountEntity): Int {
        return when (CardLook.of(account.colorHex, account.id)) {
            CardLook.INK -> R.drawable.art_card_ink
            CardLook.PLUM -> R.drawable.art_card_plum
            CardLook.EMBER -> R.drawable.art_card_ember
            CardLook.TEAL -> R.drawable.art_card_teal
        }
    }
}
