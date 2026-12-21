package com.ftracker.mobile.feature.counterparties.domain

data class CounterpartyIdentifierLabel(
    val idType: String,
    val normalizedValue: String
)

data class CounterpartyIdentifierGroup(
    val idType: String,
    val labels: List<String>
)

object CounterpartyCopy {
    const val ACCOUNT_MASK_IFSC: String = "ACCOUNT_MASK_IFSC"
    const val NAME_ALIAS: String = "NAME_ALIAS"
    const val VPA: String = "VPA"
    fun identifierLabel(idType: String, normalizedValue: String): String {
        if (idType == ACCOUNT_MASK_IFSC) {
            val parts: List<String> = normalizedValue.split("|", limit = 2)
            if (parts.size == 2) {
                return "${parts[0]} · ${parts[1]}"
            }
        }
        return normalizedValue
    }
    fun groupedIdentifiers(identifiers: List<CounterpartyIdentifierLabel>): List<CounterpartyIdentifierGroup> {
        val groups: MutableList<CounterpartyIdentifierGroup> = mutableListOf()
        val aliases: MutableList<String> = mutableListOf()
        for (identifier: CounterpartyIdentifierLabel in identifiers) {
            if (identifier.idType == NAME_ALIAS) {
                aliases += identifier.normalizedValue
                continue
            }
            groups += CounterpartyIdentifierGroup(
                identifier.idType,
                listOf(identifierLabel(identifier.idType, identifier.normalizedValue))
            )
        }
        if (aliases.isNotEmpty()) {
            groups += CounterpartyIdentifierGroup(NAME_ALIAS, aliases)
        }
        return groups
    }
}
