package com.ftracker.mobile.core.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class ComponentA11yTest {
    @Test
    fun joinContentDescription_skipsBlankParts(): Unit {
        val actual: String = joinContentDescription(
            listOf("Zomato", "Debit ₹120.00", "", "  ", null, "AXIS ••1234")
        )
        assertEquals("Zomato, Debit ₹120.00, AXIS ••1234", actual)
    }

    @Test
    fun joinContentDescription_allBlank_isEmpty(): Unit {
        assertEquals("", joinContentDescription(listOf(null, "", " ")))
    }
}
