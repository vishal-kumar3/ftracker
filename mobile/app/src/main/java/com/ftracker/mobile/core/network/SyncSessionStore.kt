package com.ftracker.mobile.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SyncSessionStore {
    val state: StateFlow<SyncSessionState>
    fun update(state: SyncSessionState): Unit
}

class InMemorySyncSessionStore : SyncSessionStore {
    private val mutableState: MutableStateFlow<SyncSessionState> = MutableStateFlow(SyncSessionState.Off)
    override val state: StateFlow<SyncSessionState> = mutableState.asStateFlow()

    override fun update(state: SyncSessionState): Unit {
        mutableState.value = state
    }
}
