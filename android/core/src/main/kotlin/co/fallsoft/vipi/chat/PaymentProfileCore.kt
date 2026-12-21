package co.fallsoft.vipi.chat

import java.math.BigInteger
import java.util.Locale
import java.util.UUID

/**
 * Pure JVM models, anti-phishing handle validator, and local deep-link synthesizer for Vipi's
 * zero-knowledge E2EE `PeerPaymentProfile` (`payment_profile`) and 1:1 `payment_request` payloads.
 *
 * Exact cross-platform `payment_profile` wire schema (matches iOS byte-for-byte):
 * ```json
 * "payment_profile": {
 *   "version": 1,
 *   "revision": 1765670400000,
 *   "default_currency": "USD",
 *   "rails": [
 *     { "kind": "venmo", "handle": "maya-chen", "currency": "USD", "priority": 1 }
 *   ]
 * }
 * ```
 *
 * Clearing all handles emits a revision-bumped tombstone with `"rails": []`.
 */
enum class PaymentRailKind(
    val wire: String,
    val displayName: String,
    val isPiiCopyOnly: Boolean,
    val defaultCurrency: String,
    val placeholder: String,
) {
    VENMO(
        "venmo",
        "Venmo",
        isPiiCopyOnly = false,
        defaultCurrency = "USD",
        placeholder = "maya-chen",
    ),
    CASHAPP(
        "cashapp",
        "Cash App",
        isPiiCopyOnly = false,
        defaultCurrency = "USD",
        placeholder = "mayachen",
    ),
    PAYPAL(
        "paypal",
        "PayPal.me",
        isPiiCopyOnly = false,
        defaultCurrency = "USD",
        placeholder = "mayachen",
    ),
    REVOLUT(
        "revolut",
        "Revolut",
        isPiiCopyOnly = false,
        defaultCurrency = "EUR",
        placeholder = "mayac",
    ),
    MONZO(
        "monzo",
        "Monzo",
        isPiiCopyOnly = false,
        defaultCurrency = "GBP",
        placeholder = "mayachen",
    ),
    WISE("wise", "Wise", isPiiCopyOnly = false, defaultCurrency = "USD", placeholder = "mayachen"),
    UPI("upi", "UPI", isPiiCopyOnly = false, defaultCurrency = "INR", placeholder = "maya@okaxis"),
    PIX_EVP(
        "pix_evp",
        "Pix (EVP)",
        isPiiCopyOnly = true,
        defaultCurrency = "BRL",
        placeholder = "123e4567-e89b-12d3-a456-426614174000",
    ),
    ZELLE(
        "zelle",
        "Zelle",
        isPiiCopyOnly = true,
        defaultCurrency = "USD",
        placeholder = "maya@example.com or +14155551234",
    ),
    APPLE_CASH(
        "apple_cash",
        "Apple Cash",
        isPiiCopyOnly = true,
        defaultCurrency = "USD",
        placeholder = "+14155551234",
    ),
    SEPA_IBAN(
        "sepa_iban",
        "SEPA IBAN",
        isPiiCopyOnly = true,
        defaultCurrency = "EUR",
        placeholder = "DE89370400440532013000",
    );

    companion object {
        fun fromWire(raw: String?): PaymentRailKind? = entries.firstOrNull { it.wire == raw }
    }
}

enum class PaymentProfileScope(val wire: String) {
    OFF("off"),
    ON_SPLIT_ONLY("on_split_only"),
    TRUSTED_CONTACTS("trusted_contacts");

    companion object {
        fun fromWire(raw: String?): PaymentProfileScope? = entries.firstOrNull { it.wire == raw }
    }
}

data class PaymentRail(
    val kind: PaymentRailKind,
    val handle: String,
    val currency: String = kind.defaultCurrency,
    val priority: Int = 1,
)

data class PeerPaymentProfile(
    val version: Int = VERSION,
    val revision: Long,
    val defaultCurrency: String = "USD",
    val rails: List<PaymentRail>,
) {
    val isCleared: Boolean
        get() = rails.isEmpty()

    val fingerprint: String
        get() =
            if (rails.isEmpty()) "off|$defaultCurrency"
            else
                buildString {
                    append("on|").append(defaultCurrency)
                    rails
                        .sortedWith(
                            compareBy<PaymentRail>({ it.priority }, { it.kind.wire }, { it.handle })
                        )
                        .forEach { r ->
                            append('|')
                                .append(r.kind.wire)
                                .append(':')
                                .append(r.handle)
                                .append(':')
                                .append(r.currency)
                                .append(':')
                                .append(r.priority)
                        }
                }

    fun encodeJson(): String {
        val sb = StringBuilder(160)
        sb.append("{\"version\":").append(version)
        sb.append(",\"revision\":").append(revision)
        sb.append(",\"default_currency\":")
        CollabJsonValue.appendEscapedString(sb, defaultCurrency)
        sb.append(",\"rails\":[")
        rails.forEachIndexed { idx, rail ->
            if (idx > 0) sb.append(',')
            appendRailJson(sb, rail)
        }
        sb.append("]}")
        return sb.toString()
    }

    companion object {
        const val FIELD_NAME = "payment_profile"
        const val VERSION = 1
        const val MAX_RAILS = 12

        internal fun appendRailJson(sb: StringBuilder, rail: PaymentRail) {
            sb.append("{\"kind\":")
            CollabJsonValue.appendEscapedString(sb, rail.kind.wire)
            sb.append(",\"handle\":")
            CollabJsonValue.appendEscapedString(sb, rail.handle)
            sb.append(",\"currency\":")
            CollabJsonValue.appendEscapedString(sb, rail.currency)
            sb.append(",\"priority\":").append(rail.priority)
            sb.append('}')
        }

        internal fun parseRailsArray(arr: CollabJsonValue.Arr?): List<PaymentRail> {
            if (arr == null) return emptyList()
            val out = ArrayList<PaymentRail>()
            val seen = HashSet<Pair<PaymentRailKind, String>>()
            for (elem in arr.items) {
                if (out.size >= MAX_RAILS) break
                val obj = elem as? CollabJsonValue.Obj ?: continue
                val kind =
                    PaymentRailKind.fromWire(obj.entries["kind"]?.asStringOrNull()) ?: continue
                val rawHandle = obj.entries["handle"]?.asStringOrNull() ?: continue
                val cleanHandle =
                    PaymentHandleValidator.validateWireHandle(kind, rawHandle) ?: continue
                val currency =
                    PaymentHandleValidator.validateCurrency(
                        obj.entries["currency"]?.asStringOrNull()
                    ) ?: kind.defaultCurrency
                val rawPriority = obj.entries["priority"]?.asLongOrNull()
                val priority =
                    if (rawPriority != null) {
                        if (rawPriority !in 1L..100L) continue
                        rawPriority.toInt()
                    } else {
                        (out.size + 1).coerceIn(1, 100)
                    }
                if (seen.add(kind to cleanHandle)) {
                    out.add(PaymentRail(kind, cleanHandle, currency, priority))
                }
            }
            return out.sortedWith(compareBy<PaymentRail>({ it.priority }, { it.kind.wire }))
        }

        /** Fault-tolerant pure-JVM parser for `payment_profile` wire JSON. */
        fun parseJson(json: String): PeerPaymentProfile? {
            val root = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val e = root.entries
            if (e["version"]?.asLongOrNull() != VERSION.toLong()) return null
            val revision = e["revision"]?.asLongOrNull()?.takeIf { it > 0L } ?: return null
            val defaultCurrency =
                PaymentHandleValidator.validateCurrency(e["default_currency"]?.asStringOrNull())
                    ?: return null
            val rawRails = e["rails"] as? CollabJsonValue.Arr ?: return null
            val validatedRails = parseRailsArray(rawRails)
            // If sender included non-empty rails and ALL failed strict validation, treat as
            // invalid.
            if (rawRails.items.isNotEmpty() && validatedRails.isEmpty()) return null
            return PeerPaymentProfile(
                version = VERSION,
                revision = revision,
                defaultCurrency = defaultCurrency,
                rails = validatedRails,
            )
        }
    }
}

/**
 * Strict anti-phishing handle validator.
 *
 * Security invariants:
 * - NEVER accepts raw URLs (`http://`, `https://`, `://`, path slashes, `?`, `#`, `..`).
 * - Rejects ALL whitespace, ISO control chars, bidi/zero-width overrides, and non-ASCII Unicode
 *   confusables (Cyrillic/Greek/fullwidth lookalikes).
 * - Enforces per-rail allowlist regexes plus ISO 13616 MOD-97-10 checksum for SEPA IBAN.
 */
object PaymentHandleValidator {
    private const val MAX_HANDLE_LEN = 128
    private val CURRENCY_RE = Regex("^[A-Z]{3}$")
    private val VENMO_RE = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,62}[A-Za-z0-9]$")
    private val CASHAPP_RE = Regex("^[A-Za-z][A-Za-z0-9_]{0,62}[A-Za-z0-9]$")
    private val PAYPAL_RE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$")
    private val REVOLUT_RE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$")
    private val MONZO_RE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$")
    private val WISE_RE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$")
    private val UPI_RE = Regex("^[a-z0-9][a-z0-9._-]{1,63}@[a-z0-9]{2,32}$")
    private val PIX_EVP_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    private val EMAIL_RE = Regex("^[A-Za-z0-9._+-]{1,64}@[A-Za-z0-9.-]{1,128}\\.[A-Za-z]{2,24}$")
    private val E164_PHONE_RE = Regex("^\\+[1-9][0-9]{7,14}$")
    private val NANP_PHONE_RE = Regex("^[2-9][0-9]{9}$")
    private val IBAN_RE = Regex("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$")

    private val FORBIDDEN_SUBSTRINGS =
        listOf(
            "://",
            "http:",
            "https:",
            "javascript:",
            "data:",
            "tel:",
            "mailto:",
            "venmo:",
            "upi:",
            "..",
            "?",
            "#",
            "/",
            "\\",
            ";",
            "<",
            ">",
            "\"",
            "'",
            "`",
            "&",
            "=",
        )

    fun validateCurrency(raw: String?): String? {
        val clean = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
        return clean.takeIf { CURRENCY_RE.matches(it) }
    }

    /**
     * Normalizes user-entered input (e.g., strips a single leading `@` for Venmo or `$` for Cash
     * App, collapses spaces in a typed IBAN) and validates strictly against allowlists.
     */
    fun normalizeAndValidateUserInput(kind: PaymentRailKind, rawInput: String?): String? {
        if (rawInput == null) return null
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_HANDLE_LEN) return null
        if (
            containsUnsafeCharactersOrUrl(
                trimmed,
                allowSpacesForIban = kind == PaymentRailKind.SEPA_IBAN,
            )
        ) {
            return null
        }
        val normalized =
            when (kind) {
                PaymentRailKind.VENMO,
                PaymentRailKind.PAYPAL,
                PaymentRailKind.REVOLUT,
                PaymentRailKind.MONZO,
                PaymentRailKind.WISE -> trimmed.removePrefix("@")
                PaymentRailKind.CASHAPP -> trimmed.removePrefix("$")
                PaymentRailKind.UPI,
                PaymentRailKind.PIX_EVP -> trimmed.lowercase(Locale.ROOT)
                PaymentRailKind.SEPA_IBAN -> trimmed.filter { it != ' ' }.uppercase(Locale.ROOT)
                PaymentRailKind.ZELLE,
                PaymentRailKind.APPLE_CASH ->
                    if ('@' in trimmed) trimmed.lowercase(Locale.ROOT)
                    else trimmed.filter { it != '-' }
            }
        return validateWireHandle(kind, normalized)
    }

    /**
     * Strictly validates a canonical wire handle (zero whitespace, zero URLs, zero confusables).
     */
    fun validateWireHandle(kind: PaymentRailKind, rawWire: String?): String? {
        if (rawWire.isNullOrEmpty() || rawWire.length > MAX_HANDLE_LEN) return null
        if (containsUnsafeCharactersOrUrl(rawWire, allowSpacesForIban = false)) return null
        val valid =
            when (kind) {
                PaymentRailKind.VENMO -> VENMO_RE.matches(rawWire)
                PaymentRailKind.CASHAPP -> CASHAPP_RE.matches(rawWire)
                PaymentRailKind.PAYPAL -> PAYPAL_RE.matches(rawWire)
                PaymentRailKind.REVOLUT -> REVOLUT_RE.matches(rawWire)
                PaymentRailKind.MONZO -> MONZO_RE.matches(rawWire)
                PaymentRailKind.WISE -> WISE_RE.matches(rawWire)
                PaymentRailKind.UPI -> UPI_RE.matches(rawWire) && rawWire.count { it == '@' } == 1
                PaymentRailKind.PIX_EVP -> PIX_EVP_RE.matches(rawWire)
                PaymentRailKind.ZELLE ->
                    (EMAIL_RE.matches(rawWire) && rawWire.count { it == '@' } == 1) ||
                        E164_PHONE_RE.matches(rawWire) ||
                        NANP_PHONE_RE.matches(rawWire)
                PaymentRailKind.APPLE_CASH ->
                    E164_PHONE_RE.matches(rawWire) ||
                        NANP_PHONE_RE.matches(rawWire) ||
                        (EMAIL_RE.matches(rawWire) && rawWire.count { it == '@' } == 1)
                PaymentRailKind.SEPA_IBAN ->
                    IBAN_RE.matches(rawWire) && isValidIbanChecksum(rawWire)
            }
        return if (valid) rawWire else null
    }

    private fun containsUnsafeCharactersOrUrl(
        value: String,
        allowSpacesForIban: Boolean,
    ): Boolean {
        for (ch in value) {
            val code = ch.code
            // Strictly ASCII printable (0x21..0x7E) blocks all Unicode confusables, bidi controls,
            // zero-width chars, newlines, tabs, and non-ASCII lookalikes.
            if (code == 0x20 && allowSpacesForIban) continue
            if (code < 0x21 || code > 0x7E) return true
        }
        val lower = value.lowercase(Locale.ROOT)
        for (bad in FORBIDDEN_SUBSTRINGS) {
            if (bad in lower) return true
        }
        return false
    }

    internal fun isValidIbanChecksum(iban: String): Boolean {
        if (!IBAN_RE.matches(iban)) return false
        val rearranged = iban.substring(4) + iban.substring(0, 4)
        val numeric = StringBuilder(rearranged.length * 2)
        for (ch in rearranged) {
            when (ch) {
                in '0'..'9' -> numeric.append(ch)
                in 'A'..'Z' -> numeric.append(ch.code - 'A'.code + 10)
                else -> return false
            }
        }
        return BigInteger(numeric.toString()).mod(BigInteger.valueOf(97L)) == BigInteger.ONE
    }
}

/** Locally synthesized payment action produced ONLY from strictly validated handles. */
data class PaymentActionSpec(
    val rail: PaymentRail,
    val deepLinkUrl: String?,
    val fallbackWebUrl: String?,
    val isCopyOnly: Boolean,
    val copyText: String,
    val instructionText: String,
)

/**
 * Pure JVM deep-link builder that NEVER accepts wire URLs and synthesizes safe, validated payment
 * deep links or copy-only instructions locally.
 */
object PaymentDeepLinkBuilder {
    val ZERO_DECIMAL_CURRENCIES: Set<String> = setOf("JPY", "KRW", "VND", "CLP", "ISK")
    val THREE_DECIMAL_CURRENCIES: Set<String> =
        setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")
    val SUPPORTED_CURRENCIES: List<String> =
        listOf(
            "USD",
            "EUR",
            "GBP",
            "JPY",
            "INR",
            "BRL",
            "CHF",
            "CAD",
            "AUD",
            "KRW",
            "ILS",
            "SAR",
            "VND",
            "CLP",
            "ISK",
            "BHD",
            "IQD",
            "JOD",
            "KWD",
            "LYD",
            "OMR",
            "TND",
        )
    private val THOUSANDS_COMMA_RE = Regex("""^[0-9]{1,3}(?:,[0-9]{3})+$""")
    private val THOUSANDS_DOT_RE = Regex("""^[0-9]{1,3}(?:\.[0-9]{3})+$""")
    private val CASHAPP_CURRENCIES = setOf("USD", "GBP")
    private val PAYPAL_SUPPORTED_CURRENCIES =
        setOf(
            "USD",
            "EUR",
            "GBP",
            "CAD",
            "AUD",
            "JPY",
            "CHF",
            "BRL",
            "INR",
            "MXN",
            "SEK",
            "NOK",
            "DKK",
            "PLN",
            "CZK",
            "HUF",
            "ILS",
            "NZD",
            "SGD",
            "HKD",
            "TWD",
            "THB",
            "PHP",
            "MYR",
        )

    fun isCurrencyCompatible(rail: PaymentRail, currency: String): Boolean {
        val upper = PaymentHandleValidator.validateCurrency(currency) ?: return false
        return when (rail.kind) {
            PaymentRailKind.VENMO -> upper == "USD"
            PaymentRailKind.UPI -> upper == "INR"
            PaymentRailKind.MONZO -> upper == "GBP"
            PaymentRailKind.PIX_EVP -> upper == "BRL"
            PaymentRailKind.CASHAPP ->
                upper in CASHAPP_CURRENCIES &&
                    (rail.currency.isBlank() || rail.currency.equals(upper, ignoreCase = true))
            PaymentRailKind.PAYPAL ->
                upper in PAYPAL_SUPPORTED_CURRENCIES ||
                    rail.currency.equals(upper, ignoreCase = true)
            PaymentRailKind.ZELLE,
            PaymentRailKind.APPLE_CASH -> upper == "USD"
            PaymentRailKind.SEPA_IBAN -> upper == "EUR"
            PaymentRailKind.REVOLUT,
            PaymentRailKind.WISE -> true
        }
    }

    fun minorUnitDigits(currency: String): Int {
        val code = currency.uppercase(Locale.ROOT)
        return when (code) {
            in ZERO_DECIMAL_CURRENCIES -> 0
            in THREE_DECIMAL_CURRENCIES -> 3
            else -> 2
        }
    }

    fun formatDecimalAmount(amountMinor: Long, currency: String): String {
        val safeMinor = amountMinor.coerceAtLeast(0L)
        return when (minorUnitDigits(currency)) {
            0 -> safeMinor.toString()
            3 -> {
                val major = safeMinor / 1_000L
                val minor = safeMinor % 1_000L
                "$major.${minor.toString().padStart(3, '0')}"
            }
            else -> {
                val major = safeMinor / 100L
                val minor = safeMinor % 100L
                "$major.${minor.toString().padStart(2, '0')}"
            }
        }
    }

    fun formatDisplayAmount(amountMinor: Long, currency: String): String {
        val code = currency.uppercase(Locale.ROOT)
        val decimal = formatDecimalAmount(amountMinor, code)
        return when (code) {
            "USD" -> "$$decimal"
            "EUR" -> "€$decimal"
            "GBP" -> "£$decimal"
            "JPY" -> "¥$decimal"
            "INR" -> "₹$decimal"
            "BRL" -> "R$$decimal"
            "KRW" -> "₩$decimal"
            "CHF" -> "CHF $decimal"
            "CAD" -> "CA$$decimal"
            "AUD" -> "A$$decimal"
            else -> "$decimal $code"
        }
    }

    private fun allowedTokensForCurrency(code: String): List<String> =
        when (code) {
            "USD" -> listOf("$")
            "CAD" -> listOf("CA$", "$")
            "AUD" -> listOf("A$", "$")
            "EUR" -> listOf("€")
            "GBP" -> listOf("£")
            "JPY" -> listOf("¥", "￥")
            "INR" -> listOf("₹")
            "BRL" -> listOf("R$")
            "KRW" -> listOf("₩")
            "CHF" -> listOf("CHF")
            "ILS" -> listOf("₪")
            "KWD" -> listOf("د.ك")
            else -> emptyList()
        }

    /**
     * Parses a manual user-entered amount string into minor units using exact overflow-checked
     * integer arithmetic. Rejects foreign currency symbols, zero/negative values, scientific
     * notation, non-zero fractional input for zero-decimal currencies, `>3` fractional digits for
     * 3-decimal currencies, and values exceeding [PaymentRequestPayload.MAX_AMOUNT_MINOR].
     */
    fun parseUserAmountToMinor(raw: String, currency: String): Long? {
        var cleaned = raw.trim().replace(" ", "").replace("\u00A0", "").replace("\t", "")
        if (cleaned.isEmpty()) return null
        val code = currency.uppercase(Locale.ROOT)
        for (token in allowedTokensForCurrency(code)) {
            if (cleaned.startsWith(token)) {
                cleaned = cleaned.removePrefix(token)
                break
            } else if (cleaned.endsWith(token)) {
                cleaned = cleaned.removeSuffix(token)
                break
            }
        }
        if (cleaned.startsWith(code)) {
            cleaned = cleaned.removePrefix(code)
        } else if (cleaned.endsWith(code)) {
            cleaned = cleaned.removeSuffix(code)
        }
        if (cleaned.isEmpty()) return null
        return parseDecimalToMinor(
            raw = cleaned,
            currency = code,
            allowRounding = false,
            allowZero = false,
        )
    }

    /**
     * Exact overflow-checked decimal parser shared by manual entry and OCR receipt parsing. Rejects
     * signs, scientific notation (`5e18`), invalid grouping, values outside signed `Long`, and
     * values exceeding [PaymentRequestPayload.MAX_AMOUNT_MINOR].
     */
    internal fun parseDecimalToMinor(
        raw: String,
        currency: String,
        allowRounding: Boolean,
        allowZero: Boolean,
    ): Long? {
        val exponent = minorUnitDigits(currency)
        val (intDigits, fracDigits) =
            splitDecimalDigits(raw, exponent = exponent, allowRounding = allowRounding)
                ?: return null
        val maxAmount = PaymentRequestPayload.MAX_AMOUNT_MINOR

        var total = 0L
        for (ch in intDigits) {
            if (ch !in '0'..'9') return null
            val digit = (ch - '0').toLong()
            if (total > (maxAmount - digit) / 10L) return null
            total = total * 10L + digit
        }
        repeat(exponent) {
            if (total > maxAmount / 10L) return null
            total *= 10L
        }

        for (ch in fracDigits) {
            if (ch !in '0'..'9') return null
        }
        var fracMinor = 0L
        var scalePlace = 0
        val copyLen = minOf(fracDigits.length, exponent)
        for (idx in 0 until copyLen) {
            fracMinor = fracMinor * 10L + (fracDigits[idx] - '0').toLong()
            scalePlace++
        }
        while (scalePlace < exponent) {
            fracMinor *= 10L
            scalePlace++
        }

        if (fracDigits.length > exponent) {
            if (allowRounding) {
                if (fracDigits[exponent] >= '5') {
                    if (fracMinor == Long.MAX_VALUE) return null
                    fracMinor += 1L
                }
            } else {
                // Manual input on zero-decimal currencies permits exact zero tails ("1200.00").
                if (exponent != 0 || !fracDigits.all { it == '0' }) return null
            }
        }

        if (total > maxAmount - fracMinor) return null
        val result = total + fracMinor
        val minAllowed = if (allowZero) 0L else 1L
        return result.takeIf { it in minAllowed..maxAmount }
    }

    private fun matchesThousandsGroup(raw: String, separator: Char): Boolean =
        if (separator == '.') THOUSANDS_DOT_RE.matches(raw) else THOUSANDS_COMMA_RE.matches(raw)

    private fun splitDecimalDigits(
        raw: String,
        exponent: Int,
        allowRounding: Boolean,
    ): Pair<String, String>? {
        if (
            raw.isEmpty() ||
                raw.first() !in '0'..'9' ||
                raw.last() !in '0'..'9' ||
                !raw.all { it in '0'..'9' || it == '.' || it == ',' }
        ) {
            return null
        }
        val lastDot = raw.lastIndexOf('.')
        val lastComma = raw.lastIndexOf(',')
        return when {
            lastDot >= 0 && lastComma >= 0 -> splitMixedSeparators(raw, lastDot, lastComma)
            lastComma >= 0 -> splitCommaOnly(raw, lastComma)
            lastDot >= 0 -> splitDotOnly(raw, lastDot, exponent, allowRounding)
            else -> raw to ""
        }
    }

    private fun splitMixedSeparators(
        raw: String,
        lastDot: Int,
        lastComma: Int,
    ): Pair<String, String>? {
        val decIdx = maxOf(lastDot, lastComma)
        val decChar = raw[decIdx]
        val groupChar = if (decChar == '.') ',' else '.'
        val intRaw = raw.substring(0, decIdx)
        if (decChar in intRaw) return null
        if (groupChar in intRaw && !matchesThousandsGroup(intRaw, groupChar)) return null
        val intDigits = intRaw.filter { it != groupChar }
        val fracDigits = raw.substring(decIdx + 1)
        return if (intDigits.isNotEmpty() && fracDigits.isNotEmpty()) intDigits to fracDigits
        else null
    }

    private fun splitCommaOnly(raw: String, lastComma: Int): Pair<String, String>? {
        if (matchesThousandsGroup(raw, ',')) {
            return raw.replace(",", "") to ""
        }
        if (raw.count { it == ',' } != 1) return null
        return raw.substring(0, lastComma) to raw.substring(lastComma + 1)
    }

    private fun splitDotOnly(
        raw: String,
        lastDot: Int,
        exponent: Int,
        allowRounding: Boolean,
    ): Pair<String, String>? {
        if (raw.count { it == '.' } > 1) {
            return if (matchesThousandsGroup(raw, '.')) raw.replace(".", "") to "" else null
        }
        val tailLen = raw.length - lastDot - 1
        val dotIsThousands =
            allowRounding &&
                (exponent == 0 || (exponent == 2 && tailLen == 3)) &&
                matchesThousandsGroup(raw, '.')
        return if (dotIsThousands) {
            raw.replace(".", "") to ""
        } else {
            raw.substring(0, lastDot) to raw.substring(lastDot + 1)
        }
    }

    fun build(
        rail: PaymentRail,
        amountMinor: Long,
        currency: String,
        memo: String = "",
    ): PaymentActionSpec? {
        if (amountMinor !in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR) return null
        val cleanHandle =
            PaymentHandleValidator.validateWireHandle(rail.kind, rail.handle) ?: return null
        val cleanCurrency = PaymentHandleValidator.validateCurrency(currency) ?: rail.currency
        val amtStr = formatDecimalAmount(amountMinor, cleanCurrency)
        val displayAmt = formatDisplayAmount(amountMinor, cleanCurrency)
        val cleanMemo = sanitizeMemo(memo)
        val encodedHandle = percentEncode(cleanHandle)
        val encodedMemo = percentEncode(cleanMemo)
        val railCurrency =
            PaymentHandleValidator.validateCurrency(rail.currency) ?: rail.kind.defaultCurrency
        val validatedRail = rail.copy(handle = cleanHandle, currency = railCurrency)
        val currencyCompatible = isCurrencyCompatible(validatedRail, cleanCurrency)

        if (rail.kind.isPiiCopyOnly) {
            val formattedHandle =
                if (rail.kind == PaymentRailKind.SEPA_IBAN) cleanHandle.chunked(4).joinToString(" ")
                else cleanHandle
            val noteSuffix = if (cleanMemo.isNotEmpty()) " · Memo: $cleanMemo" else ""
            val instruction =
                if (currencyCompatible) {
                    "Send $displayAmt to $formattedHandle via ${rail.kind.displayName}$noteSuffix"
                } else {
                    "Currency mismatch ($cleanCurrency vs ${rail.kind.displayName}) — copy $formattedHandle and confirm currency before sending$noteSuffix"
                }
            return PaymentActionSpec(
                rail = validatedRail,
                deepLinkUrl = null,
                fallbackWebUrl = null,
                isCopyOnly = true,
                copyText = cleanHandle,
                instructionText = instruction,
            )
        }

        val (prefilledDeepLink, fallback) =
            when (rail.kind) {
                PaymentRailKind.VENMO ->
                    "venmo://paycharge?txn=pay&recipients=$encodedHandle&amount=$amtStr&note=$encodedMemo" to
                        "https://venmo.com/u/$encodedHandle"
                PaymentRailKind.CASHAPP ->
                    "https://cash.app/\$$encodedHandle/$amtStr" to
                        "https://cash.app/\$$encodedHandle"
                PaymentRailKind.PAYPAL ->
                    "https://paypal.me/$encodedHandle/$amtStr$cleanCurrency" to
                        "https://paypal.me/$encodedHandle"
                PaymentRailKind.UPI ->
                    "upi://pay?pa=$cleanHandle&am=$amtStr&cu=INR&tn=$encodedMemo" to null
                PaymentRailKind.REVOLUT ->
                    "https://revolut.me/$encodedHandle" to "https://revolut.me/$encodedHandle"
                PaymentRailKind.MONZO ->
                    "https://monzo.me/$encodedHandle/$amtStr" to "https://monzo.me/$encodedHandle"
                PaymentRailKind.WISE ->
                    "https://wise.com/pay/me/$encodedHandle" to
                        "https://wise.com/pay/me/$encodedHandle"
                PaymentRailKind.PIX_EVP,
                PaymentRailKind.ZELLE,
                PaymentRailKind.APPLE_CASH,
                PaymentRailKind.SEPA_IBAN -> null to null
            }

        val noteSuffix = if (cleanMemo.isNotEmpty()) " · $cleanMemo" else ""
        if (!currencyCompatible) {
            return PaymentActionSpec(
                rail = validatedRail,
                deepLinkUrl = null,
                fallbackWebUrl = fallback,
                isCopyOnly = true,
                copyText = cleanHandle,
                instructionText =
                    "Currency mismatch ($cleanCurrency vs ${rail.kind.displayName}) — copy $cleanHandle and confirm currency before paying$noteSuffix",
            )
        }
        return PaymentActionSpec(
            rail = validatedRail,
            deepLinkUrl = prefilledDeepLink,
            fallbackWebUrl = fallback,
            isCopyOnly = false,
            copyText = cleanHandle,
            instructionText =
                "Pay $displayAmt via ${rail.kind.displayName} ($cleanHandle)$noteSuffix",
        )
    }

    /**
     * Intersects creditor's rails with debtor's own rails, promoting currency-compatible shared
     * rails first, then currency-compatible linkable rails, then remaining creditor rails.
     */
    fun rankRailsForDebtor(
        creditorRails: List<PaymentRail>,
        debtorRails: List<PaymentRail>,
        splitCurrency: String,
    ): List<PaymentRail> {
        val debtorKinds = debtorRails.map { it.kind }.toSet()
        val upperCurrency = splitCurrency.uppercase(Locale.ROOT)
        return creditorRails
            .filter { PaymentHandleValidator.validateWireHandle(it.kind, it.handle) != null }
            .sortedWith(
                compareBy<PaymentRail>(
                    { if (isCurrencyCompatible(it, upperCurrency)) 0 else 1 },
                    { if (it.kind in debtorKinds) 0 else 1 },
                    { if (it.currency.equals(upperCurrency, ignoreCase = true)) 0 else 1 },
                    { if (!it.kind.isPiiCopyOnly) 0 else 1 },
                    { it.priority },
                    { it.kind.wire },
                )
            )
    }

    private fun sanitizeMemo(raw: String): String =
        raw.replace('\n', ' ').replace('\r', ' ').filterNot { it.isISOControl() }.trim().take(80)

    internal fun percentEncode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val unreserved =
                (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code ||
                    c == '_'.code ||
                    c == '.'.code ||
                    c == '~'.code
            if (unreserved) {
                out.append(c.toChar())
            } else {
                out.append('%')
                out.append(HEX[c ushr 4])
                out.append(HEX[c and 0x0F])
            }
        }
        return out.toString()
    }

    private const val HEX = "0123456789ABCDEF"
}

/**
 * Auto-dispatched 1:1 E2EE Payment Request DM card wire payload (`payment_request` inside 1:1
 * `ChatPayload`). Never carries raw URLs; only validated creditor rails.
 */
data class PaymentRequestPayload(
    val version: Int = VERSION,
    val splitId: String,
    val groupId: String? = null,
    val title: String,
    val amountMinor: Long,
    val currency: String,
    val memo: String,
    val creditorId: String,
    val creditorRails: List<PaymentRail>,
) {
    fun plainTextFallback(): String {
        val formatted = PaymentDeepLinkBuilder.formatDisplayAmount(amountMinor, currency)
        val cleanTitle = title.ifBlank { "Tab split" }
        return "Split request: $cleanTitle — $formatted"
    }

    fun encodeJson(): String {
        val sb = StringBuilder(256)
        sb.append("{\"version\":").append(version)
        sb.append(",\"split_id\":")
        CollabJsonValue.appendEscapedString(sb, splitId)
        sb.append(",\"group_id\":")
        if (groupId == null) sb.append("null") else CollabJsonValue.appendEscapedString(sb, groupId)
        sb.append(",\"title\":")
        CollabJsonValue.appendEscapedString(sb, title)
        sb.append(",\"amount_minor\":").append(amountMinor)
        sb.append(",\"currency\":")
        CollabJsonValue.appendEscapedString(sb, currency)
        sb.append(",\"memo\":")
        CollabJsonValue.appendEscapedString(sb, memo)
        sb.append(",\"creditor_id\":")
        CollabJsonValue.appendEscapedString(sb, creditorId)
        sb.append(",\"creditor_rails\":[")
        val safeRails = creditorRails.filter {
            PaymentHandleValidator.validateWireHandle(it.kind, it.handle) != null
        }
        safeRails.forEachIndexed { idx, rail ->
            if (idx > 0) sb.append(',')
            PeerPaymentProfile.appendRailJson(sb, rail)
        }
        sb.append("]}")
        return sb.toString()
    }

    companion object {
        const val FIELD_NAME = "payment_request"
        const val VERSION = 1
        const val MAX_AMOUNT_MINOR = 1_000_000_000L
        const val MAX_TEXT_LENGTH = 120

        fun parseJson(json: String): PaymentRequestPayload? {
            val root = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val e = root.entries
            if (e["version"]?.asLongOrNull() != VERSION.toLong()) return null
            val splitId =
                e["split_id"]?.asStringOrNull()?.trim()?.let {
                    runCatching { UUID.fromString(it).toString() }.getOrNull()
                } ?: return null
            val groupId =
                when (val g = e["group_id"]) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str ->
                        runCatching { UUID.fromString(g.value.trim()).toString() }.getOrNull()
                            ?: return null
                    else -> return null
                }
            val rawTitle = e["title"]?.asStringOrNull() ?: return null
            val title =
                CollabWireObject.takeGraphemes(
                    CollabWireObject.sanitizeTitle(rawTitle),
                    MAX_TEXT_LENGTH,
                )
            if (title.isBlank()) return null
            val amountMinor =
                e["amount_minor"]?.asLongOrNull()?.takeIf { it in 1L..MAX_AMOUNT_MINOR }
                    ?: return null
            val currency =
                PaymentHandleValidator.validateCurrency(e["currency"]?.asStringOrNull())
                    ?: return null
            val rawMemo =
                when (val m = e["memo"]) {
                    null,
                    CollabJsonValue.Null -> title
                    is CollabJsonValue.Str -> m.value
                    else -> return null
                }
            val memo =
                CollabWireObject.takeGraphemes(
                    CollabWireObject.sanitizeTitle(rawMemo),
                    MAX_TEXT_LENGTH,
                )
            val creditorId =
                e["creditor_id"]?.asStringOrNull()?.trim()?.let {
                    runCatching { UUID.fromString(it).toString() }.getOrNull()
                } ?: return null
            val rails =
                PeerPaymentProfile.parseRailsArray(e["creditor_rails"] as? CollabJsonValue.Arr)
            return PaymentRequestPayload(
                version = VERSION,
                splitId = splitId,
                groupId = groupId,
                title = title,
                amountMinor = amountMinor,
                currency = currency,
                memo = memo,
                creditorId = creditorId,
                creditorRails = rails,
            )
        }
    }
}
