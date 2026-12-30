package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InboxAlertWordsTest {
    @Test
    fun highlights_marksAmountCardAndName(): Unit {
        val text: String = "Alert: Rs.486 spent on card 5012 at SAMPLE CAFE on 30-12-26."
        val marked: List<String> = InboxAlertWords.highlights(text, 48600L, "5012", "Sample Cafe")
            .map { highlight -> text.substring(highlight.range) }
        assertEquals(listOf("Rs.486", "5012", "SAMPLE CAFE"), marked)
    }

    @Test
    fun highlights_keepsPaiseAndSkipsMissingParts(): Unit {
        val text: String = "INR 1,299.50 debited, ref 1299"
        val marked: List<String> = InboxAlertWords.highlights(text, 129950L, null, "")
            .map { highlight -> text.substring(highlight.range) }
        assertEquals(listOf("INR 1,299.50"), marked)
    }

    @Test
    fun teachSpans_usesTappedAmountAndDirectionWord(): Unit {
        val text: String = "Sample music renewed, Rs 299.00 debited Ref 0042"
        val tokens: List<TeachToken> = UserTemplateMatcher.tokenize(text)
        val amountIndex: Int? = InboxAlertWords.guessAmountIndex(tokens)
        assertEquals("299.00", tokens[amountIndex!!].text)
        assertEquals(TransactionType.DEBIT, InboxAlertWords.guessDirection(tokens))
        val spans = InboxAlertWords.teachSpans(tokens, amountIndex, TransactionType.DEBIT)!!
        assertEquals(listOf("299.00", "debited"), spans.map { span -> text.substring(span.start, span.end) })
        assertNull(InboxAlertWords.teachSpans(tokens, amountIndex, TransactionType.CREDIT))
        assertNull(InboxAlertWords.teachSpans(tokens, null, TransactionType.DEBIT))
    }
}
