package com.ftracker.mobile.feature.budgets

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
class BudgetsRulesLayoutTest {
    @Test
    fun budgetsScreen_exposesRowsAndSave(): Unit {
        val view: View = inflate(R.layout.fragment_budgets)
        assertNotNull(view.findViewById(R.id.budgetsToolbar))
        assertNotNull(view.findViewById(R.id.budgetTotalText))
        assertNotNull(view.findViewById(R.id.budgetRows))
        assertNotNull(view.findViewById(R.id.saveBudgetsButton))
    }

    @Test
    fun monthScreenExposesSectionsAndBudgetActions(): Unit {
        val view: View = inflate(R.layout.fragment_month)
        assertNotNull(view.findViewById(R.id.monthScopePicker))
        assertNotNull(view.findViewById(R.id.monthWhatChangedTab))
        assertNotNull(view.findViewById(R.id.monthBudgetsTab))
        assertNotNull(view.findViewById(R.id.monthAddsUpTab))
        assertNotNull(view.findViewById(R.id.monthBudgetRows))
        assertNotNull(view.findViewById(R.id.monthBridgeLines))
    }

    @Test
    fun rulesScreen_exposesListAndAddActions(): Unit {
        val view: View = inflate(R.layout.fragment_rules)
        assertNotNull(view.findViewById(R.id.rulesToolbar))
        assertNotNull(view.findViewById(R.id.rulesHelpText))
        assertNotNull(view.findViewById(R.id.ruleListCard))
        assertNotNull(view.findViewById(R.id.addRuleButton))
        assertNotNull(view.findViewById(R.id.ruleRows))
        assertNotNull(view.findViewById(R.id.rulesEmptyText))
    }

    @Test
    fun ruleEditor_exposesMatchCountAndSaveDeleteActions(): Unit {
        val view: View = inflate(R.layout.sheet_rule_editor)
        assertNotNull(view.findViewById(R.id.ruleEditorTitle))
        assertNotNull(view.findViewById(R.id.ruleMerchantInput))
        assertNotNull(view.findViewById(R.id.ruleCategoryChips))
        assertNotNull(view.findViewById(R.id.ruleMatchesText))
        assertNotNull(view.findViewById(R.id.ruleSaveButton))
        assertNotNull(view.findViewById(R.id.ruleDeleteButton))
    }

    private fun inflate(layoutRes: Int): View {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return LayoutInflater.from(themed).inflate(layoutRes, null)
    }
}
