package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.SheetRecordPaymentBinding
import com.ftracker.mobile.databinding.SheetThingsToNoteBinding
import com.ftracker.mobile.gallery.ComponentGalleryActivity
import com.ftracker.mobile.gallery.GallerySamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComponentGalleryTest {
    @Test
    fun everyComponent_inflatesInLightAndDarkAtLargeFont(): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            listOf(false, true).forEach { isNight: Boolean ->
                val context: Context = themed(isNight, fontScale = 1.3f)
                val widthSpec: Int = View.MeasureSpec.makeMeasureSpec(
                    (360 * context.resources.displayMetrics.density).toInt(),
                    View.MeasureSpec.EXACTLY
                )
                val views: List<Pair<String, View>> = GallerySamples.buildAll(context) + listOf(
                    "Record payment" to SheetRecordPaymentBinding.inflate(
                        LayoutInflater.from(context),
                        FrameLayout(context),
                        false
                    ).root,
                    "Things to note" to SheetThingsToNoteBinding.inflate(
                        LayoutInflater.from(context),
                        FrameLayout(context),
                        false
                    ).root,
                    "Numpad" to NumpadView(context)
                )
                views.forEach { (name: String, view: View) ->
                    view.measure(widthSpec, View.MeasureSpec.UNSPECIFIED)
                    assertTrue("$name night=$isNight", view.measuredHeight > 0)
                }
            }
        }
    }

    @Test
    fun gallery_launchesAndTogglesDark(): Unit {
        ActivityScenario.launch(ComponentGalleryActivity::class.java).use { scenario: ActivityScenario<ComponentGalleryActivity> ->
            scenario.onActivity { activity: ComponentGalleryActivity ->
                activity.delegate.localNightMode = AppCompatDelegate.MODE_NIGHT_YES
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity: ComponentGalleryActivity ->
                assertEquals(AppCompatDelegate.MODE_NIGHT_YES, activity.delegate.localNightMode)
                assertEquals(
                    Configuration.UI_MODE_NIGHT_YES,
                    activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                )
                assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
            }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun valueRowAndSuggestedCategory_describeState(): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context: Context = themed(isNight = false, fontScale = 1f)
            val row: ListRowView = ListRowView(context)
            row.bind(
                ListRowModel(
                    title = "Language",
                    subtitle = null,
                    iconRes = R.drawable.ic_bell,
                    trailing = ListRowTrailing.VALUE,
                    value = "English"
                )
            )
            val rowDescription: String = row.contentDescription?.toString().orEmpty()
            assertTrue(rowDescription, rowDescription.contains("English"))
            val key: CategoryKeyView = CategoryKeyView(context)
            key.bind(
                CategoryKeyModel(
                    categoryId = "dining",
                    label = "Dining",
                    shortcut = null,
                    state = CategoryKeyState.SUGGESTED
                )
            )
            val keyDescription: String = key.contentDescription?.toString().orEmpty()
            assertTrue(keyDescription, keyDescription.contains("Likely"))
        }
    }

    private fun themed(isNight: Boolean, fontScale: Float): Context {
        val base: Context = ApplicationProvider.getApplicationContext()
        val config: Configuration = Configuration(base.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            this.fontScale = fontScale
        }
        return ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_Ftracker)
    }
}
