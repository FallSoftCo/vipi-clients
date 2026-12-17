package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.OcrLineInput
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure JVM spatial receipt OCR layout parser and exact penny-balanced tab-split calculator.
 *
 * Consumes Wave 5B-2 [OcrLineInput] boxes (`0..1000` normalized coordinates), clusters horizontal
 * rows via `|y_mid_a - y_mid_b| <= 0.55 * median_line_height`, parses multi-currency prices (`$`,
 * `€`, `£`, `¥`, `₹`, `R$`, `₩`, `CHF`, European commas `14,50`), separates
 * `SUBTOTAL`/`TAX`/`TIP`/`SERVICE`/`IVA`/`TVA`/`PROPINA`/`TOTAL` rows, and computes penny-exact
 * proportional shares across Equal, Custom/Shares, and Itemized Receipt split modes.
 */
enum class ReceiptRowKind {
    ITEM,
    SUBTOTAL,
    TAX,
    TIP,
    SERVICE,
    TOTAL,
}

data class ParsedReceiptLineItem(
    val id: String,
    val label: String,
    val amountMinor: Long,
    val currency: String,
    val kind: ReceiptRowKind = ReceiptRowKind.ITEM,
)

data class ParsedReceipt(
    val currency: String,
    val items: List<ParsedReceiptLineItem>,
    val subtotalMinor: Long?,
    val taxMinor: Long,
    val tipMinor: Long,
    val serviceMinor: Long,
    val totalMinor: Long?,
    val hasAnchorKeyword: Boolean,
) {
    /**
     * Matches the quiet receipt-pill trigger: `>= 2` receipt prices + total/tax/subtotal anchor.
     */
    val isLikelyReceipt: Boolean
        get() {
            val priceRowCount =
                items.size +
                    (if (subtotalMinor != null) 1 else 0) +
                    (if (taxMinor > 0L) 1 else 0) +
                    (if (tipMinor > 0L) 1 else 0) +
                    (if (serviceMinor > 0L) 1 else 0) +
                    (if (totalMinor != null) 1 else 0)
            return hasAnchorKeyword &&
                priceRowCount >= 2 &&
                (items.isNotEmpty() || (totalMinor ?: 0L) > 0L)
        }

    val computedTotalMinor: Long
        get() {
            val fromItems = items.sumOf { it.amountMinor } + taxMinor + tipMinor + serviceMinor
            return when {
                items.isNotEmpty() -> fromItems
                totalMinor != null && totalMinor > 0L -> totalMinor
                subtotalMinor != null -> subtotalMinor + taxMinor + tipMinor + serviceMinor
                else -> 0L
            }
        }
}

object ReceiptLayoutParser {
    const val ROW_CLUSTER_HEIGHT_FACTOR = 0.55f

    private data class ParsedPrice(
        val amountMinor: Long,
        val currency: String?,
        val rawToken: String,
    )

    private data class RowCluster(
        val lines: MutableList<OcrLineInput>,
        var avgYMid: Float,
    )

    private val SYMBOL_PRICE_RE =
        Regex(
            """(?:(?<pre>R\$|CHF|USD|EUR|GBP|JPY|INR|BRL|KRW|[\$€£¥₹₩])\s*(?<num1>\d{1,3}(?:[.,\s]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)|(?<num2>\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)\s*(?<post>€|£|¥|₹|₩|CHF|EUR|USD|GBP|JPY|INR|BRL|KRW))"""
        )

    private val BARE_DECIMAL_PRICE_RE =
        Regex("""(?<![\dA-Za-z:/-])(\d{1,3}(?:[.,]\d{3})*[.,]\d{2}|\d+[.,]\d{2})(?![\d%])""")

    private val DATE_OR_TIME_RE = Regex("""\b\d{1,4}[/-]\d{1,2}[/-]\d{1,4}\b|\b\d{1,2}:\d{2}\b""")

    private val SUBTOTAL_KEYWORDS =
        listOf("subtotal", "sub-total", "sub total", "sous-total", "zwischensumme", "小計", "소계")
    private val TAX_KEYWORDS =
        listOf("sales tax", "tax", "vat", "gst", "hst", "iva", "tva", "mwst", "消費税", "税", "부가세")
    private val TIP_KEYWORDS = listOf("tip", "gratuity", "propina", "pourboire", "trinkgeld")
    private val SERVICE_KEYWORDS =
        listOf("service charge", "service fee", "service", "svc chg", "coperto", "サービス料")
    private val TOTAL_KEYWORDS =
        listOf(
            "grand total",
            "total due",
            "amount due",
            "balance due",
            "importe total",
            "total",
            "合計",
            "お会計",
            "합계",
            "gesamt",
        )

    fun isLikelyReceipt(lines: List<OcrLineInput>): Boolean = parse(lines).isLikelyReceipt

    fun parse(lines: List<OcrLineInput>, fallbackCurrency: String = "USD"): ParsedReceipt {
        if (lines.isEmpty()) {
            return ParsedReceipt(
                currency = fallbackCurrency,
                items = emptyList(),
                subtotalMinor = null,
                taxMinor = 0L,
                tipMinor = 0L,
                serviceMinor = 0L,
                totalMinor = null,
                hasAnchorKeyword = false,
            )
        }

        val heights = lines.map { it.quad.lineHeight }.sorted()
        val medianHeight =
            if (heights.size % 2 == 1) heights[heights.size / 2]
            else (heights[heights.size / 2 - 1] + heights[heights.size / 2]) * 0.5f
        val yThreshold = (ROW_CLUSTER_HEIGHT_FACTOR * medianHeight.coerceAtLeast(4f))

        val sortedLines =
            lines.sortedWith(compareBy<OcrLineInput>({ it.quad.center.y }, { it.quad.topLeft.x }))
        val clusters = ArrayList<RowCluster>()
        for (line in sortedLines) {
            val yMid = line.quad.center.y
            val match = clusters.lastOrNull { abs(yMid - it.avgYMid) <= yThreshold }
            if (match != null) {
                match.lines.add(line)
                match.avgYMid = match.lines.map { it.quad.center.y }.average().toFloat()
            } else {
                clusters.add(RowCluster(mutableListOf(line), yMid))
            }
        }

        val rows = clusters.map { cluster -> cluster.lines.sortedBy { it.quad.topLeft.x } }
        val detectedCurrencies = ArrayList<String>()
        for (row in rows) {
            for (line in row) {
                detectCurrencyInText(line.text)?.let(detectedCurrencies::add)
            }
        }
        val dominantCurrency =
            detectedCurrencies.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                ?: PaymentHandleValidator.validateCurrency(fallbackCurrency)
                ?: "USD"

        val items = ArrayList<ParsedReceiptLineItem>()
        var subtotalMinor: Long? = null
        var taxMinor = 0L
        var tipMinor = 0L
        var serviceMinor = 0L
        var totalMinor: Long? = null
        var hasAnchor = false
        var itemIdx = 0

        for (row in rows) {
            val combined = row.joinToString(" ") { it.text.trim() }.trim()
            if (combined.isEmpty()) continue
            val anchorKind = classifyAnchor(combined)
            if (anchorKind != null) hasAnchor = true

            // Try rightmost box first, then combined row text for rightmost price token.
            val rightmost = row.last()
            val priceFromRight = extractRightmostPrice(rightmost.text, dominantCurrency)
            val priceFromCombined =
                if (priceFromRight != null) null
                else extractRightmostPrice(combined, dominantCurrency)
            val parsedPrice = priceFromRight ?: priceFromCombined ?: continue
            if (parsedPrice.amountMinor <= 0L) continue
            val rowCurrency = parsedPrice.currency ?: dominantCurrency

            val label =
                if (priceFromRight != null && row.size > 1) {
                    val leftPart = row.dropLast(1).joinToString(" ") { it.text.trim() }.trim()
                    val rightResidual = removePriceToken(rightmost.text, parsedPrice.rawToken)
                    listOf(leftPart, rightResidual)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .trim()
                } else {
                    removePriceToken(combined, parsedPrice.rawToken)
                }

            val rowKind =
                classifyAnchor(label.ifBlank { combined }) ?: anchorKind ?: ReceiptRowKind.ITEM
            if (rowKind != ReceiptRowKind.ITEM) hasAnchor = true

            when (rowKind) {
                ReceiptRowKind.SUBTOTAL -> subtotalMinor = parsedPrice.amountMinor
                ReceiptRowKind.TAX -> taxMinor += parsedPrice.amountMinor
                ReceiptRowKind.TIP -> tipMinor += parsedPrice.amountMinor
                ReceiptRowKind.SERVICE -> serviceMinor += parsedPrice.amountMinor
                ReceiptRowKind.TOTAL -> totalMinor = parsedPrice.amountMinor
                ReceiptRowKind.ITEM -> {
                    val cleanLabel = label.trim(' ', '-', ':', '.', '·', '*')
                    if (cleanLabel.isNotEmpty() && !DATE_OR_TIME_RE.matches(cleanLabel)) {
                        items.add(
                            ParsedReceiptLineItem(
                                id = "item-${++itemIdx}",
                                label = cleanLabel.take(80),
                                amountMinor = parsedPrice.amountMinor,
                                currency = rowCurrency,
                                kind = ReceiptRowKind.ITEM,
                            )
                        )
                    }
                }
            }
        }

        return ParsedReceipt(
            currency = dominantCurrency,
            items = items,
            subtotalMinor = subtotalMinor,
            taxMinor = taxMinor,
            tipMinor = tipMinor,
            serviceMinor = serviceMinor,
            totalMinor = totalMinor,
            hasAnchorKeyword = hasAnchor,
        )
    }

    private fun classifyAnchor(rawText: String): ReceiptRowKind? {
        val lower = rawText.lowercase(Locale.ROOT)
        // Check SUBTOTAL before TOTAL because "subtotal" contains "total".
        if (SUBTOTAL_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.SUBTOTAL
        if (TAX_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TAX
        if (TIP_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TIP
        if (SERVICE_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.SERVICE
        if (TOTAL_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TOTAL
        return null
    }

    private fun containsKeyword(haystack: String, keyword: String): Boolean {
        val isAsciiWord = keyword.all { it.code < 128 }
        if (!isAsciiWord) return keyword in haystack
        val idx = haystack.indexOf(keyword)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !haystack[idx - 1].isLetter()
        val end = idx + keyword.length
        val afterOk = end >= haystack.length || !haystack[end].isLetter()
        return beforeOk && afterOk
    }

    private fun detectCurrencyInText(text: String): String? =
        when {
            "R$" in text -> "BRL"
            "€" in text || Regex("""\bEUR\b""").containsMatchIn(text) -> "EUR"
            "£" in text || Regex("""\bGBP\b""").containsMatchIn(text) -> "GBP"
            "¥" in text || Regex("""\bJPY\b""").containsMatchIn(text) -> "JPY"
            "₹" in text || Regex("""\bINR\b""").containsMatchIn(text) -> "INR"
            "₩" in text || Regex("""\bKRW\b""").containsMatchIn(text) -> "KRW"
            Regex("""\bCHF\b""").containsMatchIn(text) -> "CHF"
            "$" in text || Regex("""\bUSD\b""").containsMatchIn(text) -> "USD"
            else -> null
        }

    private fun symbolToCurrency(symbol: String): String? =
        when (symbol.trim().uppercase(Locale.ROOT)) {
            "R$",
            "BRL" -> "BRL"
            "$",
            "USD" -> "USD"
            "€",
            "EUR" -> "EUR"
            "£",
            "GBP" -> "GBP"
            "¥",
            "JPY" -> "JPY"
            "₹",
            "INR" -> "INR"
            "₩",
            "KRW" -> "KRW"
            "CHF" -> "CHF"
            else -> null
        }

    private fun extractRightmostPrice(text: String, defaultCurrency: String): ParsedPrice? {
        val cleaned = DATE_OR_TIME_RE.replace(text, " ")
        val symbolMatches = SYMBOL_PRICE_RE.findAll(cleaned).toList()
        if (symbolMatches.isNotEmpty()) {
            val last = symbolMatches.last()
            val pre = last.groups["pre"]?.value
            val post = last.groups["post"]?.value
            val num = last.groups["num1"]?.value ?: last.groups["num2"]?.value ?: return null
            val currency = symbolToCurrency(pre ?: post ?: "") ?: defaultCurrency
            val minor = parseNumberToMinor(num, currency) ?: return null
            return ParsedPrice(minor, currency, last.value)
        }
        val bareMatches = BARE_DECIMAL_PRICE_RE.findAll(cleaned).toList()
        if (bareMatches.isNotEmpty()) {
            val last = bareMatches.last()
            val num = last.groupValues[1]
            val minor = parseNumberToMinor(num, defaultCurrency) ?: return null
            return ParsedPrice(minor, null, last.value)
        }
        return null
    }

    internal fun parseNumberToMinor(rawNumber: String, currency: String): Long? {
        val compact = rawNumber.replace(" ", "").trim()
        if (compact.isEmpty()) return null
        val zeroDecimal = PaymentDeepLinkBuilder.minorUnitDigits(currency) == 0
        val lastDot = compact.lastIndexOf('.')
        val lastComma = compact.lastIndexOf(',')

        if (zeroDecimal) {
            // For JPY / KRW: commas/dots are thousands separators unless trailing .00
            val digitsOnly =
                if (lastDot >= 0 && compact.length - lastDot - 1 == 2 && compact.endsWith("00")) {
                    compact.substring(0, lastDot).filter { it.isDigit() }
                } else {
                    compact.filter { it.isDigit() }
                }
            return digitsOnly.toLongOrNull()
        }

        val sepIdx = maxOf(lastDot, lastComma)
        return if (sepIdx >= 0) {
            val frac = compact.substring(sepIdx + 1)
            val intPart = compact.substring(0, sepIdx).filter { it.isDigit() }
            if (frac.length in 1..2 && frac.all { it.isDigit() }) {
                val major = intPart.toLongOrNull() ?: 0L
                val paddedFrac = if (frac.length == 1) "${frac}0" else frac
                val minor = paddedFrac.toLongOrNull() ?: return null
                major * 100L + minor
            } else {
                // Thousands separator only (e.g. "1,200")
                val major = compact.filter { it.isDigit() }.toLongOrNull() ?: return null
                major * 100L
            }
        } else {
            val major = compact.toLongOrNull() ?: return null
            major * 100L
        }
    }

    private fun removePriceToken(text: String, rawToken: String): String {
        val idx = text.lastIndexOf(rawToken)
        if (idx < 0) return text.trim()
        return (text.substring(0, idx) + " " + text.substring(idx + rawToken.length))
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}

/** Per-participant itemized receipt breakdown with exact penny-balanced totals. */
data class ParticipantSplitShare(
    val participantId: String,
    val itemSubtotalMinor: Long,
    val taxMinor: Long,
    val tipMinor: Long,
    val serviceMinor: Long,
) {
    val totalMinor: Long
        get() = itemSubtotalMinor + taxMinor + tipMinor + serviceMinor
}

/** Exact penny-balanced share calculator for Equal, Custom/Shares, and Itemized Receipt modes. */
object TabSplitCalculator {
    /**
     * Splits [totalMinor] equally among [participantIds]. Remainder pennies are distributed
     * deterministically (to [remainderAbsorberId] if provided, else 1 minor unit per participant in
     * sorted ID order), guaranteeing `result.values.sum() == totalMinor`.
     */
    fun computeEqualShares(
        totalMinor: Long,
        participantIds: List<String>,
        remainderAbsorberId: String? = null,
    ): Map<String, Long> {
        val unique = participantIds.distinct()
        if (unique.isEmpty() || totalMinor <= 0L) return emptyMap()
        val n = unique.size.toLong()
        val base = totalMinor / n
        val rem = (totalMinor % n).toInt()
        val out = LinkedHashMap<String, Long>(unique.size)
        for (id in unique) out[id] = base
        if (rem > 0) {
            if (remainderAbsorberId != null && remainderAbsorberId in out) {
                out[remainderAbsorberId] = out.getValue(remainderAbsorberId) + rem.toLong()
            } else {
                val sorted = unique.sorted()
                for (i in 0 until rem) {
                    val target = sorted[i]
                    out[target] = out.getValue(target) + 1L
                }
            }
        }
        return out
    }

    /**
     * Splits [totalMinor] proportionally by positive [weightsByParticipant] using Largest-Remainder
     * (Hamilton) rounding so `result.values.sum() == totalMinor` with zero penny drift.
     */
    fun computeWeightedShares(
        totalMinor: Long,
        weightsByParticipant: Map<String, Double>,
    ): Map<String, Long> {
        val positive = weightsByParticipant.filterValues { it.isFinite() && it > 0.0 }
        if (positive.isEmpty() || totalMinor <= 0L) return emptyMap()
        val totalWeight = positive.values.sum()
        if (!totalWeight.isFinite() || totalWeight <= 0.0) return emptyMap()

        data class Bucket(val id: String, val floor: Long, val frac: Double)
        val buckets =
            positive.entries
                .sortedBy { it.key }
                .map { (id, weight) ->
                    val exact = totalMinor.toDouble() * (weight / totalWeight)
                    val fl = exact.toLong()
                    Bucket(id, fl, exact - fl.toDouble())
                }
        var remainder = totalMinor - buckets.sumOf { it.floor }
        val sortedForRemainder =
            buckets.sortedWith(compareByDescending<Bucket> { it.frac }.thenBy { it.id })
        val out = LinkedHashMap<String, Long>(buckets.size)
        for (b in buckets) out[b.id] = b.floor
        var idx = 0
        while (remainder > 0L && sortedForRemainder.isNotEmpty()) {
            val target = sortedForRemainder[idx % sortedForRemainder.size].id
            out[target] = out.getValue(target) + 1L
            remainder--
            idx++
        }
        return out
    }

    /**
     * Computes itemized receipt shares: each claimed item splits equally across its claimants, and
     * [taxMinor], [tipMinor], and [serviceMinor] distribute proportionally across each
     * participant's claimed subtotal with exact penny-balanced Largest-Remainder rounding.
     */
    fun computeReceiptShares(
        items: List<ParsedReceiptLineItem>,
        claimsByItemId: Map<String, Set<String>>,
        taxMinor: Long = 0L,
        tipMinor: Long = 0L,
        serviceMinor: Long = 0L,
        fallbackParticipants: List<String> = emptyList(),
    ): Map<String, ParticipantSplitShare> {
        val subtotals = LinkedHashMap<String, Long>()
        for (p in fallbackParticipants.distinct()) subtotals[p] = 0L
        for (item in items) {
            val claimants =
                claimsByItemId[item.id]?.filter { it.isNotBlank() }?.distinct()
                    ?: fallbackParticipants.distinct()
            if (claimants.isEmpty() || item.amountMinor <= 0L) continue
            val perItem = computeEqualShares(item.amountMinor, claimants)
            for ((pid, share) in perItem) {
                subtotals[pid] = (subtotals[pid] ?: 0L) + share
            }
        }
        val activeSubtotals = subtotals.filterValues { it > 0L }
        if (activeSubtotals.isEmpty()) return emptyMap()

        val weights = activeSubtotals.mapValues { it.value.toDouble() }
        val taxShares = computeWeightedShares(taxMinor.coerceAtLeast(0L), weights)
        val tipShares = computeWeightedShares(tipMinor.coerceAtLeast(0L), weights)
        val svcShares = computeWeightedShares(serviceMinor.coerceAtLeast(0L), weights)

        val result = LinkedHashMap<String, ParticipantSplitShare>(activeSubtotals.size)
        for ((pid, sub) in activeSubtotals) {
            result[pid] =
                ParticipantSplitShare(
                    participantId = pid,
                    itemSubtotalMinor = sub,
                    taxMinor = taxShares[pid] ?: 0L,
                    tipMinor = tipShares[pid] ?: 0L,
                    serviceMinor = svcShares[pid] ?: 0L,
                )
        }
        return result
    }

    private val THOUSANDS_COMMA_RE = Regex("""^\d{1,3}(?:,\d{3})+$""")

    /** Converts a major-unit decimal string (e.g. `"142.50"` or `"14,50"`) to minor units. */
    fun parseMajorInputToMinor(raw: String, currency: String): Long? {
        val trimmed = raw.trim().replace(" ", "")
        if (trimmed.isEmpty()) return null
        val zeroDecimal = PaymentDeepLinkBuilder.minorUnitDigits(currency) == 0
        val normalized =
            when {
                zeroDecimal && THOUSANDS_COMMA_RE.matches(trimmed) -> trimmed.replace(",", "")
                ',' in trimmed && '.' !in trimmed ->
                    if (THOUSANDS_COMMA_RE.matches(trimmed)) trimmed.replace(",", "")
                    else trimmed.replace(',', '.')
                else -> trimmed.replace(",", "")
            }
        val d = normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val scaled = if (zeroDecimal) d else d * 100.0
        if (!scaled.isFinite() || scaled > PaymentRequestPayload.MAX_AMOUNT_MINOR.toDouble()) {
            return null
        }
        val minor = scaled.roundToLong()
        return minor.takeIf { it in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR }
    }
}
