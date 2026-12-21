package com.ftracker.mobile.feature.counterparties.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CounterpartiesViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val repository: CounterpartyRepository =
        (application as FtrackerApplication).counterpartyRepository
    private val mutableUiState: MutableStateFlow<CounterpartiesUiState> =
        MutableStateFlow(CounterpartiesUiState())
    val uiState: StateFlow<CounterpartiesUiState> = mutableUiState.asStateFlow()
    init {
        onEvent(CounterpartiesEvent.Refresh)
    }
    fun onEvent(event: CounterpartiesEvent): Unit {
        when (event) {
            CounterpartiesEvent.Refresh -> refresh()
        }
    }
    private fun refresh(): Unit {
        viewModelScope.launch {
            val items: List<CounterpartyListItem> = repository.listLive().map { row ->
                val identifiers = repository.listIdentifiers(row.id)
                val first: String? = identifiers.firstOrNull()?.normalizedValue
                CounterpartyListItem(
                    id = row.id,
                    name = row.displayName,
                    meta = listOfNotNull(kindLabel(row.kind), first).joinToString(" · ")
                )
            }
            mutableUiState.value = CounterpartiesUiState(items = items, isEmpty = items.isEmpty())
        }
    }
    private fun kindLabel(kind: String): String {
        val app: Application = getApplication()
        return when (kind) {
            "PERSON" -> app.getString(R.string.counterparty_kind_person)
            "MERCHANT" -> app.getString(R.string.counterparty_kind_merchant)
            "ISSUER" -> app.getString(R.string.counterparty_kind_issuer)
            "BILLER" -> app.getString(R.string.counterparty_kind_biller)
            "WALLET" -> app.getString(R.string.counterparty_kind_wallet)
            "OWN_ACCOUNT" -> app.getString(R.string.counterparty_kind_own)
            else -> kind
        }
    }
}
