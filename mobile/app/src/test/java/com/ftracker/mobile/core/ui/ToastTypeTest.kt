package com.ftracker.mobile.core.ui

import com.ftracker.mobile.core.ui.components.ToastType
import org.junit.Assert.assertEquals
import org.junit.Test

class ToastTypeTest {
    @Test
    fun actionUndo_isUndoToast(): Unit {
        assertEquals(ToastType.UNDO, toastTypeFor("Spend removed", "Undo"))
    }

    @Test
    fun failedMessage_isErrorToast(): Unit {
        assertEquals(ToastType.ERROR, toastTypeFor("Couldn't save", "Retry"))
    }

    @Test
    fun plainMessage_isSuccessToast(): Unit {
        assertEquals(ToastType.SUCCESS, toastTypeFor("Limit saved", null))
    }
}
