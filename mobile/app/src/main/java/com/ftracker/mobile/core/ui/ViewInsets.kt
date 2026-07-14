package com.ftracker.mobile.core.ui

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

fun View.applySystemBarInsets(
    applyTop: Boolean = true,
    applyBottom: Boolean = true
): Unit {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.updatePadding(
            top = if (applyTop) bars.top else view.paddingTop,
            bottom = if (applyBottom) bars.bottom else view.paddingBottom
        )
        insets
    }
}
