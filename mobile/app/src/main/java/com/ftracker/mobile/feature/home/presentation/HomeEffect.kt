package com.ftracker.mobile.feature.home.presentation

import android.content.Intent

sealed interface HomeEffect {
    data class OpenIntent(val intent: Intent) : HomeEffect
    data class ShowMessage(val messageResId: Int) : HomeEffect
    /** A saved correction the user can take back: the snackbar's Undo sends [undo]. */
    data class ShowUndo(val messageResId: Int, val undo: HomeEvent) : HomeEffect
    data object OpenInbox : HomeEffect
    data object OpenAccounts : HomeEffect
}
