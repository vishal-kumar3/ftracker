package com.ftracker.mobile.core.transactions

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

data class CaptureFacts(
    val merchantRaw: String?,
    val payerName: String?,
    val payeeVpa: String?,
    val payeeAccountMask: String?,
    val payeeIfsc: String?,
    val payerVpa: String?,
    val payerAccountMask: String?,
    val payerIfsc: String?,
    val referenceKind: String?,
    val utr: String?,
    val rrn: String?,
    val orderId: String?,
    val gatewayDescriptor: String?,
    val fieldSourceJson: String?
)

object CaptureFactsExtractor {
    const val SOURCE_PATTERN: String = "PATTERN"
    const val SOURCE_STORED: String = "STORED"
    const val SOURCE_TEXT: String = "TEXT"
    private val vpaPattern: Regex =
        Regex("""\b([A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]+)(?![A-Za-z0-9]|\.[A-Za-z])""")
    private val accountMaskPattern: Regex =
        Regex("""(?:a/c|acct|account)\s*(?:no\.?)?\s*[:\-]?\s*([Xx*•]+\d{3,4})""", RegexOption.IGNORE_CASE)
    private val ifscPattern: Regex = Regex("""\b[A-Z]{4}0[A-Z0-9]{6}\b""")
    private val utrPattern: Regex =
        Regex("""\bUTR\b(?:\s+No\.?)?(?:\s*[:#-]\s*|\s+)([A-Z0-9]{6,})\b""", RegexOption.IGNORE_CASE)
    private val rrnPattern: Regex =
        Regex("""\bRRN\b(?:\s+No\.?)?(?:\s*[:#-]\s*|\s+)([A-Z0-9]{6,})\b""", RegexOption.IGNORE_CASE)
    private val orderIdPattern: Regex =
        Regex("""\bOrder\s*(?:ID|No\.?|#)(?:\s*[:#-]\s*|\s+)([A-Z0-9-]{4,})\b""", RegexOption.IGNORE_CASE)
    private val gatewayPattern: Regex =
        Regex("""\b(?:RSP|RZP|RAZ|RAZORPAY|PYU|PAYU|PAYTM|PTM|CCA|CCAV|BD|BDSK|EBS|CF|CASHFREE|JP|JUSPAY)\s*\*[A-Za-z0-9][A-Za-z0-9_-]*""", RegexOption.IGNORE_CASE)

    fun extract(
        text: String,
        type: TransactionType,
        reference: String?,
        ownDigits: String?,
        merchantRaw: String?,
        merchantSource: String
    ): CaptureFacts {
        val isCredit: Boolean = type == TransactionType.CREDIT
        val vpaValue: String? = vpaPattern.find(text)?.groupValues?.get(1)
        val maskValue: String? = accountMaskPattern.findAll(text)
            .map { match -> match.groupValues[1].uppercase(Locale.US) }
            .firstOrNull { mask ->
                val digits: String = mask.filter(Char::isDigit)
                ownDigits != null &&
                    digits.isNotEmpty() &&
                    !digits.endsWith(ownDigits) &&
                    !ownDigits.endsWith(digits)
            }
        val ifscValue: String? = ifscPattern.find(text)?.value
        val utrValue: String? = labelledValue(utrPattern, text)
        val rrnValue: String? = labelledValue(rrnPattern, text)
        val orderValue: String? = labelledValue(orderIdPattern, text)
        val sources: MutableMap<String, String> = mutableMapOf()
        val payeeVpa: String? = vpaValue.takeUnless { isCredit }
        val payerVpa: String? = vpaValue.takeIf { isCredit }
        val payeeAccountMask: String? = maskValue.takeUnless { isCredit }
        val payerAccountMask: String? = maskValue.takeIf { isCredit }
        val payeeIfsc: String? = ifscValue.takeUnless { isCredit }
        val payerIfsc: String? = ifscValue.takeIf { isCredit }
        val referenceKind: String? = referenceKindOf(text, reference)
        val gatewayDescriptor: String? = gatewayPattern.find(text)?.value
        if (payeeVpa != null) sources["payeeVpa"] = "TEXT"
        if (payerVpa != null) sources["payerVpa"] = "TEXT"
        if (payeeAccountMask != null) sources["payeeAccountMask"] = "TEXT"
        if (payerAccountMask != null) sources["payerAccountMask"] = "TEXT"
        if (payeeIfsc != null) sources["payeeIfsc"] = "TEXT"
        if (payerIfsc != null) sources["payerIfsc"] = "TEXT"
        if (utrValue != null) sources["utr"] = "TEXT"
        if (rrnValue != null) sources["rrn"] = "TEXT"
        if (orderValue != null) sources["orderId"] = "TEXT"
        if (gatewayDescriptor != null) sources["gatewayDescriptor"] = "TEXT"
        if (referenceKind != null) sources["referenceKind"] = "TEXT"
        if (merchantRaw != null) sources["merchantRaw"] = merchantSource
        return CaptureFacts(
            merchantRaw = merchantRaw,
            payerName = null,
            payeeVpa = payeeVpa,
            payeeAccountMask = payeeAccountMask,
            payeeIfsc = payeeIfsc,
            payerVpa = payerVpa,
            payerAccountMask = payerAccountMask,
            payerIfsc = payerIfsc,
            referenceKind = referenceKind,
            utr = utrValue,
            rrn = rrnValue,
            orderId = orderValue,
            gatewayDescriptor = gatewayDescriptor,
            fieldSourceJson = sources.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
        )
    }

    private fun labelledValue(pattern: Regex, text: String): String? {
        return pattern.find(text)?.groupValues?.get(1)?.takeIf { value -> value.any(Char::isDigit) }
    }

    private fun referenceKindOf(text: String, reference: String?): String? {
        if (reference == null) {
            return null
        }
        val index: Int = text.indexOf(reference)
        val before: String = text.substring(maxOf(0, index - 14), maxOf(0, index))
            .uppercase(Locale.US)
        return when {
            "UTR" in before -> "UTR"
            "RRN" in before -> "RRN"
            "IMPS" in before -> "IMPS"
            "UPI" in before -> "UPI"
            else -> "REF"
        }
    }
}
