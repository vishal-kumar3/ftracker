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
        assertNotNull(view.findViewById(R.id.amountText))
        assertNotNull(view.findViewById(R.id.accountText))
        assertNotNull(view.findViewById(R.id.cardNumberText))
        assertNotNull(view.findViewById(R.id.dateTimeText))
        assertNotNull(view.findViewById(R.id.merchantText))
        assertNotNull(view.findViewById(R.id.confidenceText))
        assertNotNull(view.findViewById(R.id.remainingCountText))
        assertNotNull(view.findViewById(R.id.rawToggle))
        assertNotNull(view.findViewById(R.id.rawBodyText))
        assertNotNull(view.findViewById(R.id.categoryChipGroup))
        assertNotNull(view.findViewById(R.id.categoryRenameHint))
        assertNotNull(view.findViewById(R.id.discardButton))
        assertNotNull(view.findViewById(R.id.editButton))
        assertNotNull(view.findViewById(R.id.approveButton))
        assertNotNull(view.findViewById(R.id.duplicateHintText))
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
