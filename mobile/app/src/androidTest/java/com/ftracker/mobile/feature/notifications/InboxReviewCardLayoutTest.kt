package com.ftracker.mobile.feature.notifications

import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.R
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertNotNull(view.findViewById(R.id.categoryMatchList))
        assertNotNull(view.findViewById(R.id.categoryCreateHint))
    }

    @Test
    fun exportDialog_exposesMessageAndUnmatchedCheckbox(): Unit {
        val view: View = inflate(R.layout.dialog_export_csv)
        assertNotNull(view.findViewById(R.id.exportMessage))
        assertNotNull(view.findViewById(R.id.includeUnmatchedCheck))
    }

    private fun inflate(layoutRes: Int): View {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return LayoutInflater.from(themed).inflate(layoutRes, null)
    }
}
