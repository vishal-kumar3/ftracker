package com.ftracker.mobile.feature.notifications

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.google.android.material.R as MaterialR
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryKeyView
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.feature.notifications.presentation.CategoryKeyPagerAdapter
import com.ftracker.mobile.feature.notifications.presentation.InboxUiModels
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InboxReviewCardLayoutTest {
    @Test
    fun reviewCard_exposesHeroRawChipsAndActions(): Unit {
        val view: View = inflate(R.layout.item_inbox_review_card)
        assertNotNull(view.findViewById(R.id.triageAmount))
        assertNotNull(view.findViewById(R.id.triageBank))
        assertNotNull(view.findViewById(R.id.triageAccount))
        assertNotNull(view.findViewById(R.id.triageTime))
        assertNotNull(view.findViewById(R.id.triageMerchant))
        assertNotNull(view.findViewById(R.id.triageMeta))
        assertNotNull(view.findViewById(R.id.triageConfidence))
        assertNotNull(view.findViewById(R.id.triageIdentifier))
        assertNotNull(view.findViewById(R.id.triageWhy))
        assertNotNull(view.findViewById(R.id.remainingCountText))
        assertNotNull(view.findViewById(R.id.triageAlertToggle))
        assertNotNull(view.findViewById(R.id.triageAlertText))
        assertNotNull(view.findViewById(R.id.triageAlertExpanded))
        assertNotNull(view.findViewById(R.id.categoryKeyPager))
        assertNotNull(view.findViewById(R.id.categoryPageDots))
        assertNotNull(view.findViewById(R.id.categoryRenameHint))
        assertNotNull(view.findViewById(R.id.discardButton))
        assertNotNull(view.findViewById(R.id.editButton))
        assertNotNull(view.findViewById(R.id.approveButton))
        assertNotNull(view.findViewById(R.id.actionRow))
        assertNotNull(view.findViewById(R.id.reviewCountRow))
        assertNotNull(view.findViewById(R.id.triageDuplicateBody))
        assertNotNull(view.findViewById(R.id.triageKeepBoth))
        assertNotNull(view.findViewById(R.id.triageDiscardDuplicate))
        assertNotNull(view.findViewById(R.id.reviewSwipeArea))
        assertNotNull(view.findViewById(R.id.reviewCardScroll))
        assertNotNull(view.findViewById(R.id.reviewFiledText))
        assertNotNull(view.findViewById(R.id.statusChip))
        assertNotNull(view.findViewById(R.id.reviewNotSure))
        assertNotNull(view.findViewById(R.id.reviewNameConfirmButton))
        assertNotNull(view.findViewById(R.id.reviewNameFixButton))
        assertNotNull(view.findViewById(R.id.approvalPreviewCard))
        assertNotNull(view.findViewById(R.id.approvalBudgetProgress))
        assertNull(view.findViewById(R.id.lastDigitsInput))
        assertNull(view.findViewById(R.id.metaText))
    }

    @Test
    fun optionsSheet_exposesViewAutoFileAndExistingInboxActions(): Unit {
        val view: View = inflate(R.layout.sheet_inbox_options)
        assertNotNull(view.findViewById(R.id.optionsViewButton))
        assertNotNull(view.findViewById(R.id.optionsAutoFileSwitch))
        assertNotNull(view.findViewById(R.id.optionsListenerButton))
        assertNotNull(view.findViewById(R.id.optionsReparseButton))
        assertNotNull(view.findViewById(R.id.optionsExportButton))
        assertNotNull(view.findViewById(R.id.optionsImportButton))
        assertNotNull(view.findViewById(R.id.optionsClearButton))
    }

    @Test
    fun compactDuplicateRow_exposesBothDecisions(): Unit {
        val view: View = inflate(R.layout.item_notification)
        assertNotNull(view.findViewById(R.id.duplicateActionsRow))
        assertNotNull(view.findViewById(R.id.twoSpendsButton))
        assertNotNull(view.findViewById(R.id.sameSpendButton))
    }

    @Test
    fun filterSheet_exposesParseDateAndAccountGroups(): Unit {
        val view: View = inflate(R.layout.dialog_inbox_filters)
        assertNotNull(view.findViewById(R.id.filterParseChipGroup))
        assertNotNull(view.findViewById(R.id.filterDateChipGroup))
        assertNotNull(view.findViewById(R.id.filterAccountChipGroup))
        assertNotNull(view.findViewById(R.id.filterCloseButton))
        assertNotNull(view.findViewById(R.id.filterClearButton))
    }

    @Test
    fun categoryPick_exposesSearchAndMatchList(): Unit {
        val view: View = inflate(R.layout.dialog_category_pick)
        assertNotNull(view.findViewById(R.id.categoryNameInput))
        assertNotNull(view.findViewById(R.id.categorySearchClear))
        assertNotNull(view.findViewById(R.id.categoryMatchList))
        assertNotNull(view.findViewById(R.id.categoryPickEmpty))
        assertNotNull(view.findViewById(R.id.categoryPickEmptyTitle))
        assertNotNull(view.findViewById(R.id.categoryPickCreateMatch))
        assertNotNull(view.findViewById(R.id.categorySheetClose))
    }

    @Test
    fun reviewCard_fitsAmountMetaAndActionsAtPhoneHeight(): Unit {
        assertReviewCardFits(widthDp = 393f, heightDp = 851f, isCompact = false, keyCount = 8)
    }

    @Test
    fun reviewCard_fitsActionRowAtShortHeight(): Unit {
        assertReviewCardFits(widthDp = 360f, heightDp = 640f, isCompact = true, keyCount = 4)
    }

    @Test
    fun exportDialog_exposesMessageAndUnmatchedCheckbox(): Unit {
        val view: View = inflate(R.layout.dialog_export_csv)
        assertNotNull(view.findViewById(R.id.exportMessage))
        assertNotNull(view.findViewById(R.id.includeUnmatchedCheck))
    }

    private fun assertReviewCardFits(widthDp: Float, heightDp: Float, isCompact: Boolean, keyCount: Int): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view: View = inflate(R.layout.item_inbox_review_card)
            val triage: TriageCardView = view.findViewById(R.id.reviewTriageCard)
            triage.bind(
                TriageCardModel(
                    bankCode = "SBI",
                    accountLabel = "SBI Card 6402",
                    timeLabel = "12 Jul, 10:04",
                    amount = AmountModel(amountMinor = 34900L, tone = AmountTone.DEBIT, isSigned = true),
                    merchant = "Sample Merchant",
                    isMerchantUnknown = false,
                    meta = "Money out · Card",
                    kind = TriageKind.DEFAULT,
                    rawAlert = "Rs.349.00 spent on your SBI Credit Card ending with 6402.",
                    identifier = "Payee asha.test@okaxis\nRef UTR 600000001357",
                    confidenceChip = "Medium confidence",
                    whyLine = "Why medium? The alert matched a general pattern, not a bank-specific one. The payee name was cleaned from the raw alert text. The sender is a known bank or UPI app."
                )
            )
            triage.isCompact = isCompact
            view.findViewById<View>(R.id.reviewCountRow).isVisible = !isCompact
            view.findViewById<View>(R.id.categoryRenameHint).isVisible = !isCompact
            val pager: RecyclerView = view.findViewById(R.id.categoryKeyPager)
            pager.layoutManager = LinearLayoutManager(view.context, RecyclerView.VERTICAL, false)
            pager.layoutParams.height = CategoryKeyPagerAdapter.pageHeight(view.context, rows = keyCount / 4)
            val pagerAdapter: CategoryKeyPagerAdapter = CategoryKeyPagerAdapter({ _, _ -> }, { _ -> }, {})
            pager.adapter = pagerAdapter
            // Two pages' worth of keys: only the first page should lay out inside the fixed pager height.
            val keys: List<CategoryKeyModel> = (0 until keyCount * 2).map { index: Int ->
                CategoryKeyModel("id$index", "Key $index", null, CategoryKeyState.DEFAULT)
            }
            pagerAdapter.submit(InboxUiModels.categoryPages(keys, keyCount))
            val density: Float = view.resources.displayMetrics.density
            val width: Int = (widthDp * density).toInt()
            val chrome: Int = view.resources.getDimensionPixelSize(R.dimen.min_touch_target) +
                view.resources.getDimensionPixelSize(MaterialR.dimen.m3_bottom_nav_min_height)
            val height: Int = (heightDp * density).toInt() - chrome
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, width, height)
            val swipe: View = view.findViewById(R.id.reviewSwipeArea)
            listOf(R.id.triageAmount, R.id.triageMeta, R.id.triageAlertToggle).forEach { id: Int ->
                assertTrue(id.toString(), fullyInside(view.findViewById(id), swipe))
            }
            assertTrue(triage.findViewById<View>(R.id.triageIdentifier).isVisible)
            assertTrue(triage.findViewById<View>(R.id.triageWhy).isVisible)
            assertTrue(triage.findViewById<View>(R.id.triageConfidence).isVisible)
            assertTrue(fullyInside(view.findViewById(R.id.triageIdentifier), swipe))
            assertTrue(fullyInside(view.findViewById(R.id.triageWhy), swipe))
            val identifierView: android.widget.TextView = view.findViewById(R.id.triageIdentifier)
            assertTrue(identifierView.text.contains("asha.test@okaxis"))
            assertTrue(identifierView.ellipsize == null)
            val action: View = view.findViewById(R.id.actionRow)
            val actionRect: Rect = Rect()
            action.getDrawingRect(actionRect)
            (view as android.view.ViewGroup).offsetDescendantRectToMyCoords(action, actionRect)
            assertTrue(actionRect.top >= 0 && actionRect.bottom <= view.height)
            val page: GridLayout = pager.getChildAt(0) as GridLayout
            assertTrue(page.childCount == keyCount)
            assertTrue(page.getChildAt(keyCount - 1).id == R.id.inbox_add_category_chip)
            val lastKey: View = page.getChildAt(keyCount - 1)
            assertTrue(fullyInside(lastKey, pager))
            if (isCompact) {
                assertTrue(!view.findViewById<View>(R.id.reviewCountRow).isVisible)
                assertTrue(!view.findViewById<View>(R.id.categoryRenameHint).isVisible)
                assertTrue(!triage.findViewById<View>(R.id.triageAlertCollapsed).isVisible)
            }
        }
    }

    @Test
    fun selectedCategoryKey_hasSameSizeAsDefault(): Unit {
        val context: android.content.Context = inflate(R.layout.item_inbox_review_card).context
        val widthSpec: Int = View.MeasureSpec.makeMeasureSpec(
            context.resources.getDimensionPixelSize(R.dimen.comp_category_key_width),
            View.MeasureSpec.AT_MOST
        )
        val heightSpec: Int = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val sizes: MutableList<Pair<Int, Int>> = mutableListOf()
        // bind() starts the card's state-list animator, which needs a Looper thread.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            listOf(
                CategoryKeyState.DEFAULT,
                CategoryKeyState.SUGGESTED,
                CategoryKeyState.SELECTED
            ).forEach { state: CategoryKeyState ->
                val key: CategoryKeyView = CategoryKeyView(context)
                key.bind(CategoryKeyModel("dining", "Dining", 1, state))
                key.measure(widthSpec, heightSpec)
                sizes.add(key.measuredWidth to key.measuredHeight)
            }
        }
        assertTrue(sizes.toString(), sizes.distinct().size == 1)
    }

    private fun fullyInside(child: View, parent: View): Boolean {
        val rect: Rect = Rect()
        child.getDrawingRect(rect)
        (parent as android.view.ViewGroup).offsetDescendantRectToMyCoords(child, rect)
        return rect.top >= 0 && rect.left >= 0 && rect.bottom <= parent.height && rect.right <= parent.width
    }

    private fun inflate(layoutRes: Int): View {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return LayoutInflater.from(themed).inflate(layoutRes, null)
    }
}
