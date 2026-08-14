package com.ftracker.mobile.feature.notifications.domain

enum class InboxSwipeCommit {
    APPROVE,
    DISCARD
}

object InboxSwipe {
    fun commit(
        dx: Float,
        velocityX: Float,
        widthPx: Int,
        flingVelocity: Float = FLING_VELOCITY
    ): InboxSwipeCommit? {
        if (widthPx <= 0) {
            return null
        }
        val shouldCommit: Boolean =
            kotlin.math.abs(dx) > widthPx * COMMIT_FRACTION ||
                kotlin.math.abs(velocityX) > flingVelocity
        if (!shouldCommit) {
            return null
        }
        val towardRight: Boolean = if (kotlin.math.abs(dx) >= 1f) {
            dx > 0f
        } else {
            velocityX >= 0f
        }
        return if (towardRight) InboxSwipeCommit.APPROVE else InboxSwipeCommit.DISCARD
    }

    const val FLING_VELOCITY: Float = 800f
    private const val COMMIT_FRACTION: Float = 0.3f
}
