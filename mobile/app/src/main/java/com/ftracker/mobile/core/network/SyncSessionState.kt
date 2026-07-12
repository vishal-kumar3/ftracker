package com.ftracker.mobile.core.network

sealed interface SyncSessionState {
    data object Off : SyncSessionState
    data object Starting : SyncSessionState
    data class Active(
        val pin: String,
        val baseUrl: String,
        val serviceName: String?
    ) : SyncSessionState
    data object Stopping : SyncSessionState
    data class Error(val message: String) : SyncSessionState
}
