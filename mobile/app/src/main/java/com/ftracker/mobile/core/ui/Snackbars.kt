package com.ftracker.mobile.core.ui

import android.view.View
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.google.android.material.snackbar.Snackbar

fun Fragment.showAnchoredSnackbar(
    message: CharSequence,
    actionLabelRes: Int? = null,
    onAction: (() -> Unit)? = null
): Unit {
    val root: View = view ?: return
    val bar: Snackbar = Snackbar.make(root, message, Snackbar.LENGTH_LONG)
    activity?.findViewById<View>(R.id.bottomNavigation)?.let { nav ->
        bar.anchorView = nav
    }
    if (actionLabelRes != null && onAction != null) {
        bar.setAction(actionLabelRes) { onAction() }
    }
    bar.show()
}

fun Fragment.showAnchoredSnackbar(
    messageResId: Int,
    actionLabelRes: Int? = null,
    onAction: (() -> Unit)? = null
): Unit {
    val root: View = view ?: return
    showAnchoredSnackbar(root.context.getString(messageResId), actionLabelRes, onAction)
}
