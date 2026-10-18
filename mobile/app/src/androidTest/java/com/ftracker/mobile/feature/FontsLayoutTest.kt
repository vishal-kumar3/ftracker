package com.ftracker.mobile.feature

import android.graphics.Paint
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FontsLayoutTest {
    @Test
    fun homeTitle_usesSerifNotThemeBodyFont(): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ctx: ContextThemeWrapper = ContextThemeWrapper(
                ApplicationProvider.getApplicationContext(),
                R.style.Theme_Ftracker
            )
            val inflater: LayoutInflater = LayoutInflater.from(ctx)
            val title: TextView = inflater.inflate(R.layout.fragment_home, null)
                .findViewById(R.id.titleText)
            val titleW: Float = Paint(title.paint).apply {
                textSize = 100f
                letterSpacing = 0f
            }.measureText(SAMPLE)
            val serifW: Float = Paint().apply {
                typeface = ResourcesCompat.getFont(ctx, R.font.instrument_serif_regular)
                textSize = 100f
            }.measureText(SAMPLE)
            val plexW: Float = Paint().apply {
                typeface = ResourcesCompat.getFont(ctx, R.font.ibm_plex_sans_regular)
                textSize = 100f
            }.measureText(SAMPLE)
            assertEquals(serifW, titleW, 0.5f)
            assertNotEquals(plexW, titleW, 0.5f)
            val switchView: TextView = inflater.inflate(R.layout.fragment_settings, null)
                .findViewById(R.id.dueRemindersSwitch)
            val switchW: Float = Paint(switchView.paint).apply {
                textSize = 100f
                letterSpacing = 0f
            }.measureText(SAMPLE)
            assertEquals(plexW, switchW, 0.5f)
        }
    }

    private companion object {
        private const val SAMPLE: String = "Hamburgefonstiv Home"
    }
}
