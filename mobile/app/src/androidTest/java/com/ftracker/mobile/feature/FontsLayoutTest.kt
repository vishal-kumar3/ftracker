package com.ftracker.mobile.feature

import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FontsLayoutTest {
    @Test
    fun homeTitle_usesSerifNotThemeBodyFont(): Unit {
        val ctx: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        val root = LayoutInflater.from(ctx).inflate(R.layout.fragment_home, null)
        val title: TextView = root.findViewById(R.id.titleText)
        val body: TextView = TextView(ctx)
        assertEquals(ResourcesCompat.getFont(ctx, R.font.instrument_serif_regular), title.typeface)
        assertNotEquals(title.typeface, body.typeface)
    }
}
