package com.ftracker.mobile.feature.home.presentation

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.feature.insights.domain.BridgeLine
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.util.Date

/** The bridge as a plain text table (money out → gross → net → everyday). Each line opens its transactions. */
object SpendBridgeSheet {
    private class Line(val line: BridgeLine, val labelRes: Int, val minor: Long, val sign: String, val strong: Boolean)

    private fun lines(b: SpendBridge): List<Line> = listOfNotNull(
        Line(BridgeLine.MONEY_OUT, R.string.home_bridge_money_out, b.moneyOutMinor, "", false),
        Line(BridgeLine.OWN_TRANSFER, R.string.home_bridge_own_transfer, b.ownTransferMinor, "−", false)
            .takeIf { b.ownTransferMinor > 0L },
        Line(BridgeLine.BILL_PAYMENT, R.string.home_bridge_bill_payment, b.billPaymentMinor, "−", false)
            .takeIf { b.billPaymentMinor > 0L },
        Line(
            BridgeLine.INVESTMENT,
            if (b.investmentsHidden) R.string.home_bridge_investment_hidden else R.string.home_bridge_investment,
            b.investmentMinor, if (b.investmentsHidden) "−" else "", false
        ).takeIf { b.investmentMinor > 0L },
        Line(BridgeLine.GROSS, R.string.home_bridge_gross, b.grossMinor, "=", true),
        Line(BridgeLine.REFUND, R.string.home_bridge_refund, b.refundMinor, "−", false).takeIf { b.refundMinor > 0L },
        Line(BridgeLine.CASHBACK, R.string.home_bridge_cashback, b.cashbackMinor, "−", false)
            .takeIf { b.cashbackMinor > 0L },
        Line(BridgeLine.SPLIT_PAYBACK, R.string.home_bridge_split_payback, b.splitPaybackMinor, "−", false)
            .takeIf { b.splitPaybackMinor > 0L },
        Line(BridgeLine.NET, R.string.home_bridge_net, b.netMinor, "=", true),
        Line(BridgeLine.ONE_OFF, R.string.home_bridge_one_off, b.oneOffMinor, "", false).takeIf { b.oneOffMinor > 0L },
        Line(BridgeLine.EVERYDAY, R.string.home_bridge_everyday, b.everydayMinor, "=", true)
    )

    fun show(
        fragment: Fragment,
        bridge: SpendBridge,
        hideInvestments: Boolean,
        onHideInvestments: (Boolean) -> Unit,
        onSetTags: (String, String?, List<String>) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val sheet: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val pad: Int = context.resources.getDimensionPixelSize(R.dimen.screen_padding)
        val root: LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun text(value: String, appearance: Int, bold: Boolean = false): TextView = TextView(context).apply {
            setTextAppearance(appearance)
            text = value
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(text(context.getString(R.string.home_bridge_title), R.style.TextAppearance_Ftracker_Title_L))
        root.addView(
            text(
                context.getString(
                    R.string.home_bridge_takeaway,
                    MoneyFormats.formatAbsolute(bridge.netMinor, "INR"),
                    MoneyFormats.formatAbsolute(bridge.everydayMinor, "INR")
                ),
                R.style.TextAppearance_Ftracker_Body_M
            )
        )
        val dateFormat: DateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)
        for (line: Line in lines(bridge)) {
            val label: String = context.getString(line.labelRes)
            val amount: String = line.sign + MoneyFormats.formatAbsolute(line.minor, "INR")
            val row: LinearLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                minimumHeight = context.resources.getDimensionPixelSize(R.dimen.min_touch_target)
                isClickable = true
                isFocusable = true
                contentDescription = "$label, $amount"
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                setOnClickListener {
                    showRows(fragment, label, bridge, bridge.rows.getValue(line.line), dateFormat, onSetTags)
                }
            }
            val appearance: Int = if (line.strong) R.style.TextAppearance_Ftracker_Label_L else R.style.TextAppearance_Ftracker_Body_M
            row.addView(text(label, appearance, line.strong), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text(amount, appearance, line.strong))
            root.addView(row)
        }
        val hideSwitch: MaterialSwitch = MaterialSwitch(context).apply {
            text = context.getString(R.string.home_bridge_hide_investments)
            isChecked = hideInvestments
            setOnCheckedChangeListener { _, checked: Boolean ->
                onHideInvestments(checked)
                sheet.dismiss()
            }
        }
        root.addView(hideSwitch)
        root.addView(text(context.getString(R.string.home_bridge_hide_investments_hint), R.style.TextAppearance_Ftracker_Caption))
        root.addView(text(context.getString(R.string.home_bridge_counts_note), R.style.TextAppearance_Ftracker_Caption))
        val scroll = androidx.core.widget.NestedScrollView(context).apply { addView(root) }
        sheet.setContentView(scroll)
        sheet.show()
    }

    /**
     * Extra corrections the insight strip offers on its row list: change a row's category, and (for a recurring
     * insight) dismiss the merchant. The bridge passes none.
     */
    class InsightActions(
        val categories: List<LedgerCategory>,
        val onSetCategory: (TransactionEntity, String) -> Unit,
        val onNotRecurring: (() -> Unit)? = null
    )

    /** A list of transactions; tapping one opens the money-kind correction. Also used by the insight strip. */
    fun showRows(
        fragment: Fragment,
        title: String,
        bridge: SpendBridge,
        rows: List<TransactionEntity>,
        onSetTags: (String, String?, List<String>) -> Unit,
        actions: InsightActions? = null
    ): Unit = showRows(fragment, title, bridge, rows, DateFormat.getDateInstance(DateFormat.MEDIUM), onSetTags, actions)

    private fun showRows(
        fragment: Fragment,
        title: String,
        bridge: SpendBridge,
        rows: List<TransactionEntity>,
        dateFormat: DateFormat,
        onSetTags: (String, String?, List<String>) -> Unit,
        actions: InsightActions? = null
    ): Unit {
        val context: Context = fragment.requireContext()
        val builder: MaterialAlertDialogBuilder = MaterialAlertDialogBuilder(context).setTitle(title)
            .setNegativeButton(R.string.home_bridge_close, null)
        actions?.onNotRecurring?.let { dismiss: () -> Unit ->
            builder.setNeutralButton(R.string.home_insight_not_recurring) { _, _ -> dismiss() }
        }
        if (rows.isEmpty()) {
            builder.setMessage(R.string.home_bridge_rows_empty).show()
            return
        }
        val sorted: List<TransactionEntity> = rows.sortedByDescending { row -> row.occurredAtEpochMs }
        val labels: Array<String> = sorted.map { row ->
            val sign: String = if (row.type == "CREDIT") "+" else ""
            "${dateFormat.format(Date(row.occurredAtEpochMs))}  ${row.merchantName ?: "—"}  $sign${MoneyFormats.formatAbsolute(row.amountMinor, "INR")}"
        }.toTypedArray()
        builder.setItems(labels) { _, index: Int -> showCorrection(fragment, bridge, sorted[index], onSetTags, actions) }.show()
    }

    /** Tick or untick money kinds on one transaction; stored as tags so every total and slice 5 reuse them. */
    private fun showCorrection(
        fragment: Fragment,
        bridge: SpendBridge,
        row: TransactionEntity,
        onSetTags: (String, String?, List<String>) -> Unit,
        actions: InsightActions?
    ): Unit {
        val context: Context = fragment.requireContext()
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        val kinds: List<String> = MoneyKindTags.kindsFor(row.type)
        val wasOneOff: Boolean = bridge.rows.getValue(BridgeLine.ONE_OFF).any { flagged -> flagged.id == row.id }
        val checked: BooleanArray = BooleanArray(kinds.size) { i: Int ->
            if (kinds[i] == MoneyKindTags.ONE_OFF) wasOneOff else tags.contains(kinds[i])
        }
        val autoFlagged: Boolean = wasOneOff && !tags.contains(MoneyKindTags.ONE_OFF)
        // The auto-flag hint goes on the one-off item itself: a dialog message would replace the checkbox list.
        val labels: Array<String> = kinds.map { kind: String ->
            context.getString(
                when (kind) {
                    MoneyKindTags.OWN_TRANSFER -> R.string.home_bridge_kind_own_transfer
                    MoneyKindTags.INVESTMENT -> R.string.home_bridge_kind_investment
                    MoneyKindTags.SPLIT_PAYBACK -> R.string.home_bridge_kind_split_payback
                    else -> if (autoFlagged) R.string.home_bridge_kind_one_off_auto else R.string.home_bridge_kind_one_off
                }
            )
        }.toTypedArray()
        val initial: BooleanArray = checked.copyOf()
        val oneOffIndex: Int = kinds.indexOf(MoneyKindTags.ONE_OFF)
        fun savedTags(): List<String> = MoneyKindTags.applyCorrection(
            tags = tags,
            selected = kinds.filterIndexed { i: Int, _ -> checked[i] }.toSet(),
            wasOneOff = wasOneOff,
            oneOffChanged = oneOffIndex >= 0 && checked[oneOffIndex] != initial[oneOffIndex]
        )
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.home_bridge_row_title)
            .setMultiChoiceItems(labels, checked) { _, index: Int, isChecked: Boolean -> checked[index] = isChecked }
            .setPositiveButton(R.string.home_bridge_row_save) { _, _ ->
                onSetTags(row.id, row.note, savedTags())
            }
            .setNegativeButton(R.string.home_bridge_close, null)
            .apply {
                if (actions != null) {
                    setNeutralButton(R.string.home_insight_change_category) { _, _ ->
                        // Keep ticks changed before leaving this dialog, so moving on never drops them.
                        if (!checked.contentEquals(initial)) {
                            onSetTags(row.id, row.note, savedTags())
                        }
                        showCategoryPicker(context, row, actions)
                    }
                }
            }
            .show()
    }

    /** "Wrong category": pick another category for one row; the caller saves it with Undo. */
    private fun showCategoryPicker(context: Context, row: TransactionEntity, actions: InsightActions): Unit {
        val choices: List<LedgerCategory> = actions.categories
        val labels: Array<String> = choices.map { category -> category.displayLabel }.toTypedArray()
        val current: Int = choices.indexOfFirst { category -> category.id == row.categoryId }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.home_insight_change_category)
            .setSingleChoiceItems(labels, current) { dialog, index: Int ->
                dialog.dismiss()
                if (choices[index].id != row.categoryId) {
                    actions.onSetCategory(row, choices[index].id)
                }
            }
            .setNegativeButton(R.string.home_bridge_close, null)
            .show()
    }
}
