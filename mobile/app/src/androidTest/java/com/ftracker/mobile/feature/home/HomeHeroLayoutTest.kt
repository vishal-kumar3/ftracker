package com.ftracker.mobile.feature.home

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.AmountView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeHeroLayoutTest {
    @Test
    fun hero_amountStaysOneLineAndContrastHoldsInLightAndDark(): Unit {
        listOf(false, true).forEach { isNight: Boolean ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val themed: Context = themed(isNight)
                val root: View = android.view.LayoutInflater.from(themed).inflate(R.layout.fragment_home, null)
                val card: View = root.findViewById(R.id.periodSpendCard)
                val amount: AmountView = root.findViewById(R.id.periodSpendAmount)
                card.visibility = View.VISIBLE
                amount.bind(AmountModel(amountMinor = 12_486_040L, tone = AmountTone.ON_HERO))
                val width: Int = (360f * themed.resources.displayMetrics.density).toInt()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                val whole: TextView = amount.findViewById(R.id.amountWhole)
                assertEquals(1, whole.lineCount)
                assertTrue(edgeInCard(amount, card) <= card.width)
                val hero: Int = themed.getColor(R.color.c_surface_hero)
                val onHero: Int = themed.getColor(R.color.c_text_on_hero)
                val muted: Int = themed.getColor(R.color.c_text_on_hero_muted)
                val over: Int = themed.getColor(R.color.c_hero_over)
                assertTrue(ColorUtils.calculateContrast(onHero, hero) >= 4.5)
                assertTrue(ColorUtils.calculateContrast(muted, hero) >= 4.5)
                assertTrue(ColorUtils.calculateContrast(over, hero) >= 3.0)
                assertEquals(onHero, whole.currentTextColor)
            }
        }
    }

    private fun edgeInCard(amount: View, card: View): Int {
        var right: Int = amount.right
        var parent: View = amount.parent as View
        while (parent !== card) {
            right += parent.left
            parent = parent.parent as View
        }
        return right
    }

    private fun themed(isNight: Boolean): Context {
        val base: Context = ApplicationProvider.getApplicationContext()
        val config: Configuration = Configuration(base.resources.configuration)
        val night: Int = if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        config.fontScale = 1.3f
        return ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_Ftracker)
    }
}
