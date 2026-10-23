package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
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
                GallerySamples.buildAll(context).forEach { (name: String, view: View) ->
                    view.measure(widthSpec, View.MeasureSpec.UNSPECIFIED)
                    assertTrue("$name night=$isNight", view.measuredHeight > 0)
                }
            }
        }
    }

    @Test
    fun gallery_launchesAndTogglesDark(): Unit {
        ActivityScenario.launch(ComponentGalleryActivity::class.java).use { scenario: ActivityScenario<ComponentGalleryActivity> ->
            var before: ComponentGalleryActivity? = null
            scenario.onActivity { activity: ComponentGalleryActivity ->
                before = activity
                activity.delegate.localNightMode = AppCompatDelegate.MODE_NIGHT_YES
            }
            val deadlineMs: Long = android.os.SystemClock.uptimeMillis() + 30_000L
            var nightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED
            var sawNewInstance: Boolean = false
            while (android.os.SystemClock.uptimeMillis() < deadlineMs && !sawNewInstance) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                try {
                    scenario.onActivity { activity: ComponentGalleryActivity ->
                        if (activity !== before && activity.lifecycle.currentState == Lifecycle.State.RESUMED) {
                            nightMode = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                            sawNewInstance = nightMode == Configuration.UI_MODE_NIGHT_YES
                        }
                    }
                } catch (_: IllegalStateException) {
                    nightMode = Configuration.UI_MODE_NIGHT_UNDEFINED
                }
            }
            assertTrue(sawNewInstance)
            assertEquals(Configuration.UI_MODE_NIGHT_YES, nightMode)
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
