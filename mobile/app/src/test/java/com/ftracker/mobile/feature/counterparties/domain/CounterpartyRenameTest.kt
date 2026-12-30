package com.ftracker.mobile.feature.counterparties.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CounterpartyRenameTest {
    @Test
    fun trimsValidNameAndRejectsBlankOrLongName(): Unit {
        assertEquals("Cafe", CounterpartyRename.trimmedName("  Cafe  "))
        assertEquals("x".repeat(60), CounterpartyRename.trimmedName("x".repeat(60)))
        assertNull(CounterpartyRename.trimmedName("  \n "))
        assertNull(CounterpartyRename.trimmedName("x".repeat(61)))
    }
}
