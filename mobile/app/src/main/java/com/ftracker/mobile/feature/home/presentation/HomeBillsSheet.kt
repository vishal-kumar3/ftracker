package com.ftracker.mobile.feature.home.presentation

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.NestedScrollView
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDragHandleView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

object HomeBillsSheet {
    fun hasContent(state: HomeUiState): Boolean =
        state.dueTimelineItems.any { item -> item.outstandingMinor > 0L } ||
            state.digest.unbilledCards.isNotEmpty() || state.digest.paidStatements.isNotEmpty()

    fun show(context: Context, state: HomeUiState, navigation: HomeNavigation): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val content: LinearLayout = LinearLayout(context)
        content.orientation = LinearLayout.VERTICAL
        val padding: Int = context.resources.getDimensionPixelSize(R.dimen.space_20)
        content.setPadding(padding, 0, padding, context.resources.getDimensionPixelSize(R.dimen.space_32))
        content.addView(BottomSheetDragHandleView(context))
        content.addView(header(context, dialog))
        val open: (String) -> Unit = { accountId: String ->
            dialog.dismiss()
            navigation.openAccount(accountId)
        }
        val openBills: List<DueTimelineItem> = state.dueTimelineItems.filter { item -> item.outstandingMinor > 0L }
        content.addView(
            text(
                context,
                context.getString(
                    R.string.home_bills_sheet_note,
                    HomeMoney.format(openBills.sumOf { item -> item.outstandingMinor })
                ),
                R.style.TextAppearance_Ftracker_Body_S,
                R.color.c_text_secondary
            )
        )
        listOf(
            DueGroupId.OVERDUE to R.string.home_bills_overdue,
            DueGroupId.DUE_SOON to R.string.home_bills_due_soon,
            DueGroupId.LATER to R.string.home_bills_later
        ).forEach { (groupId: DueGroupId, labelRes: Int) ->
            section(
                context,
                content,
                labelRes,
                openBills.filter { item -> item.group == groupId }.mapNotNull { item ->
                    openRow(context, item, state.nowEpochMs, open)
                }
            )
        }
        section(
            context,
            content,
            R.string.home_bills_not_billed,
            state.digest.unbilledCards.map { card ->
                HomeRow(
                    title = card.account.displayName,
                    subtitle = context.getString(
                        R.string.home_bills_comes_around,
                        HomeDates.dayMonth(card.closesEpochMs)
                    ),
                    value = HomeMoney.format(card.spendMinor, card.account.currencyCode),
                    swatchColorRes = cardColorRes(card.account),
                    onClick = { open(card.account.id) }
                )
            }
        )
        section(
            context,
            content,
            R.string.home_bills_paid,
            state.digest.paidStatements.mapNotNull { statement ->
                val account = state.accounts.firstOrNull { row -> row.id == statement.accountId }
                    ?: return@mapNotNull null
                HomeRow(
                    title = context.getString(
                        R.string.home_bills_paid_name,
                        account.displayName,
                        HomeDates.month(statement.statementDateEpochMs ?: statement.dueDateEpochMs)
                    ),
                    subtitle = context.getString(
                        R.string.home_row_due_on,
                        HomeDates.dayMonth(statement.dueDateEpochMs)
                    ),
                    value = HomeMoney.format(statement.totalDueMinor, account.currencyCode),
                    swatchColorRes = cardColorRes(account),
                    trailingRes = R.drawable.ic_v3_check,
                    onClick = { open(account.id) }
                )
            }
        )
        if (!hasContent(state)) {
            content.addView(
                text(
                    context,
                    context.getString(R.string.home_bills_empty),
                    R.style.TextAppearance_Ftracker_Body_M,
                    R.color.c_text_secondary
                )
            )
        }
        val scroll: NestedScrollView = NestedScrollView(context)
        scroll.addView(content)
        dialog.setContentView(scroll)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun header(context: Context, dialog: BottomSheetDialog): LinearLayout {
        val header: LinearLayout = LinearLayout(context)
        header.gravity = Gravity.CENTER_VERTICAL
        val title: TextView = text(
            context,
            context.getString(R.string.home_bills_sheet_title),
            R.style.TextAppearance_Ftracker_Title_M,
            R.color.c_text_primary
        )
        ViewCompat.setAccessibilityHeading(title, true)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close: MaterialButton = MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle)
        close.text = context.getString(R.string.home_bills_close)
        close.minHeight = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
        close.setOnClickListener { dialog.dismiss() }
        header.addView(close)
        return header
    }

    private fun openRow(
        context: Context,
        item: DueTimelineItem,
        nowEpochMs: Long,
        open: (String) -> Unit
    ): HomeRow? {
        val account = item.account ?: return null
        val due: Long = item.statement.dueDateEpochMs
        val days: Int = HomeDates.daysUntil(due, nowEpochMs)
        val date: String = HomeDates.weekdayDayMonth(due)
        val subtitle: String = when {
            days < 0 -> context.getString(R.string.home_bills_past_line, date)
            item.statement.paidMinor > 0L -> context.getString(
                R.string.home_bills_part_paid,
                date,
                HomeMoney.format(item.statement.paidMinor, account.currencyCode)
            )
            days == 0 -> context.getString(R.string.home_bills_due_today_line, date)
            else -> context.resources.getQuantityString(R.plurals.home_bills_due_line, days, date, days)
        }
        return HomeRow(
            title = account.displayName,
            subtitle = subtitle,
            value = HomeMoney.format(item.outstandingMinor, account.currencyCode),
            swatchColorRes = cardColorRes(account),
            onClick = { open(account.id) }
        )
    }

    private fun section(context: Context, content: LinearLayout, labelRes: Int, rows: List<HomeRow>): Unit {
        if (rows.isEmpty()) {
            return
        }
        val heading: TextView = text(
            context,
            context.getString(labelRes),
            R.style.TextAppearance_Ftracker_Title_S,
            R.color.c_text_primary
        )
        ViewCompat.setAccessibilityHeading(heading, true)
        content.addView(heading, params(context, R.dimen.space_16))
        val card: MaterialCardView = MaterialCardView(context)
        card.radius = context.resources.getDimension(R.dimen.comp_radius_card)
        card.cardElevation = 0f
        card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.c_surface_raised))
        card.strokeColor = ContextCompat.getColor(context, R.color.c_border_subtle)
        card.strokeWidth = context.resources.getDimensionPixelSize(R.dimen.comp_stroke)
        val list: LinearLayout = LinearLayout(context)
        list.orientation = LinearLayout.VERTICAL
        list.submitHomeRows(rows)
        card.addView(list)
        content.addView(card, params(context, R.dimen.space_8))
    }

    private fun text(context: Context, value: String, appearance: Int, colorRes: Int): TextView {
        val view: TextView = TextView(context)
        view.setTextAppearance(appearance)
        view.setTextColor(ContextCompat.getColor(context, colorRes))
        view.text = value
        return view
    }

    private fun params(context: Context, topMarginRes: Int): LinearLayout.LayoutParams {
        val params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = context.resources.getDimensionPixelSize(topMarginRes)
        return params
    }
}
