package com.ftracker.mobile.core.ui

import androidx.fragment.app.Fragment
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType

fun Fragment.showAnchoredSnackbar(
    message: CharSequence,
    actionLabelRes: Int? = null,
    onAction: (() -> Unit)? = null
): Unit {
    val host: MainActivity = activity as? MainActivity ?: return
    val actionLabel: String? = actionLabelRes?.let { resId -> host.getString(resId) }
    host.showFeedbackToast(
        ToastModel(toastTypeFor(message.toString(), actionLabel), message.toString(), actionLabel),
        onAction
    )
}

fun Fragment.showAnchoredSnackbar(
    messageResId: Int,
    actionLabelRes: Int? = null,
    onAction: (() -> Unit)? = null
): Unit {
    showAnchoredSnackbar(getString(messageResId), actionLabelRes, onAction)
}

internal fun toastTypeFor(message: String, actionLabel: String?): ToastType {
    val text: String = message.lowercase()
    val isError: Boolean = text.contains("fail") ||
        text.contains("error") ||
        text.contains("couldn't") ||
        text.contains("could not") ||
        text.contains("can't")
    if (isError) {
        return ToastType.ERROR
    }
    if (!actionLabel.isNullOrBlank()) {
        return ToastType.UNDO
    }
    return ToastType.SUCCESS
}
