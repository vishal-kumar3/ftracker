package com.ftracker.mobile.gallery

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.AccountTileModel
import com.ftracker.mobile.core.ui.components.AccountTileState
import com.ftracker.mobile.core.ui.components.AccountTileView
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountSize
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.AmountView
import com.ftracker.mobile.core.ui.components.BankMarkSize
import com.ftracker.mobile.core.ui.components.BankMarkView
import com.ftracker.mobile.core.ui.components.BudgetBarModel
import com.ftracker.mobile.core.ui.components.BudgetBarView
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryKeyView
import com.ftracker.mobile.core.ui.components.EmptyStateKind
import com.ftracker.mobile.core.ui.components.EmptyStateModel
import com.ftracker.mobile.core.ui.components.EmptyStateView
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ListRowView
import com.ftracker.mobile.core.ui.components.SheetHeaderView
import com.ftracker.mobile.core.ui.components.StatusTone
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.ToastView
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.core.ui.components.TransactionRowView
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.core.ui.components.bindCategory
import com.ftracker.mobile.core.ui.components.bindStatus
import com.ftracker.mobile.databinding.ActivityComponentGalleryBinding

object GallerySamples {
    private const val SPEND_MINOR: Long = 124950L
    private const val LIMIT_MINOR: Long = 8500000L
    private const val GALLERY_CUSTOM_ID: String = "gym"
    private const val GALLERY_EMOJI: String = "🏋️"

    private val icons: List<Pair<Int, String>> = listOf(
        R.drawable.ic_check to "check",
        R.drawable.ic_x to "x",
        R.drawable.ic_plus to "plus",
        R.drawable.ic_pencil to "pencil",
        R.drawable.ic_search to "search",
        R.drawable.ic_bell to "bell",
        R.drawable.ic_info to "info",
        R.drawable.ic_clock to "clock",
        R.drawable.ic_tag to "tag",
        R.drawable.ic_layers to "layers",
        R.drawable.ic_target to "target",
        R.drawable.ic_wallet to "wallet",
        R.drawable.ic_house to "house",
        R.drawable.ic_inbox to "inbox",
        R.drawable.ic_settings to "settings",
        R.drawable.ic_sparkles to "sparkles",
        R.drawable.ic_file_text to "file_text",
        R.drawable.ic_rotate_ccw to "rotate_ccw",
        R.drawable.ic_undo_2 to "undo_2",
        R.drawable.ic_wifi_off to "wifi_off",
        R.drawable.ic_circle_check to "circle_check",
        R.drawable.ic_circle_alert to "circle_alert",
        R.drawable.ic_circle_dashed to "circle_dashed",
        R.drawable.ic_triangle_alert to "triangle_alert",
        R.drawable.ic_chevron_down to "chevron_down",
        R.drawable.ic_chevron_right to "chevron_right",
        R.drawable.ic_arrow_down_left to "arrow_down_left",
        R.drawable.ic_arrow_left_right to "arrow_left_right",
        R.drawable.ic_utensils to "utensils",
        R.drawable.ic_shopping_cart to "shopping_cart",
        R.drawable.ic_car to "car",
        R.drawable.ic_shopping_bag to "shopping_bag",
        R.drawable.ic_receipt to "receipt",
        R.drawable.ic_heart_pulse to "heart_pulse",
        R.drawable.ic_clapperboard to "clapperboard",
        R.drawable.ic_party_popper to "party_popper",
        R.drawable.ic_monitor_smartphone to "monitor_smartphone"
    )

    fun bindChrome(binding: ActivityComponentGalleryBinding): Unit {
        val context: Context = binding.root.context
        binding.galleryStatusNeutral.bindStatus(StatusTone.NEUTRAL, context.getString(R.string.gallery_status_paid))
        binding.galleryStatusAccent.bindStatus(StatusTone.ACCENT, context.getString(R.string.gallery_status_review))
        binding.galleryStatusCredit.bindStatus(StatusTone.CREDIT, context.getString(R.string.gallery_status_money_in))
        binding.galleryStatusWarning.bindStatus(StatusTone.WARNING, context.getString(R.string.gallery_status_due))
        binding.galleryStatusOverdue.bindStatus(StatusTone.OVERDUE, context.getString(R.string.gallery_status_overdue))
        binding.galleryStatusDuplicate.bindStatus(StatusTone.DUPLICATE, context.getString(R.string.gallery_status_duplicate))
        binding.galleryCategoryDining.bindCategory("dining", context.getString(R.string.component_category_dining))
        binding.galleryCategoryGroceries.bindCategory("groceries", context.getString(R.string.component_category_groceries))
        binding.galleryCategoryTransport.bindCategory("transport", context.getString(R.string.component_category_transport))
        binding.galleryCategoryShopping.bindCategory("shopping", context.getString(R.string.component_category_shopping))
        binding.galleryCategoryBills.bindCategory("bills", context.getString(R.string.component_category_bills))
        binding.galleryCategoryHealth.bindCategory("health", context.getString(R.string.component_category_health))
        binding.galleryCategoryEntertainment.bindCategory("entertainment", context.getString(R.string.component_category_entertainment))
        binding.galleryCategoryOther.bindCategory("other", context.getString(R.string.component_category_other))
        binding.galleryCategoryIncome.bindCategory("income", context.getString(R.string.component_category_income))
        binding.galleryCategoryTransfer.bindCategory("transfer", context.getString(R.string.component_category_transfer))
        binding.galleryCategoryRefund.bindCategory("refund", context.getString(R.string.component_category_refund))
        binding.galleryCategoryCashback.bindCategory("cashback", context.getString(R.string.component_category_cashback))
        binding.galleryCategoryRepayment.bindCategory("repayment", context.getString(R.string.component_category_repayment))
        binding.galleryCategoryNone.bindCategory(null, context.getString(R.string.component_uncategorised))
        binding.galleryFilterAccount.closeIconContentDescription = context.getString(R.string.component_expand)
    }

    fun populate(container: LinearLayout): Unit {
        container.removeAllViews()
        val gap: Int = container.resources.getDimensionPixelSize(R.dimen.space_12)
        buildAll(container.context).forEach { (name: String, view: View) ->
            val header: TextView = TextView(container.context)
            header.text = name
            header.setTextAppearance(R.style.TextAppearance_Ftracker_Label_S)
            header.setTextColor(ContextCompat.getColor(container.context, R.color.c_text_tertiary))
            header.setPadding(0, gap, 0, gap / 2)
            container.addView(header)
            container.addView(view)
        }
    }

    fun buildAll(context: Context): List<Pair<String, View>> {
        val views: MutableList<Pair<String, View>> = mutableListOf()
        fun add(name: String, view: View): Unit {
            views.add(name to view)
        }
        add("Icons", iconGrid(context))
        add("Amount hero debit", amount(context, AmountSize.HERO, AmountTone.DEBIT, isSigned = true))
        add("Amount L credit", amount(context, AmountSize.L, AmountTone.CREDIT, isSigned = true))
        add("Amount M neutral", amount(context, AmountSize.M, AmountTone.NEUTRAL, isSigned = false))
        add("Amount S overdue struck", amount(context, AmountSize.S, AmountTone.OVERDUE, isSigned = true, isStruck = true))
        add("Bank marks", bankRow(context))
        add("Category key", categoryKey(context, CategoryKeyState.DEFAULT, 1))
        add("Category key suggested", categoryKey(context, CategoryKeyState.SUGGESTED, 2))
        add("Category key selected", categoryKey(context, CategoryKeyState.SELECTED, null))
        add("Category key custom emoji", categoryKey(context, CategoryKeyState.DEFAULT, null, GALLERY_EMOJI))
        add("Category key custom no emoji", categoryKey(context, CategoryKeyState.DEFAULT, null, null, isCustom = true))
        add("Transaction default", transaction(context, TransactionKind.DEFAULT, "dining", context.getString(R.string.component_category_dining)))
        add("Transaction credit", transaction(context, TransactionKind.CREDIT, "income", null))
        add("Transaction refund", transaction(context, TransactionKind.REFUND, "refund", context.getString(R.string.component_category_refund)))
        add("Transaction duplicate", transaction(context, TransactionKind.DUPLICATE, "dining", null))
        add("Transaction unknown", transaction(context, TransactionKind.UNKNOWN, null, null))
        add("Transaction pending", transaction(context, TransactionKind.PENDING, "groceries", null))
        add("Transaction custom emoji", transaction(context, TransactionKind.DEFAULT, GALLERY_CUSTOM_ID, null, GALLERY_EMOJI))
        add("Triage default", triage(context, TriageKind.DEFAULT))
        add("Triage duplicate", triage(context, TriageKind.DUPLICATE))
        add("Triage credit", triage(context, TriageKind.CREDIT))
        add("Triage unknown", triage(context, TriageKind.UNKNOWN))
        val swiped: TriageCardView = triage(context, TriageKind.DEFAULT)
        swiped.setSwipeProgress(0.35f)
        add("Triage swipe", swiped)
        add("Account upcoming", account(context, AccountTileState.UPCOMING))
        add("Account due soon", account(context, AccountTileState.DUE_SOON))
        add("Account overdue", account(context, AccountTileState.OVERDUE))
        add("Account paid", account(context, AccountTileState.PAID))
        add("Account needs limit", account(context, AccountTileState.NEEDS_LIMIT))
        add("Budget under", budget(context, 412000L, 600000L, 0.4f, context.getString(R.string.gallery_sample_footnote)))
        add("Budget near", budget(context, 758000L, 800000L, 0.9f, null))
        add("Budget over", budget(context, 368500L, 300000L, null, null))
        add("Budget custom emoji", budget(context, 120000L, 300000L, 0.4f, null, GALLERY_EMOJI))
        add("Toast undo", toast(context, ToastType.UNDO, context.getString(R.string.gallery_toast_undo), context.getString(R.string.component_undo_paid)))
        add("Toast success", toast(context, ToastType.SUCCESS, context.getString(R.string.gallery_toast_success), null))
        add("Toast error", toast(context, ToastType.ERROR, context.getString(R.string.gallery_toast_error), context.getString(R.string.gallery_toast_retry)))
        add("Empty inbox", empty(context, EmptyStateKind.INBOX_ZERO, R.string.gallery_empty_inbox_title, R.string.gallery_empty_inbox_body, R.string.gallery_empty_inbox_action))
        add("Empty search", empty(context, EmptyStateKind.NO_RESULTS, R.string.gallery_empty_search_title, R.string.gallery_empty_search_body, R.string.gallery_empty_search_action))
        add("Empty capture", empty(context, EmptyStateKind.CAPTURE_OFF, R.string.gallery_empty_capture_title, R.string.gallery_empty_capture_body, R.string.gallery_empty_capture_action))
        add("Sheet header", sheet(context))
        add("List chevron", listRow(context, ListRowTrailing.CHEVRON, false, null))
        add("List switch", listRow(context, ListRowTrailing.SWITCH, true, null))
        add("List value", listRow(context, ListRowTrailing.VALUE, false, context.getString(R.string.gallery_list_language_value)))
        return views
    }

    private fun iconGrid(context: Context): View {
        val grid: GridLayout = GridLayout(context)
        grid.columnCount = 4
        val size: Int = context.resources.getDimensionPixelSize(R.dimen.comp_icon_xl)
        val tint: ColorStateList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.c_text_primary))
        icons.forEach { (iconRes: Int, name: String) ->
            val cell: LinearLayout = LinearLayout(context)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = android.view.Gravity.CENTER_HORIZONTAL
            val image: ImageView = ImageView(context)
            image.setImageResource(iconRes)
            image.imageTintList = tint
            image.contentDescription = name
            image.layoutParams = LinearLayout.LayoutParams(size, size)
            val label: TextView = TextView(context)
            label.text = name
            label.setTextAppearance(R.style.TextAppearance_Ftracker_Label_S)
            label.setTextColor(ContextCompat.getColor(context, R.color.c_text_secondary))
            label.gravity = android.view.Gravity.CENTER_HORIZONTAL
            cell.addView(image)
            cell.addView(label)
            val params: GridLayout.LayoutParams = GridLayout.LayoutParams()
            params.width = 0
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            grid.addView(cell, params)
        }
        return grid
    }

    private fun amount(
        context: Context,
        size: AmountSize,
        tone: AmountTone,
        isSigned: Boolean,
        isStruck: Boolean = false
    ): AmountView {
        val view: AmountView = AmountView(context)
        view.size = size
        view.bind(AmountModel(SPEND_MINOR, tone, isSigned, isStruck))
        return view
    }

    private fun bankRow(context: Context): LinearLayout {
        val row: LinearLayout = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        val gap: Int = context.resources.getDimensionPixelSize(R.dimen.space_8)
        listOf("HDFC", "ICICI", "AXIS", "SBI", "KOTAK", "SLICE", "CASH", null, "YES").forEach { code: String? ->
            val mark: BankMarkView = BankMarkView(context)
            mark.markSize = BankMarkSize.MEDIUM
            mark.bind(code)
            val params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.marginEnd = gap
            row.addView(mark, params)
        }
        return row
    }

    private fun categoryKey(
        context: Context,
        state: CategoryKeyState,
        shortcut: Int?,
        emoji: String? = null,
        isCustom: Boolean = emoji != null
    ): CategoryKeyView {
        val view: CategoryKeyView = CategoryKeyView(context)
        val id: String = if (isCustom) GALLERY_CUSTOM_ID else "dining"
        val label: String = context.getString(
            if (isCustom) R.string.gallery_sample_custom_category else R.string.component_category_dining
        )
        view.bind(CategoryKeyModel(id, label, shortcut, state, emoji))
        return view
    }

    private fun transaction(
        context: Context,
        kind: TransactionKind,
        categoryId: String?,
        caption: String?,
        emoji: String? = null
    ): TransactionRowView {
        val view: TransactionRowView = TransactionRowView(context)
        val title: String = if (kind == TransactionKind.UNKNOWN) {
            context.getString(R.string.component_add_merchant)
        } else {
            context.getString(R.string.gallery_sample_merchant)
        }
        view.bind(
            TransactionRowModel(
                title = title,
                subtitle = context.getString(R.string.gallery_sample_axis),
                amountMinor = SPEND_MINOR,
                kind = kind,
                categoryId = categoryId,
                caption = caption,
                emoji = emoji
            )
        )
        return view
    }

    private fun triage(context: Context, kind: TriageKind): TriageCardView {
        val view: TriageCardView = TriageCardView(context)
        val tone: AmountTone = if (kind == TriageKind.CREDIT) AmountTone.CREDIT else AmountTone.DEBIT
        view.bind(
            TriageCardModel(
                bankCode = "AXIS",
                accountLabel = context.getString(R.string.gallery_sample_axis),
                timeLabel = context.getString(R.string.gallery_sample_time),
                amount = AmountModel(SPEND_MINOR, tone, isSigned = true),
                merchant = context.getString(R.string.gallery_sample_merchant),
                isMerchantUnknown = kind == TriageKind.UNKNOWN,
                meta = context.getString(R.string.gallery_sample_meta),
                kind = kind,
                duplicateBody = context.getString(R.string.gallery_sample_duplicate),
                creditPillText = context.getString(R.string.gallery_status_money_in),
                rawAlert = context.getString(R.string.gallery_sample_alert),
                alertSource = context.getString(R.string.gallery_sample_source)
            )
        )
        return view
    }

    private fun account(context: Context, state: AccountTileState): AccountTileView {
        val view: AccountTileView = AccountTileView(context)
        val status: String = when (state) {
            AccountTileState.UPCOMING -> context.getString(R.string.gallery_status_upcoming)
            AccountTileState.DUE_SOON -> context.getString(R.string.gallery_status_due)
            AccountTileState.OVERDUE -> context.getString(R.string.gallery_status_overdue)
            AccountTileState.PAID -> context.getString(R.string.gallery_status_paid)
            AccountTileState.NEEDS_LIMIT -> context.getString(R.string.component_add_limit)
        }
        view.bind(
            AccountTileModel(
                bankCode = if (state == AccountTileState.OVERDUE) "HDFC" else "AXIS",
                name = if (state == AccountTileState.OVERDUE) {
                    context.getString(R.string.gallery_sample_hdfc)
                } else {
                    context.getString(R.string.gallery_sample_axis)
                },
                subtitle = context.getString(R.string.gallery_sample_card),
                state = state,
                statusText = status,
                dueMinor = SPEND_MINOR,
                minLine = context.getString(R.string.gallery_sample_min),
                usedMinor = 1200000L,
                limitMinor = if (state == AccountTileState.NEEDS_LIMIT) null else LIMIT_MINOR
            )
        )
        return view
    }

    private fun budget(
        context: Context,
        spentMinor: Long,
        capMinor: Long,
        pace: Float?,
        footnote: String?,
        emoji: String? = null
    ): BudgetBarView {
        val view: BudgetBarView = BudgetBarView(context)
        view.bind(
            BudgetBarModel(
                categoryId = if (emoji != null) GALLERY_CUSTOM_ID else "dining",
                label = context.getString(
                    if (emoji != null) R.string.gallery_sample_custom_category else R.string.component_category_dining
                ),
                spentMinor = spentMinor,
                capMinor = capMinor,
                paceFraction = pace,
                footnote = footnote,
                emoji = emoji
            )
        )
        return view
    }

    private fun toast(context: Context, type: ToastType, message: String, action: String?): ToastView {
        val view: ToastView = ToastView(context)
        view.show(ToastModel(type, message, action), null)
        return view
    }

    private fun empty(
        context: Context,
        kind: EmptyStateKind,
        titleRes: Int,
        bodyRes: Int,
        actionRes: Int
    ): EmptyStateView {
        val view: EmptyStateView = EmptyStateView(context)
        view.bind(
            EmptyStateModel(
                kind = kind,
                title = context.getString(titleRes),
                body = context.getString(bodyRes),
                actionLabel = context.getString(actionRes)
            )
        )
        return view
    }

    private fun sheet(context: Context): SheetHeaderView {
        val view: SheetHeaderView = SheetHeaderView(context)
        view.bind(context.getString(R.string.gallery_sheet_title))
        return view
    }

    private fun listRow(
        context: Context,
        trailing: ListRowTrailing,
        isChecked: Boolean,
        value: String?
    ): ListRowView {
        val view: ListRowView = ListRowView(context)
        view.bind(
            ListRowModel(
                title = context.getString(
                    if (trailing == ListRowTrailing.VALUE) R.string.gallery_list_language else R.string.gallery_list_capture
                ),
                subtitle = context.getString(R.string.gallery_list_capture_sub),
                iconRes = R.drawable.ic_bell,
                trailing = trailing,
                value = value,
                isChecked = isChecked
            )
        )
        return view
    }
}
