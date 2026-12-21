package com.ftracker.mobile.core.transactions

data class IdentifierKey(val idType: String, val value: String)

object CounterpartyIdentifiers {
    const val VPA: String = "VPA"
    const val NAME_ALIAS: String = "NAME_ALIAS"
    private val vpaPattern: Regex = Regex("""\b[a-z0-9][a-z0-9._-]*@[a-z][a-z0-9]*(?!\.[a-z0-9])\b""", RegexOption.IGNORE_CASE)
    private val upiRefPrefix: Regex = Regex("""^\d{6,}-""")
    private val nonAlphanumeric: Regex = Regex("[^a-z0-9]+")
    fun normalizeName(name: String?): String =
        name.orEmpty().lowercase().replace(nonAlphanumeric, " ").trim()
    fun looksLikeVpaMerchant(merchantName: String?, vpa: String?): Boolean {
        if (merchantName.isNullOrBlank()) {
            return true
        }
        if (vpa.isNullOrBlank()) {
            return false
        }
        val merchant: String = merchantName.trim().lowercase()
        val canonical: String = canonicalVpa(vpa)
        if (merchant == canonical) {
            return true
        }
        val local: String = canonical.substringBefore("@")
        return merchant == local || local.startsWith("$merchant.") || local.startsWith("$merchant-")
    }
    fun shouldFillLinkedMerchant(
        merchantName: String?,
        vpa: String?,
        seenAliases: Collection<String>
    ): Boolean {
        if (looksLikeVpaMerchant(merchantName, vpa)) {
            return true
        }
        val merchant: String = merchantName?.trim().orEmpty()
        if (merchant.isEmpty()) {
            return true
        }
        val normalizedMerchant: String = normalizeName(merchant)
        return seenAliases.any { alias ->
            alias.equals(merchant, ignoreCase = true) ||
                normalizeName(alias) == normalizedMerchant
        }
    }
    fun canonicalVpa(raw: String): String {
        val lower: String = raw.trim().lowercase()
        val local: String = lower.substringBefore("@")
        val domain: String = lower.substringAfter("@", missingDelimiterValue = "")
        if (domain.isEmpty()) {
            return lower
        }
        return "${local.replace(upiRefPrefix, "")}@$domain"
    }
    fun fromText(rawText: String?, merchantName: String?): List<IdentifierKey> {
        val vpas: List<IdentifierKey> = vpaPattern.findAll(rawText.orEmpty())
            .map { IdentifierKey(VPA, canonicalVpa(it.value)) }.distinct().toList()
            .takeIf { it.size == 1 }.orEmpty()
        val alias: String = normalizeName(merchantName)
        return if (alias.length >= 2) vpas + IdentifierKey(NAME_ALIAS, alias) else vpas
    }
}
