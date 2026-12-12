package com.ftracker.mobile.feature.pickers.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PickerOrderingTest {
    @Test
    fun frequencyRecentAndAlphabeticalOrderAndFilter(): Unit {
        val options: List<PickerOption> = listOf(
            PickerOption("1", "Zeta", null, 2, 100L),
            PickerOption("2", "Alpha", null, 2, 200L),
            PickerOption("3", "Unused", null, 0, null),
            PickerOption("4", "Beta", null, 1, 300L)
        )
        val actual: List<PickerOption> = options.sortedWith(PickerOrdering.byFrequencyThenRecent)
        assertEquals(listOf("2", "1", "4", "3"), actual.map { it.id })
        assertEquals(listOf("2"), PickerOrdering.filter(options, "alpha").map { it.id })
    }
}
