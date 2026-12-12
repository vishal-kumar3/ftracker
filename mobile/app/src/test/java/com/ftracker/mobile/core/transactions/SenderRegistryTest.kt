package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SenderRegistryTest {
    @Test
    fun dltPrefixesNormalizeToTheSameTrustedBank(): Unit {
        val headers: List<String> = listOf(
            "AX-HDFCBK-S",
            "VM-HDFCBK-S",
            "BP-HDFCBK-S",
            "JD-HDFCBK-S",
            "JX-HDFCBK-S",
            "HDFCBK"
        )
        val actualMatches: List<SenderMatch> = headers.map { title ->
            assertNotNull(SenderRegistry.resolve(title, "com.google.android.apps.messaging"))
        }
        assertEquals(listOf("HDFCBK", "HDFCBK", "HDFCBK", "HDFCBK", "HDFCBK", "HDFCBK"), headers.map { title ->
            SenderRegistry.normalizeHeader(title)
        })
        assertTrue(actualMatches.all { match -> match.bankCode == "HDFC" })
        assertTrue(actualMatches.all { match -> match.channelKind == SenderChannelKind.SMS })
        assertTrue(actualMatches.all { match -> match.isTrusted })
    }

    @Test
    fun unknownSenderDoesNotResolve(): Unit {
        assertNull(SenderRegistry.resolve("Sample Alerts", "com.android.shell"))
    }

    @Test
    fun bankLookingChatTitleIsNotTrusted(): Unit {
        val actualMatch: SenderMatch = assertNotNull(SenderRegistry.resolve("HDFC Alert", "com.whatsapp"))
        assertEquals("HDFC", actualMatch.bankCode)
        assertEquals(SenderChannelKind.APP, actualMatch.channelKind)
        assertFalse(actualMatch.isTrusted)
    }

    @Test
    fun knownEmailSenderMapsToTrustedEmailChannel(): Unit {
        val actualMatch: SenderMatch = assertNotNull(SenderRegistry.resolve("neftinfo.itps", "com.google.android.gm"))
        assertEquals("SBI", actualMatch.bankCode)
        assertEquals(SenderChannelKind.EMAIL, actualMatch.channelKind)
        assertTrue(actualMatch.isTrusted)
    }
}
