package com.ftracker.mobile.feature.notifications

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryKeyView
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.components.TriageKind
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
        assertNotNull(view.findViewById(R.id.remainingCountText))
        assertNotNull(view.findViewById(R.id.triageAlertToggle))
        assertNotNull(view.findViewById(R.id.triageAlertText))
        assertNotNull(view.findViewById(R.id.triageAlertExpanded))
        assertNotNull(view.findViewById(R.id.categoryKeyGrid))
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
        assertNotNull(view.findViewById(R.id.reviewFiledText))
        assertNotNull(view.findViewById(R.id.statusChip))
        assertNull(view.findViewById(R.id.lastDigitsInput))
        assertNull(view.findViewById(R.id.metaText))
    }

    @Test
    fun filterSheet_exposesParseDateAndAccountGroups(): Unit {
        val view: View = inflate(R.layout.dialog_inbox_filters)
        assertNotNull(view.findViewById(R.id.filterParseChipGroup))
        assertNotNull(view.findViewById(R.id.filterDateChipGroup))
        assertNotNull(view.findViewById(R.id.filterAccountChipGroup))
        assertNotNull(view.findViewById(R.id.filterCloseButton))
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
                    rawAlert = "Rs.349.00 spent on your SBI Credit Card ending with 6402."
                )
            )
            val grid: GridLayout = view.findViewById(R.id.categoryKeyGrid)
            val gap: Int = view.resources.getDimensionPixelSize(R.dimen.space_8)
            repeat(8) { index: Int ->
                val key: CategoryKeyView = CategoryKeyView(view.context)
                key.bind(CategoryKeyModel("id$index", "Key $index", index + 1, CategoryKeyState.DEFAULT))
                val params: GridLayout.LayoutParams = GridLayout.LayoutParams()
                params.width = 0
                params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                params.setMargins(0, 0, gap, gap)
                key.layoutParams = params
                grid.addView(key)
            }
            val density: Float = view.resources.displayMetrics.density
            val width: Int = (393f * density).toInt()
            val height: Int = (851f * density).toInt()
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, width, height)
            val swipe: View = view.findViewById(R.id.reviewSwipeArea)
            listOf(R.id.triageAmount, R.id.triageMeta, R.id.triageAlertToggle).forEach { id: Int ->
                assertTrue(id.toString(), fullyInside(view.findViewById(id), swipe))
            }
            val action: View = view.findViewById(R.id.actionRow)
            val actionRect: Rect = Rect()
            action.getDrawingRect(actionRect)
            (view as android.view.ViewGroup).offsetDescendantRectToMyCoords(action, actionRect)
            assertTrue(actionRect.bottom <= view.height)
        }
    }

    @Test
    fun exportDialog_exposesMessageAndUnmatchedCheckbox(): Unit {
        val view: View = inflate(R.layout.dialog_export_csv)
        assertNotNull(view.findViewById(R.id.exportMessage))
        assertNotNull(view.findViewById(R.id.includeUnmatchedCheck))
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
