package com.ftracker.mobile.core.ui.components

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.view.ViewCompat
import com.ftracker.mobile.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable

private data class ButtonIconSnapshot(
    val icon: Drawable?,
    val iconTint: ColorStateList?,
    val isEnabled: Boolean
)

fun MaterialButton.setLoading(isLoading: Boolean): Unit {
    val tagKey: Int = R.id.component_button_previous_icon
    if (!isLoading) {
        val snapshot: ButtonIconSnapshot = getTag(tagKey) as? ButtonIconSnapshot ?: return
        setTag(tagKey, null)
        (icon as? IndeterminateDrawable<*>)?.stop()
        icon = snapshot.icon
        iconTint = snapshot.iconTint
        isEnabled = snapshot.isEnabled
        ViewCompat.setStateDescription(this, null)
        return
    }
    if (getTag(tagKey) !is ButtonIconSnapshot) {
        val current: Drawable? = icon
        val stored: Drawable? = current?.constantState?.newDrawable()?.mutate() ?: current
        setTag(tagKey, ButtonIconSnapshot(stored, iconTint, isEnabled))
    }
    val color: Int = currentTextColor
    isEnabled = false
    val spec: CircularProgressIndicatorSpec = CircularProgressIndicatorSpec(context, null)
    val size: Int = if (iconSize > 0) iconSize else resources.getDimensionPixelSize(R.dimen.comp_icon_lg)
    spec.indicatorColors = intArrayOf(color)
    spec.trackColor = Color.TRANSPARENT
    spec.indicatorSize = size
    spec.indicatorInset = 0
    spec.trackThickness = (size / 8).coerceAtLeast(resources.getDimensionPixelSize(R.dimen.comp_stroke))
    val spinner: IndeterminateDrawable<CircularProgressIndicatorSpec> =
        IndeterminateDrawable.createCircularDrawable(context, spec)
    iconTint = null
    icon = spinner
    spinner.callback = this
    // start() passes animate=false and skips the spinner on API 23+. setVisible starts it.
    spinner.setVisible(true, true, true)
    ViewCompat.setStateDescription(this, context.getString(R.string.component_loading))
}
