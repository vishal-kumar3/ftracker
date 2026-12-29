package com.ftracker.mobile.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumpadInputTest {
    @Test
    fun input_acceptsOneDecimalPointAndAtMostTwoPaiseDigits(): Unit {
        var input: String = ""
        listOf('1', '.', '2', '3', '4').forEach { key: Char ->
            input = NumpadInput.append(input, key)
        }
        assertEquals("1.23", input)
        assertEquals("1.23", NumpadInput.append(input, '.'))
        assertEquals(123L, NumpadInput.amountMinor(input))
        assertEquals("1.2", NumpadInput.backspace(input))
    }

    @Test
    fun inputNormalizesLeadingZeroesAndConvertsPaiseWithoutRounding(): Unit {
        var input: String = ""
        listOf('0', '0', '7', '.', '5').forEach { key: Char ->
            input = NumpadInput.append(input, key)
        }
        assertEquals("7.5", input)
        assertEquals(750L, NumpadInput.amountMinor(input))
        assertEquals("100.05", NumpadInput.fromAmountMinor(10_005L))
    }

    @Test
    fun inputRejectsValuesAboveLongPaiseLimit(): Unit {
        assertNull(NumpadInput.amountMinor("92233720368547758.08"))
        assertEquals(
            "92233720368547758.0",
            NumpadInput.append("92233720368547758.0", '8')
        )
    }
}
