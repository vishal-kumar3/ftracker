package com.ftracker.mobile.feature.notifications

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
class TeachParserLayoutTest {
    @Test
    fun teachScreen_exposesAlertPartsAndActions(): Unit {
        val view: View = inflate(R.layout.fragment_teach_parser)
        assertNotNull(view.findViewById(R.id.teachToolbar))
        assertNotNull(view.findViewById(R.id.teachRawAlert))
        assertNotNull(view.findViewById(R.id.teachTokenGroup))
        assertNotNull(view.findViewById(R.id.teachAmountRow))
        assertNotNull(view.findViewById(R.id.teachDirectionRow))
        assertNotNull(view.findViewById(R.id.teachAccountRow))
        assertNotNull(view.findViewById(R.id.teachPayeeRow))
        assertNotNull(view.findViewById(R.id.teachReferenceRow))
        assertNotNull(view.findViewById(R.id.teachSaveButton))
        assertNotNull(view.findViewById(R.id.teachNotTransactionButton))
        assertNotNull(view.findViewById(R.id.teachCopySampleButton))
        assertNotNull(view.findViewById(R.id.teachPrivacyText))
    }
    @Test
    fun compactRow_exposesTeachButton(): Unit {
        val view: View = inflate(R.layout.item_notification)
        assertNotNull(view.findViewById(R.id.teachButton))
        assertNotNull(view.findViewById(R.id.dismissButton))
    }
    private fun inflate(layoutRes: Int): View {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return LayoutInflater.from(themed).inflate(layoutRes, null)
    }
}
