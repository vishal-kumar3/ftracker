package com.ftracker.mobile.core.notifications

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object NotificationEventBus {
    private const val EXTRA_BUFFER_CAPACITY: Int = 64
    private val mutableEvents: MutableSharedFlow<CapturedNotification> = MutableSharedFlow(
        extraBufferCapacity = EXTRA_BUFFER_CAPACITY
    )
    val events: SharedFlow<CapturedNotification> = mutableEvents.asSharedFlow()

    fun publish(notification: CapturedNotification): Boolean {
        return mutableEvents.tryEmit(notification)
    }
}
