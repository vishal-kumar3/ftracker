package com.ftracker.mobile.feature.counterparties

import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.R
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CounterpartiesLayoutTest {
    @Test
    fun counterpartiesScreen_exposesToolbarListAndEmpty(): Unit {
        val view: View = inflate(R.layout.fragment_counterparties)
        assertNotNull(view.findViewById(R.id.counterpartiesToolbar))
        assertNotNull(view.findViewById(R.id.counterpartiesList))
        assertNotNull(view.findViewById(R.id.counterpartiesEmpty))
    }
    @Test
    fun detailScreen_exposesNameChipsMonthAndActions(): Unit {
        val view: View = inflate(R.layout.fragment_counterparty_detail)
        assertNotNull(view.findViewById(R.id.counterpartyDetailToolbar))
        assertNotNull(view.findViewById(R.id.counterpartyDetailName))
        assertNotNull(view.findViewById(R.id.counterpartyKindChip))
        assertNotNull(view.findViewById(R.id.counterpartyCategoryChip))
        assertNotNull(view.findViewById(R.id.counterpartyIdentifierRows))
        assertNotNull(view.findViewById(R.id.counterpartyMonthSummary))
        assertNotNull(view.findViewById(R.id.counterpartyMergeButton))
        assertNotNull(view.findViewById(R.id.counterpartySplitButton))
        assertNotNull(view.findViewById(R.id.counterpartyForgetButton))
    }
    @Test
    fun linkSheet_exposesTitleChoicesAndActions(): Unit {
        val view: View = inflate(R.layout.sheet_link_vpa)
        assertNotNull(view.findViewById(R.id.linkVpaTitle))
        assertNotNull(view.findViewById(R.id.linkVpaSearch))
        assertNotNull(view.findViewById(R.id.linkVpaOptions))
        assertNotNull(view.findViewById(R.id.linkVpaKindGroup))
        assertNotNull(view.findViewById(R.id.linkVpaApplyPast))
        assertNotNull(view.findViewById(R.id.linkVpaConfirm))
        assertNotNull(view.findViewById(R.id.linkVpaNotNow))
    }
    private fun inflate(layoutRes: Int): View {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return LayoutInflater.from(themed).inflate(layoutRes, null)
    }
}
