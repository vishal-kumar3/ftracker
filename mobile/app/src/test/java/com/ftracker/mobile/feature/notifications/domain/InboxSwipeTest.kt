package com.ftracker.mobile.feature.notifications.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InboxSwipeTest {
    @Test
    fun commit_rightApprovesLeftDiscards(): Unit {
        val width: Int = 1000
        assertEquals(
            InboxSwipeCommit.APPROVE,
            InboxSwipe.commit(dx = 400f, velocityX = 0f, widthPx = width)
        )
        assertEquals(
            InboxSwipeCommit.DISCARD,
            InboxSwipe.commit(dx = -400f, velocityX = 0f, widthPx = width)
        )
        assertEquals(
            InboxSwipeCommit.APPROVE,
            InboxSwipe.commit(dx = 20f, velocityX = 900f, widthPx = width)
        )
        assertEquals(
            InboxSwipeCommit.DISCARD,
            InboxSwipe.commit(dx = -20f, velocityX = -900f, widthPx = width)
        )
        assertNull(InboxSwipe.commit(dx = 50f, velocityX = 10f, widthPx = width))
    }
}
