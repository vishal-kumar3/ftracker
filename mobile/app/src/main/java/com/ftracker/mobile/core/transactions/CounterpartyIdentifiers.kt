package com.ftracker.mobile.core.transactions

data class IdentifierKey(val idType: String, val value: String)

object CounterpartyIdentifiers {
    const val VPA: String = "VPA"
    const val NAME_ALIAS: String = "NAME_ALIAS"
    private val vpaPattern: Regex = Regex("""\b[a-z0-9][a-z0-9._-]*@[a-z][a-z0-9]*(?!\.[a-z0-9])\b""", RegexOption.IGNORE_CASE)
    private val nonAlphanumeric: Regex = Regex("[^a-z0-9]+")
    fun normalizeName(name: String?): String =
        name.orEmpty().lowercase().replace(nonAlphanumeric, " ").trim()
    fun fromText(rawText: String?, merchantName: String?): List<IdentifierKey> {
        val vpas: List<IdentifierKey> = vpaPattern.findAll(rawText.orEmpty())
            .map { IdentifierKey(VPA, it.value.lowercase()) }.distinct().toList()
            .takeIf { it.size == 1 }.orEmpty()
        val alias: String = normalizeName(merchantName)
        return if (alias.length >= 2) vpas + IdentifierKey(NAME_ALIAS, alias) else vpas
    }
}
