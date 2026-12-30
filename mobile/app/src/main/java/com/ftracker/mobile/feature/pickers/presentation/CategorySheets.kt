package com.ftracker.mobile.feature.pickers.presentation

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.GridLayout
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.databinding.DialogCategoryLabelBinding
import com.ftracker.mobile.databinding.DialogCategoryPickBinding
import com.ftracker.mobile.databinding.ItemCategoryPickRowBinding
import com.ftracker.mobile.feature.notifications.domain.CategoryLabelMatch
import com.ftracker.mobile.feature.notifications.domain.EmojiSuggester
import com.ftracker.mobile.feature.notifications.presentation.NotificationsEvent
import com.ftracker.mobile.feature.notifications.presentation.InboxUiModels
import com.ftracker.mobile.feature.notifications.presentation.NotificationsUiState
import com.ftracker.mobile.feature.transactions.domain.CategoryEmoji
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object CategorySheets {
    fun showCategoryPicker(
        fragment: Fragment,
        categories: List<LedgerCategory>,
        selectedCategoryId: String?,
        onSelect: (String) -> Unit
    ): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            fragment.requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val binding: DialogCategoryPickBinding = DialogCategoryPickBinding.inflate(fragment.layoutInflater)
        sheet.setContentView(binding.root)
        binding.categorySheetTitle.setText(R.string.organise_category_pick_title)
        binding.categorySheetSubtitle.isVisible = false
        binding.categoryPickCreate.isVisible = false
        binding.categoryPickEmptyBody.isVisible = false
        var selectedId: String? = selectedCategoryId ?: categories.firstOrNull()?.id
        fun render(): Unit {
            val query: String = binding.categoryNameInput.text?.toString().orEmpty()
            val matches: List<LedgerCategory> = CategoryLabelMatch.containing(categories, query)
            binding.categorySearchClear.isVisible = query.isNotEmpty()
            binding.categoryPickScroll.isVisible = matches.isNotEmpty()
            binding.categoryPickEmpty.isVisible = matches.isEmpty()
            binding.categoryPickEmptyTitle.text = fragment.getString(
                R.string.organise_category_pick_no_match,
                query.trim()
            )
            binding.categoryPickCreateMatch.isVisible = false
            binding.categoryPickUse.isVisible = matches.any { category -> category.id == selectedId }
            val selected: LedgerCategory? = matches.firstOrNull { category -> category.id == selectedId }
            binding.categoryPickUse.text = selected?.let { category ->
                fragment.getString(R.string.organise_category_pick_use, category.label)
            }.orEmpty()
            binding.categoryMatchList.removeAllViews()
            for (category: LedgerCategory in matches) {
                val row: View = categoryPickRow(fragment, category, category.id == selectedId) {
                    selectedId = category.id
                    render()
                }
                row.layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1, 1f)
                }
                binding.categoryMatchList.addView(row)
            }
        }
        binding.categoryNameInput.doAfterTextChanged { render() }
        binding.categorySearchClear.setOnClickListener { binding.categoryNameInput.text?.clear() }
        binding.categoryPickUse.setOnClickListener {
            selectedId?.let(onSelect)
            sheet.dismiss()
        }
        binding.categorySheetClose.setOnClickListener { sheet.dismiss() }
        render()
        sheet.show()
    }

    fun showCategoryCreateDialog(
        fragment: Fragment,
        state: NotificationsUiState,
        onEvent: (NotificationsEvent) -> Unit
    ): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            fragment.requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val dialogBinding: DialogCategoryPickBinding = DialogCategoryPickBinding.inflate(fragment.layoutInflater)
        sheet.setContentView(dialogBinding.root)
        val item: com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem? = state.currentReviewItem
        val transactionId: String? = item?.transactionId
        val merchant: String? = item?.merchantName?.takeIf { name: String -> name.isNotBlank() }
        val amount: String? = item?.amountMinor?.let { minor: Long ->
            MoneyFormats.formatAbsolute(minor, item.currencyCode ?: "INR")
        }
        dialogBinding.categorySheetSubtitle.text = if (merchant != null && amount != null) {
            fragment.getString(R.string.inbox_category_sheet_subtitle, merchant, amount)
        } else {
            fragment.getString(R.string.inbox_category_sheet_subtitle_plain)
        }
        val selectedId: String? = item?.let { row -> state.categoryIdFor(row) }
        var selectedCategoryId: String? = selectedId
        fun refreshMatches(): Unit {
            val query: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
            val trimmed: String = InboxUiModels.titleCase(query)
            dialogBinding.categorySearchClear.isVisible = query.isNotEmpty()
            val matches: List<LedgerCategory> = CategoryLabelMatch.containing(state.rankedCategories, query)
            val showEmpty: Boolean = trimmed.isNotEmpty() && matches.isEmpty()
            dialogBinding.categoryPickScroll.isVisible = !showEmpty
            dialogBinding.categoryPickEmpty.isVisible = showEmpty
            if (showEmpty) {
                dialogBinding.categoryPickEmptyTitle.text = fragment.getString(R.string.inbox_category_no_match, query.trim())
                dialogBinding.categoryPickCreateMatch.text = fragment.getString(R.string.inbox_category_create_named, trimmed)
                dialogBinding.categoryPickCreateMatch.setOnClickListener {
                    onEvent(NotificationsEvent.CreateCategory(trimmed, EmojiSuggester.suggest(trimmed), isEmojiPicked = false))
                    sheet.dismiss()
                }
            }
            // ponytail: categories stay a short catalog, so rows are built in a LinearLayout. Upgrade path is a RecyclerView if the catalog grows past a screen.
            dialogBinding.categoryMatchList.removeAllViews()
            if (!showEmpty) {
                matches.forEach { category: LedgerCategory ->
                    val row: View = categoryPickRow(fragment, category, category.id == selectedCategoryId) {
                        selectedCategoryId = category.id
                        refreshMatches()
                    }
                    row.layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1, 1f)
                    }
                    dialogBinding.categoryMatchList.addView(row)
                }
                val selected: LedgerCategory? = matches.firstOrNull { category -> category.id == selectedCategoryId }
                dialogBinding.categoryPickUse.isVisible = selected != null
                dialogBinding.categoryPickUse.text = selected?.let { category ->
                    fragment.getString(R.string.organise_category_pick_use, category.label)
                }.orEmpty()
            } else {
                dialogBinding.categoryPickUse.isVisible = false
            }
        }
        refreshMatches()
        dialogBinding.categoryNameInput.doAfterTextChanged { refreshMatches() }
        dialogBinding.categorySearchClear.setOnClickListener {
            dialogBinding.categoryNameInput.text?.clear()
        }
        dialogBinding.categoryPickCreate.setOnClickListener {
            sheet.dismiss()
            showCategoryDialog(fragment, category = null, prefill = "", onEvent = onEvent)
        }
        dialogBinding.categoryPickUse.setOnClickListener {
            val categoryId: String = selectedCategoryId ?: return@setOnClickListener
            if (transactionId != null) {
                onEvent(NotificationsEvent.SelectCategory(transactionId, categoryId))
            }
            sheet.dismiss()
        }
        dialogBinding.categorySheetClose.setOnClickListener { sheet.dismiss() }
        sheet.setOnShowListener { dialogBinding.categoryNameInput.requestFocus() }
        sheet.show()
    }

    /** Create (category == null) selects the new category; filing still waits for Approve. Built-ins edit the name only. */
    fun showCategoryDialog(
        fragment: Fragment,
        category: LedgerCategory?,
        prefill: String,
        onEvent: (NotificationsEvent) -> Unit
    ): Unit {
        val dialogBinding: DialogCategoryLabelBinding = DialogCategoryLabelBinding.inflate(fragment.layoutInflater)
        dialogBinding.categoryEditorHeader.isVisible = false
        dialogBinding.categoryNameCount.isVisible = false
        dialogBinding.categoryEditorDeleteNote.isVisible = false
        dialogBinding.categoryEditorActions.isVisible = false
        val showsEmoji: Boolean = category?.isBuiltIn != true
        val options: Array<String> = fragment.resources.getStringArray(R.array.category_emoji_options)
        val names: Array<String> = fragment.resources.getStringArray(R.array.category_emoji_option_names)
        var emoji: String = category?.emoji ?: EmojiSuggester.suggest(category?.label ?: prefill)
        var isEmojiPicked: Boolean = category?.emoji != null
        dialogBinding.categoryLabelBody.isVisible = category == null
        dialogBinding.categoryNameLayout.helperText = fragment.getString(R.string.inbox_category_name_help)
        dialogBinding.categoryNameInput.setText(category?.label ?: prefill)
        dialogBinding.categoryEmojiSection.isVisible = showsEmoji
        dialogBinding.categoryEmojiPreview.isSelected = true
        fun renderEmoji(): Unit {
            dialogBinding.categoryEmojiPreview.text = emoji
            options.forEachIndexed { index: Int, option: String ->
                dialogBinding.categoryEmojiGrid.getChildAt(index).isSelected = option == emoji
            }
        }
        fun pickEmoji(value: String): Unit {
            emoji = value
            isEmojiPicked = true
            renderEmoji()
        }
        options.forEachIndexed { index: Int, option: String ->
            dialogBinding.categoryEmojiGrid.addView(emojiOption(fragment, option, names[index]) { pickEmoji(option) })
        }
        renderEmoji()
        dialogBinding.categoryNameInput.doAfterTextChanged { text ->
            if (!isEmojiPicked) {
                emoji = EmojiSuggester.suggest(text?.toString().orEmpty())
                renderEmoji()
            }
        }
        dialogBinding.categoryEmojiKeyboardButton.setOnClickListener {
            dialogBinding.categoryEmojiInputLayout.isVisible = true
            dialogBinding.categoryEmojiInput.requestFocus()
            ViewCompat.getWindowInsetsController(dialogBinding.categoryEmojiInput)
                ?.show(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        dialogBinding.categoryEmojiInput.doAfterTextChanged { text ->
            val typed: String = text?.toString().orEmpty()
            val valid: String? = runCatching { CategoryEmoji.normalize(typed, isBuiltIn = false) }.getOrNull()
            dialogBinding.categoryEmojiInputLayout.error = if (typed.isNotBlank() && valid == null) {
                fragment.getString(R.string.inbox_category_emoji_invalid)
            } else {
                null
            }
            valid?.let { value: String -> pickEmoji(value) }
        }
        val builder: MaterialAlertDialogBuilder = MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(if (category == null) R.string.inbox_category_create_title else R.string.inbox_category_edit_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(if (category == null) R.string.inbox_category_create else R.string.inbox_category_save) { _, _ ->
                val label: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
                val chosen: String? = emoji.takeIf { showsEmoji }
                onEvent(
                    if (category == null) {
                        NotificationsEvent.CreateCategory(label, chosen, isEmojiPicked)
                    } else {
                        NotificationsEvent.UpdateCategory(category.id, label, chosen)
                    }
                )
            }
        if (category != null) {
            builder.setNeutralButton(R.string.inbox_category_delete) { _, _ ->
                showCategoryDeleteConfirm(fragment, category, onEvent)
            }
        }
        builder.show()
    }

    fun showManageCategoryDialog(
        fragment: Fragment,
        category: LedgerCategory?,
        onCreate: (String, String?) -> Unit,
        onUpdate: (String, String, String?) -> Unit,
        onDelete: (String) -> Unit
    ): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            fragment.requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val dialogBinding: DialogCategoryLabelBinding = DialogCategoryLabelBinding.inflate(fragment.layoutInflater)
        val isCustom: Boolean = category?.isBuiltIn != true
        val options: Array<String> = fragment.resources.getStringArray(R.array.category_emoji_options)
        val names: Array<String> = fragment.resources.getStringArray(R.array.category_emoji_option_names)
        var emoji: String = category?.emoji ?: EmojiSuggester.suggest(category?.label.orEmpty())
        var isEmojiPicked: Boolean = category?.emoji != null
        dialogBinding.categoryEditorHeader.isVisible = true
        dialogBinding.categoryEditorTitle.text = if (category == null) {
            fragment.getString(R.string.organise_category_create)
        } else {
            fragment.getString(R.string.organise_category_edit, category.label)
        }
        dialogBinding.categoryEditorClose.setOnClickListener { sheet.dismiss() }
        dialogBinding.categoryLabelBody.isVisible = false
        dialogBinding.categoryNameLayout.helperText = null
        dialogBinding.categoryNameLayout.hint = fragment.getString(R.string.organise_category_name_hint)
        dialogBinding.categoryNameInput.setText(category?.label.orEmpty())
        dialogBinding.categoryNameCount.isVisible = true
        dialogBinding.categoryNameCount.text = fragment.getString(
            R.string.organise_category_name_count,
            dialogBinding.categoryNameInput.text?.length ?: 0
        )
        dialogBinding.categoryEmojiLabel.setText(R.string.organise_category_emoji)
        dialogBinding.categoryEmojiHelp.setText(R.string.organise_category_emoji_help)
        dialogBinding.categoryEmojiKeyboardButton.setText(R.string.organise_category_keyboard)
        dialogBinding.categoryEmojiSection.isVisible = isCustom
        dialogBinding.categoryEditorDeleteNote.isVisible = category != null && isCustom
        dialogBinding.categoryEditorActions.isVisible = true
        dialogBinding.categoryDeleteButton.isVisible = category != null && isCustom
        dialogBinding.categorySaveButton.text = if (category == null) {
            fragment.getString(
                R.string.organise_category_create_action,
                dialogBinding.categoryNameInput.text?.toString().orEmpty()
            )
        } else {
            fragment.getString(R.string.organise_category_save_action)
        }
        fun renderEmoji(): Unit {
            dialogBinding.categoryEmojiPreview.text = emoji
            options.forEachIndexed { index: Int, option: String ->
                dialogBinding.categoryEmojiGrid.getChildAt(index).isSelected = option == emoji
            }
        }
        fun pickEmoji(value: String): Unit {
            emoji = value
            isEmojiPicked = true
            renderEmoji()
        }
        dialogBinding.categoryNameInput.doAfterTextChanged { text ->
            val value: String = text?.toString().orEmpty()
            dialogBinding.categoryNameCount.text = fragment.getString(R.string.organise_category_name_count, value.length)
            dialogBinding.categoryNameLayout.error = null
            dialogBinding.categorySaveButton.text = if (category == null) {
                fragment.getString(R.string.organise_category_create_action, value.ifBlank { fragment.getString(R.string.organise_category_create) })
            } else {
                fragment.getString(R.string.organise_category_save_action)
            }
            if (!isEmojiPicked) {
                emoji = EmojiSuggester.suggest(value)
                renderEmoji()
            }
        }
        dialogBinding.categoryEmojiGrid.removeAllViews()
        options.forEachIndexed { index: Int, option: String ->
            dialogBinding.categoryEmojiGrid.addView(emojiOption(fragment, option, names[index]) { pickEmoji(option) })
        }
        renderEmoji()
        dialogBinding.categoryEmojiKeyboardButton.setOnClickListener {
            dialogBinding.categoryEmojiInputLayout.isVisible = true
            dialogBinding.categoryEmojiInput.requestFocus()
            ViewCompat.getWindowInsetsController(dialogBinding.categoryEmojiInput)
                ?.show(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        dialogBinding.categoryEmojiInput.doAfterTextChanged { text ->
            val typed: String = text?.toString().orEmpty()
            val valid: String? = runCatching { CategoryEmoji.normalize(typed, isBuiltIn = false) }.getOrNull()
            dialogBinding.categoryEmojiInputLayout.error = if (typed.isNotBlank() && valid == null) {
                fragment.getString(R.string.inbox_category_emoji_invalid)
            } else {
                null
            }
            valid?.let { value: String -> pickEmoji(value) }
        }
        dialogBinding.categorySaveButton.setOnClickListener {
            val label: String = dialogBinding.categoryNameInput.text?.toString().orEmpty().trim()
            if (label.isEmpty() || label.length > 24) {
                dialogBinding.categoryNameLayout.error = fragment.getString(R.string.organise_category_name_invalid)
                return@setOnClickListener
            }
            val chosenEmoji: String? = emoji.takeIf { isCustom }
            if (category == null) {
                onCreate(label, chosenEmoji)
            } else {
                onUpdate(category.id, label, chosenEmoji)
            }
            sheet.dismiss()
        }
        dialogBinding.categoryDeleteButton.setOnClickListener {
            val target: LedgerCategory = category ?: return@setOnClickListener
            MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.organise_category_delete_confirm_title)
                .setMessage(R.string.organise_category_delete_confirm_body)
                .setNegativeButton(R.string.edit_cancel, null)
                .setPositiveButton(R.string.organise_category_delete) { _, _ ->
                    onDelete(target.id)
                    sheet.dismiss()
                }
                .show()
        }
        sheet.setContentView(dialogBinding.root)
        sheet.show()
    }

    fun showCategoryDeleteConfirm(
        fragment: Fragment,
        category: LedgerCategory,
        onEvent: (NotificationsEvent) -> Unit
    ): Unit {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.inbox_category_delete_title)
            .setMessage(R.string.inbox_category_delete_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.inbox_category_delete) { _, _ ->
                onEvent(NotificationsEvent.DeleteCategory(category.id))
            }
            .show()
    }

    private fun categoryPickRow(
        fragment: Fragment,
        category: LedgerCategory,
        isSelected: Boolean,
        onClick: () -> Unit
    ): View {
        val row: ItemCategoryPickRowBinding = ItemCategoryPickRowBinding.inflate(fragment.layoutInflater)
        CategoryVisuals.bindTile(
            tile = row.categoryPickTile,
            icon = row.categoryPickIcon,
            emojiView = row.categoryPickEmoji,
            visual = CategoryVisuals.forId(category.id),
            emoji = category.emoji.takeUnless { category.isBuiltIn }
        )
        row.categoryPickLabel.text = category.label
        row.categoryPickCard.isSelected = isSelected
        row.root.contentDescription = if (isSelected) {
            fragment.getString(R.string.organise_category_pick_selected, category.label)
        } else {
            category.label
        }
        val accent: Int = ContextCompat.getColor(fragment.requireContext(), R.color.c_accent_default)
        if (isSelected) {
            row.categoryPickCard.setCardBackgroundColor(
                ContextCompat.getColor(fragment.requireContext(), R.color.c_accent_subtle)
            )
            row.categoryPickCard.strokeWidth = fragment.resources.getDimensionPixelSize(R.dimen.comp_stroke_focus)
            row.categoryPickCard.strokeColor = accent
            row.categoryPickLabel.setTextColor(
                ContextCompat.getColor(fragment.requireContext(), R.color.c_accent_on_subtle)
            )
            row.categoryPickMark.setImageResource(R.drawable.ic_check)
            row.categoryPickMark.imageTintList = ColorStateList.valueOf(accent)
            row.categoryPickMark.isVisible = true
        } else {
            row.categoryPickMark.isVisible = false
        }
        row.categoryPickCard.setOnClickListener { onClick() }
        return row.root
    }

    private fun emojiOption(fragment: Fragment, emoji: String, name: String, onClick: () -> Unit): View {
        val size: Int = fragment.resources.getDimensionPixelSize(R.dimen.size_touch_min)
        val gap: Int = fragment.resources.getDimensionPixelSize(R.dimen.space_2)
        val cell: TextView = TextView(fragment.requireContext())
        cell.text = emoji
        cell.gravity = Gravity.CENTER
        cell.setTextAppearance(R.style.TextAppearance_Ftracker_Title_M)
        cell.setTextColor(ContextCompat.getColor(fragment.requireContext(), R.color.c_text_primary))
        cell.setBackgroundResource(R.drawable.bg_category_emoji_option)
        cell.contentDescription = name
        cell.isClickable = true
        cell.isFocusable = true
        fragment.requireContext().withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackground)) {
            cell.foreground = getDrawable(0)
        }
        val params: GridLayout.LayoutParams = GridLayout.LayoutParams()
        params.width = size
        params.height = size
        params.setMargins(0, 0, gap, gap)
        cell.layoutParams = params
        cell.setOnClickListener { view: View ->
            HapticFeedbacks.performClick(view)
            onClick()
        }
        return cell
    }
}
