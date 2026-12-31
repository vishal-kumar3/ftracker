package com.ftracker.mobile.core.transactions

import java.util.Locale

enum class SenderChannelKind {
    SMS,
    EMAIL,
    APP
}

data class SenderMatch(
    val bankCode: String?,
    val channelKind: SenderChannelKind,
    val isTrusted: Boolean
)

object SenderRegistry {
    private val smsApps: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.android.messaging",
        "com.android.mms",
        "com.samsung.android.messaging"
    )
    private val emailApps: Set<String> = setOf(
        "com.google.android.gm",
        "com.microsoft.office.outlook"
    )
    private val senderApps: Set<String> = smsApps + emailApps
    private val emailSenderBanks: Map<String, String> = mapOf(
        "neftinfo.itps" to "SBI"
    )
    private const val NOT_THE_BANK: String =
        """(?!\s+(?:LIFE|ERGO|PRUDENTIAL|LOMBARD|MUTUAL|MF\b|AMC|SECURITIES|SEC\b|DIRECT|FINANCE|MAX))"""
    private val senderHeader: Regex = Regex("""^(?:[A-Z]{2}-)?[A-Z0-9]{5,8}(?:-[A-Z])?$""")
    private val dltOperatorPrefix: Regex = Regex("""^[A-Z]{2}-""")
    private val dltMessageSuffix: Regex = Regex("""-[STP]$""")
    private val payeeSide: Regex =
        Regex("""\b(?:TO|TOWARDS)\s+(?!YOUR\b|UR\b)(?:\S*[A-Z]\S*\s+){0,2}$""")
    // Fixed list: add a header only after a synthetic fixture shows the new sender.
    private val bankSignals: List<Pair<String, Regex>> = listOf(
        "HDFC" to Regex("""\bHDFC(?:BK|BANK)?\b$NOT_THE_BANK"""),
        "AXIS" to Regex("""\bAXISBK\b|\bAXIS\b$NOT_THE_BANK"""),
        "SBI" to Regex("""\b(?:SBI[A-Z]{0,4}|ATMSBI|CBSSBI)\b$NOT_THE_BANK|\bSTATE\s+BANK\b"""),
        "ICICI" to Regex("""\bICICI(?:B|T|BK|BNK|BANK)?\b$NOT_THE_BANK"""),
        "KOTAK" to Regex("""\bKOTAK[A-Z]{0,3}\b$NOT_THE_BANK"""),
        "SLICE" to Regex("""\bSLICE\b|\bSLCBNK\b"""),
        "IDFC" to Regex("""\bIDFC(?:FB)?\b"""),
        "YES" to Regex("""\bYES\s*BANK\b|\bYESBNK\b"""),
        // No bare "BOB": a chat titled "Bob" is not Bank of Baroda.
        "BOB" to Regex("""\bBANK\s+OF\s+BARODA\b|\bBOB(?:TXN|SMS|CRD|BNK)\b"""),
        "PNB" to Regex("""\bPNB(?:SMS)?\b|\bPUNJAB\s+NATIONAL\b""")
    )

    fun normalizeHeader(title: String): String? {
        val header: String = title.trim().uppercase(Locale.US)
        if (!senderHeader.matches(header)) {
            return null
        }
        return header.replace(dltOperatorPrefix, "").replace(dltMessageSuffix, "")
    }

    fun isPromotionalHeader(title: String): Boolean {
        val header: String = title.trim().uppercase(Locale.US)
        return senderHeader.matches(header) && header.endsWith("-P")
    }

    fun resolve(title: String, sourcePackage: String): SenderMatch? {
        val normalizedHeader: String? = normalizeHeader(title)
        val channelKind: SenderChannelKind = channelKindOf(title, sourcePackage)
        val isTrusted: Boolean = sourcePackage in senderApps || normalizedHeader != null
        val emailBank: String? = if (sourcePackage in emailApps) {
            emailSenderBanks[title.trim().lowercase(Locale.US)]
        } else {
            null
        }
        val bankCode: String? = emailBank ?: bankInText(normalizedHeader ?: title, skipPayeeSide = true)
        if (bankCode == null && !isTrusted) {
            return null
        }
        return SenderMatch(bankCode, channelKind, isTrusted)
    }

    fun channelKindOf(title: String, sourcePackage: String): SenderChannelKind {
        val normalizedHeader: String? = normalizeHeader(title)
        return when {
            sourcePackage in smsApps -> SenderChannelKind.SMS
            sourcePackage in emailApps -> SenderChannelKind.EMAIL
            normalizedHeader != null -> SenderChannelKind.SMS
            else -> SenderChannelKind.APP
        }
    }

    fun senderIdOf(title: String, channelKind: SenderChannelKind): String? {
        return when (channelKind) {
            SenderChannelKind.SMS -> normalizeHeader(title)
            SenderChannelKind.EMAIL -> title.trim().lowercase(Locale.US).ifEmpty { null }
            SenderChannelKind.APP -> null
        }
    }

    fun bankInText(text: String, skipPayeeSide: Boolean): String? {
        val upper: String = text.uppercase(Locale.US)
        return bankSignals
            .flatMap { signal -> signal.second.findAll(upper).map { match -> signal.first to match.range.first } }
            .filter { hit -> !skipPayeeSide || !payeeSide.containsMatchIn(upper.substring(0, hit.second)) }
            .minByOrNull { hit -> hit.second }
            ?.first
    }
}
