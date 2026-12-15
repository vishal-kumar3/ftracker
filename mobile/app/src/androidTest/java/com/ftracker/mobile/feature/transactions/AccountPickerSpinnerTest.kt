package com.ftracker.mobile.feature.transactions

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Spinner
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountPickerSpinnerTest {
    @Test
    fun bindAccountPicker_tapOpensPickerOnceWithoutCrashing(): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context: Context = ContextThemeWrapper(
                ApplicationProvider.getApplicationContext<Context>(), R.style.Theme_Ftracker
            )
            val spinner: Spinner = Spinner(context)
            var actualOpenCount: Int = 0
            EditTransactionDialog.bindAccountPicker(spinner) { actualOpenCount += 1 }
            val now: Long = SystemClock.uptimeMillis()
            val down: MotionEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1f, 1f, 0)
            val up: MotionEvent = MotionEvent.obtain(now, now + 50L, MotionEvent.ACTION_UP, 1f, 1f, 0)
            spinner.dispatchTouchEvent(down)
            spinner.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
            assertEquals(1, actualOpenCount)
        }
    }
}
