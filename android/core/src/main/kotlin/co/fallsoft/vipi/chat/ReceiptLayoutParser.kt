package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.OcrLineInput
import java.math.BigInteger
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Pure JVM spatial receipt OCR layout parser and exact penny-balanced tab-split calculator.
 *
 * Consumes Wave 5B-2 [OcrLineInput] boxes (`0..1000` normalized coordinates), clusters horizontal
 * rows via `|y_mid_a - y_mid_b| <= 0.55 * median_line_height`, parses multi-currency prices
 * (including zero-decimal JPY/KRW/VND/CLP/ISK, 3-decimal BHD/IQD/JOD/KWD/LYD/OMR/TND, European
 * decimal commas, and RTL Arabic/Hebrew left-side prices), separates
 * `SUBTOTAL`/`TAX`/`TIP`/`SERVICE`/`TOTAL` rows while rejecting `discount`/`refund`/`coupon`/
 * `credit` and negative tokens, and computes penny-exact Hamilton shares across Equal, Custom, and
 * Itemized Receipt split modes.
 */
enum class ReceiptRowKind {
    ITEM,
    SUBTOTAL,
    TAX,
    TIP,
    SERVICE,
    TOTAL,
    IGNORED,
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
     * Matches the quiet receipt-pill trigger: `>= 2` non-ignored receipt prices + anchor keyword.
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
            val maxAmount = PaymentRequestPayload.MAX_AMOUNT_MINOR
            var itemsSum = 0L
            for (item in items) {
                if (item.amountMinor > 0L) {
                    itemsSum = saturatingAddCapped(itemsSum, item.amountMinor, maxAmount)
                }
            }
            var fromItems = itemsSum
            if (taxMinor > 0L) fromItems = saturatingAddCapped(fromItems, taxMinor, maxAmount)
            if (tipMinor > 0L) fromItems = saturatingAddCapped(fromItems, tipMinor, maxAmount)
            if (serviceMinor > 0L)
                fromItems = saturatingAddCapped(fromItems, serviceMinor, maxAmount)
            return when {
                items.isNotEmpty() -> fromItems
                totalMinor != null && totalMinor > 0L -> totalMinor.coerceAtMost(maxAmount)
                subtotalMinor != null && subtotalMinor > 0L -> {
                    var sub = subtotalMinor.coerceAtMost(maxAmount)
                    if (taxMinor > 0L) sub = saturatingAddCapped(sub, taxMinor, maxAmount)
                    if (tipMinor > 0L) sub = saturatingAddCapped(sub, tipMinor, maxAmount)
                    if (serviceMinor > 0L) sub = saturatingAddCapped(sub, serviceMinor, maxAmount)
                    sub
                }
                else -> 0L
            }
        }
}

private fun saturatingAddCapped(lhs: Long, rhs: Long, cap: Long): Long =
    if (lhs >= cap || rhs >= cap - lhs) cap else lhs + rhs

object ReceiptLayoutParser {
    const val ROW_CLUSTER_HEIGHT_FACTOR = 0.55f

    private data class ParsedPrice(
        val amountMinor: Long,
        val currency: String?,
        val matchStart: Int,
        val matchEndExclusive: Int,
    )

    private data class RowCluster(
        val lines: MutableList<OcrLineInput>,
        var avgYMid: Float,
    )

    private const val CURRENCY_TOKENS =
        """R\$|CA\$|A\$|CHF|د\.ك|USD|EUR|GBP|JPY|INR|BRL|KRW|VND|CLP|ISK|BHD|IQD|JOD|KWD|LYD|OMR|TND|ILS|SAR|\$|€|£|¥|￥|₹|₩|₪"""

    private val RAW_NUMBER_RE = Regex("""[0-9]+(?:[.,][0-9]+)*(?:[eE][+-]?[0-9]+)?""")
    private val CURRENCY_SYMBOL_RE = Regex(CURRENCY_TOKENS)

    private val HAS_DECIMAL_TAIL_RE = Regex("""[.,][0-9]+$""")
    private val DATE_OR_TIME_RE = Regex("""\b\d{1,4}[/-]\d{1,2}[/-]\d{1,4}\b|\b\d{1,2}:\d{2}\b""")

    private val SUBTOTAL_KEYWORDS =
        listOf(
            "subtotal",
            "sub-total",
            "sub total",
            "sous-total",
            "zwischensumme",
            "subtotale",
            "小計",
            "소계",
            "المجموع الفرعي",
            "סיכום ביניים",
        )
    private val TAX_KEYWORDS =
        listOf(
            "sales tax",
            "tax",
            "vat",
            "gst",
            "hst",
            "iva",
            "tva",
            "mwst",
            "消費税",
            "税",
            "부가세",
            "ضريبة",
            "ضريبه",
            "מע\"מ",
            "מע״מ",
        )
    private val SERVICE_KEYWORDS =
        listOf(
            "service charge",
            "service fee",
            "service",
            "svc chg",
            "servicio",
            "serviço",
            "coperto",
            "サービス料",
            "奉仕料",
            "رسوم الخدمة",
            "الخدمة",
            "خدمة",
            "דמי שירות",
            "שירות",
        )
    private val TIP_KEYWORDS =
        listOf(
            "tip",
            "gratuity",
            "propina",
            "pourboire",
            "trinkgeld",
            "إكرامية",
            "بقشيش",
            "טיפ",
        )
    private val TOTAL_KEYWORDS =
        listOf(
            "grand total",
            "amount due",
            "balance due",
            "total due",
            "importe total",
            "total",
            "合計",
            "お会計",
            "합계",
            "importe",
            "totale",
            "gesamt",
            "المجموع",
            "الإجمالي",
            "الاجمالي",
            "סה\"כ",
            "סה״כ",
            "סך הכל",
        )
    private val IGNORED_KEYWORDS =
        listOf(
            "visa",
            "mastercard",
            "amex",
            "discover",
            "apple pay",
            "change",
            "cash tendered",
            "tendered",
            "card",
            "auth code",
            "approval",
            "merchant",
            "terminal",
            "thank you",
            "receipt #",
            "discount",
            "refund",
            "coupon",
            "credit",
        )
    private val EXTRA_ISO_CODES =
        listOf("CHF", "VND", "CLP", "ISK", "BHD", "IQD", "JOD", "LYD", "OMR", "TND", "SAR")
    private val ISO_CODE_REGEXES = EXTRA_ISO_CODES.associateWith { Regex("""\b$it\b""") }
    private val EUR_WORD_RE = Regex("""\bEUR\b""")
    private val GBP_WORD_RE = Regex("""\bGBP\b""")
    private val JPY_WORD_RE = Regex("""\bJPY\b""")
    private val INR_WORD_RE = Regex("""\bINR\b""")
    private val KRW_WORD_RE = Regex("""\bKRW\b""")
    private val ILS_WORD_RE = Regex("""\bILS\b""")
    private val KWD_WORD_RE = Regex("""\bKWD\b""")
    private val USD_WORD_RE = Regex("""\bUSD\b""")

    /**
     * Resolves fallback currency when an OCR receipt has no explicit currency symbol/code,
     * preferring the user's configured currency, then unambiguous conversation language tags.
     */
    fun inferFallbackCurrency(
        preferredCurrency: String?,
        conversationLanguage: String? = null,
    ): String {
        PaymentHandleValidator.validateCurrency(preferredCurrency)?.let {
            return it
        }
        val tag = conversationLanguage?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-').orEmpty()
        return when {
            tag == "en-gb" -> "GBP"
            tag == "en-ca" -> "CAD"
            tag == "en-au" -> "AUD"
            tag == "pt-br" -> "BRL"
            tag.startsWith("ja") -> "JPY"
            tag.startsWith("ko") -> "KRW"
            tag.startsWith("vi") -> "VND"
            tag.startsWith("is") -> "ISK"
            tag.startsWith("he") || tag.startsWith("iw") -> "ILS"
            tag.startsWith("hi") -> "INR"
            else -> "USD"
        }
    }

    fun isLikelyReceipt(
        lines: List<OcrLineInput>,
        fallbackCurrency: String = "USD",
    ): Boolean = parse(lines, fallbackCurrency).isLikelyReceipt

    fun parseRightmostPrice(text: String, defaultCurrency: String = "USD"): Pair<Long, String>? {
        val parsed = parsePrice(text, defaultCurrency) ?: return null
        val resolvedCurrency = parsed.currency ?: defaultCurrency.uppercase(Locale.ROOT)
        return parsed.amountMinor to resolvedCurrency
    }

    fun parse(lines: List<OcrLineInput>, fallbackCurrency: String = "USD"): ParsedReceipt {
        val cleanFallback = PaymentHandleValidator.validateCurrency(fallbackCurrency) ?: "USD"
        val nonEmpty = lines.filter { it.text.isNotBlank() }
        if (nonEmpty.isEmpty()) {
            return ParsedReceipt(
                currency = cleanFallback,
                items = emptyList(),
                subtotalMinor = null,
                taxMinor = 0L,
                tipMinor = 0L,
                serviceMinor = 0L,
                totalMinor = null,
                hasAnchorKeyword = false,
            )
        }

        val heights = nonEmpty.map { it.quad.lineHeight }.sorted()
        val medianHeight =
            if (heights.size % 2 == 1) heights[heights.size / 2]
            else (heights[heights.size / 2 - 1] + heights[heights.size / 2]) * 0.5f
        val yThreshold = ROW_CLUSTER_HEIGHT_FACTOR * medianHeight.coerceAtLeast(4f)

        val sortedLines =
            nonEmpty.sortedWith(
                compareBy<OcrLineInput>({ it.quad.center.y }, { it.quad.topLeft.x })
            )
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

        val rows = clusters.map { cluster -> cluster.lines.sortedBy { it.quad.center.x } }
        val currencyCounts = LinkedHashMap<String, Int>()
        for (row in rows) {
            val joined = row.joinToString(" ") { it.text }
            for (code in detectCurrencyHints(joined)) {
                currencyCounts[code] = (currencyCounts[code] ?: 0) + 1
            }
        }
        val dominantCurrency =
            currencyCounts.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
                )
                .firstOrNull()
                ?.key ?: cleanFallback

        val maxAmount = PaymentRequestPayload.MAX_AMOUNT_MINOR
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
            val rowKind = classifyRow(combined)
            if (rowKind.isAnchor()) hasAnchor = true

            val extracted = extractPriceAndLabel(row, combined, dominantCurrency) ?: continue
            val (parsedPrice, labelText) = extracted
            if (parsedPrice.amountMinor <= 0L) continue
            val rowCurrency = parsedPrice.currency ?: dominantCurrency

            val finalKind = classifyRow(labelText.ifBlank { combined })
            if (finalKind.isAnchor()) hasAnchor = true

            when (finalKind) {
                ReceiptRowKind.SUBTOTAL -> subtotalMinor = parsedPrice.amountMinor
                ReceiptRowKind.TAX ->
                    taxMinor = saturatingAddCapped(taxMinor, parsedPrice.amountMinor, maxAmount)
                ReceiptRowKind.SERVICE ->
                    serviceMinor =
                        saturatingAddCapped(serviceMinor, parsedPrice.amountMinor, maxAmount)
                ReceiptRowKind.TIP ->
                    tipMinor = saturatingAddCapped(tipMinor, parsedPrice.amountMinor, maxAmount)
                ReceiptRowKind.TOTAL ->
                    totalMinor = maxOf(totalMinor ?: 0L, parsedPrice.amountMinor)
                ReceiptRowKind.IGNORED -> Unit
                ReceiptRowKind.ITEM -> {
                    val cleanLabel = cleanItemLabel(labelText)
                    if (cleanLabel.isNotEmpty() && !DATE_OR_TIME_RE.matches(cleanLabel)) {
                        items.add(
                            ParsedReceiptLineItem(
                                id = "item-${++itemIdx}",
                                label = CollabWireObject.takeGraphemes(cleanLabel, 80),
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

    private fun ReceiptRowKind.isAnchor(): Boolean =
        when (this) {
            ReceiptRowKind.SUBTOTAL,
            ReceiptRowKind.TAX,
            ReceiptRowKind.SERVICE,
            ReceiptRowKind.TIP,
            ReceiptRowKind.TOTAL -> true
            ReceiptRowKind.ITEM,
            ReceiptRowKind.IGNORED -> false
        }

    private fun extractPriceAndLabel(
        row: List<OcrLineInput>,
        combinedText: String,
        currency: String,
    ): Pair<ParsedPrice, String>? {
        if (row.size >= 2) {
            // LTR: inspect rightmost box first.
            val lastBox = row.last()
            parsePrice(lastBox.text, currency)?.let { price ->
                val prefixInLast = lastBox.text.substring(0, price.matchStart).trim()
                val leftBoxes = row.dropLast(1).map { it.text.trim() }
                val label =
                    (leftBoxes + listOfNotNull(prefixInLast.takeIf { it.isNotEmpty() }))
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                return price to label
            }
            // RTL (Arabic / Hebrew): inspect leftmost box when price sits on the left edge.
            val firstBox = row.first()
            parsePrice(firstBox.text, currency)?.let { price ->
                val suffixInFirst = firstBox.text.substring(price.matchEndExclusive).trim()
                val rightBoxes = row.drop(1).map { it.text.trim() }
                val label =
                    (listOfNotNull(suffixInFirst.takeIf { it.isNotEmpty() }) + rightBoxes)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                return price to label
            }
        }
        parsePrice(combinedText, currency)?.let { price ->
            val before = combinedText.substring(0, price.matchStart).trim()
            val after = combinedText.substring(price.matchEndExclusive).trim()
            return price to before.ifEmpty { after }
        }
        return null
    }

    private fun isNegativeAdjustmentRow(lower: String): Boolean {
        if (
            containsKeyword(lower, "discount") ||
                containsKeyword(lower, "refund") ||
                containsKeyword(lower, "coupon")
        ) {
            return true
        }
        return containsKeyword(lower, "credit") && !containsKeyword(lower, "credit card")
    }

    private fun classifyRow(rawText: String): ReceiptRowKind {
        val lower = rawText.lowercase(Locale.ROOT)
        // Check subtotal before total, and tax/service/tip before generic total.
        if (SUBTOTAL_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.SUBTOTAL
        if (TAX_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TAX
        if (SERVICE_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.SERVICE
        if (TIP_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TIP
        if (isNegativeAdjustmentRow(lower)) return ReceiptRowKind.IGNORED
        if (TOTAL_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.TOTAL
        if (IGNORED_KEYWORDS.any { containsKeyword(lower, it) }) return ReceiptRowKind.IGNORED
        return ReceiptRowKind.ITEM
    }

    private fun containsKeyword(haystack: String, keyword: String): Boolean {
        if (keyword.any { it.code > 127 }) return keyword in haystack
        val escaped = Regex.escape(keyword)
        return Regex("""\b$escaped\b""").containsMatchIn(haystack)
    }

    private val CURRENCY_SYMBOL_HINTS: List<Triple<String, String, List<Regex>>> =
        listOf(
            Triple("R$", "BRL", emptyList()),
            Triple("CA$", "CAD", emptyList()),
            Triple("A$", "AUD", emptyList()),
            Triple("€", "EUR", listOf(EUR_WORD_RE)),
            Triple("£", "GBP", listOf(GBP_WORD_RE)),
            Triple("¥", "JPY", listOf(JPY_WORD_RE)),
            Triple("￥", "JPY", emptyList()),
            Triple("₹", "INR", listOf(INR_WORD_RE)),
            Triple("₩", "KRW", listOf(KRW_WORD_RE)),
            Triple("₪", "ILS", listOf(ILS_WORD_RE)),
            Triple("د.ك", "KWD", listOf(KWD_WORD_RE)),
        )

    private fun detectCurrencyHints(text: String): List<String> {
        val hints = ArrayList<String>()
        for ((sym, code, regexes) in CURRENCY_SYMBOL_HINTS) {
            if (sym in text || regexes.any { it.containsMatchIn(text) }) {
                if (code !in hints) hints.add(code)
            }
        }
        for ((code, regex) in ISO_CODE_REGEXES) {
            if (regex.containsMatchIn(text)) hints.add(code)
        }
        val hasBareDollar = "$" in text && "R$" !in text && "CA$" !in text && "A$" !in text
        if (hasBareDollar || USD_WORD_RE.containsMatchIn(text)) hints.add("USD")
        return hints
    }

    private fun isAsciiAlnum(ch: Char): Boolean = ch in '0'..'9' || ch in 'A'..'Z' || ch in 'a'..'z'

    private fun isHorizontalSpace(ch: Char): Boolean = ch == ' ' || ch == '\t' || ch == '\u00A0'

    private fun hasPrecedingUnaryMinus(text: String, index: Int): Boolean {
        if (index <= 0) return false
        val immediate = text[index - 1]
        if (immediate == '-' || immediate == '\u2212') return true
        var i = index - 1
        while (i >= 0 && isHorizontalSpace(text[i])) i--
        if (i < 0) return false
        val ch = text[i]
        if (ch == '\u2212') return true
        if (ch != '-') return false
        // Space-separated ASCII '-' is unary only at start-of-string or after a delimiter so
        // receipt separator hyphens like "Latte - $5.00" or "Total - $45.00" remain valid.
        var j = i - 1
        while (j >= 0 && isHorizontalSpace(text[j])) j--
        return j < 0 || text[j] in ":([,;="
    }

    private fun isInvalidPriceContext(
        text: String,
        fullStart: Int,
        fullEndExclusive: Int,
        numStart: Int,
        hasDecimals: Boolean,
        hasExplicitSymbol: Boolean,
    ): Boolean {
        if (hasPrecedingUnaryMinus(text, fullStart) || hasPrecedingUnaryMinus(text, numStart)) {
            return true
        }
        if (!hasDecimals && !hasExplicitSymbol) {
            if (numStart > 0) {
                val prev = text[numStart - 1]
                if (prev in ":/-#" || isAsciiAlnum(prev)) return true
            }
            if (fullEndExclusive < text.length) {
                val next = text[fullEndExclusive]
                if (next == ':' || next == '/' || next == '-') return true
            }
        }
        return false
    }

    private data class CurrencySpan(val token: String, val start: Int, val endExclusive: Int)

    private fun isAsciiLetter(ch: Char): Boolean = ch in 'A'..'Z' || ch in 'a'..'z'

    private fun isValidCurrencyBoundary(text: String, span: CurrencySpan): Boolean {
        if (
            isAsciiLetter(span.token.first()) &&
                span.start > 0 &&
                isAsciiLetter(text[span.start - 1])
        ) {
            return false
        }
        if (
            isAsciiLetter(span.token.last()) &&
                span.endExclusive < text.length &&
                isAsciiLetter(text[span.endExclusive])
        ) {
            return false
        }
        return true
    }

    private fun isHorizontalGap(text: String, start: Int, endExclusive: Int): Boolean {
        for (i in start until endExclusive) {
            if (!isHorizontalSpace(text[i])) return false
        }
        return true
    }

    private fun bindSymbolToLeft(
        text: String,
        leftNum: MatchResult,
        sym: CurrencySpan,
        rightNum: MatchResult,
    ): Boolean {
        val gluedLeft = leftNum.range.last + 1 == sym.start
        val gluedRight = sym.endExclusive == rightNum.range.first
        if (gluedLeft && !gluedRight) return true
        if (!gluedLeft && gluedRight) return false
        val leftHasSep = '.' in leftNum.value || ',' in leftNum.value
        val rightHasSep = '.' in rightNum.value || ',' in rightNum.value
        val rightEnd = rightNum.range.last + 1
        val rightHasQtySuffix = rightEnd < text.length && text[rightEnd] in "xX"
        return (leftHasSep && !rightHasSep) || rightHasQtySuffix
    }

    private data class BoundNumberToken(
        val num: MatchResult,
        val prefix: CurrencySpan?,
        val suffix: CurrencySpan?,
        val rejectedSuffix: Boolean,
    )

    private fun bindCurrencyTokens(
        text: String,
        numbers: List<MatchResult>,
        symbols: List<CurrencySpan>,
    ): List<BoundNumberToken> {
        val prefixes = arrayOfNulls<CurrencySpan>(numbers.size)
        val suffixes = arrayOfNulls<CurrencySpan>(numbers.size)
        val rejectedSuffix = BooleanArray(numbers.size)
        // Iterate right-to-left so when the right number already owns a suffix currency
        // (e.g. "10.00 USD 20.00 EUR", "100 € 200 €"), the middle symbol binds left cleanly.
        for (sym in symbols.asReversed()) {
            val leftIdx = numbers.indexOfLast { it.range.last < sym.start }
            val rightIdx = numbers.indexOfFirst { it.range.first >= sym.endExclusive }
            val adjLeft = leftIdx.takeIf {
                it >= 0 && isHorizontalGap(text, numbers[it].range.last + 1, sym.start)
            }
            val adjRight = rightIdx.takeIf {
                it >= 0 && isHorizontalGap(text, sym.endExclusive, numbers[it].range.first)
            }
            val valid = isValidCurrencyBoundary(text, sym)
            if (!valid) {
                if (adjLeft != null && adjRight == null) rejectedSuffix[adjLeft] = true
                continue
            }
            when {
                adjLeft != null && adjRight != null ->
                    if (
                        suffixes[adjRight] != null ||
                            prefixes[adjRight] != null ||
                            bindSymbolToLeft(text, numbers[adjLeft], sym, numbers[adjRight])
                    ) {
                        suffixes[adjLeft] = sym
                    } else {
                        prefixes[adjRight] = sym
                    }
                adjLeft != null -> suffixes[adjLeft] = sym
                adjRight != null -> prefixes[adjRight] = sym
            }
        }
        return numbers.indices.map { i ->
            BoundNumberToken(numbers[i], prefixes[i], suffixes[i], rejectedSuffix[i])
        }
    }

    private fun parsePrice(text: String, defaultCurrency: String): ParsedPrice? {
        val numbers = RAW_NUMBER_RE.findAll(text).toList()
        if (numbers.isEmpty()) return null
        val symbols =
            CURRENCY_SYMBOL_RE.findAll(text)
                .map { CurrencySpan(it.value, it.range.first, it.range.last + 1) }
                .toList()
        val boundTokens = bindCurrencyTokens(text, numbers, symbols)
        for (token in boundTokens.asReversed()) {
            val numberRaw = token.num.value
            if ('e' in numberRaw || 'E' in numberRaw || token.rejectedSuffix) continue
            val fullStart = token.prefix?.start ?: token.num.range.first
            val fullEndExclusive = token.suffix?.endExclusive ?: (token.num.range.last + 1)
            if (token.suffix == null && fullEndExclusive < text.length) {
                val nextChar = text[fullEndExclusive]
                if (nextChar == '%' || isAsciiAlnum(nextChar)) continue
            }
            val currency =
                currencyFromSymbol(token.prefix?.token) ?: currencyFromSymbol(token.suffix?.token)
            val effectiveCurrency = currency ?: defaultCurrency.uppercase(Locale.ROOT)
            val hasExplicitSymbol = currency != null
            val hasDecimals = HAS_DECIMAL_TAIL_RE.containsMatchIn(numberRaw)
            if (!hasDecimals) {
                val isZero = PaymentDeepLinkBuilder.minorUnitDigits(effectiveCurrency) == 0
                if (
                    if (isZero) (!hasExplicitSymbol && numberRaw.length < 2) else !hasExplicitSymbol
                ) {
                    continue
                }
            }
            if (
                isInvalidPriceContext(
                    text = text,
                    fullStart = fullStart,
                    fullEndExclusive = fullEndExclusive,
                    numStart = token.num.range.first,
                    hasDecimals = hasDecimals,
                    hasExplicitSymbol = hasExplicitSymbol,
                )
            ) {
                continue
            }
            val minor = parseNumberToMinor(numberRaw, effectiveCurrency) ?: continue
            return ParsedPrice(
                amountMinor = minor,
                currency = currency,
                matchStart = fullStart,
                matchEndExclusive = fullEndExclusive,
            )
        }
        return null
    }

    private fun currencyFromSymbol(token: String?): String? =
        when (token) {
            "R$",
            "BRL" -> "BRL"
            "CA$" -> "CAD"
            "A$" -> "AUD"
            "$",
            "USD" -> "USD"
            "€",
            "EUR" -> "EUR"
            "£",
            "GBP" -> "GBP"
            "¥",
            "￥",
            "JPY" -> "JPY"
            "₹",
            "INR" -> "INR"
            "₩",
            "KRW" -> "KRW"
            "₪",
            "ILS" -> "ILS"
            "د.ك",
            "KWD" -> "KWD"
            "CHF",
            "VND",
            "CLP",
            "ISK",
            "BHD",
            "IQD",
            "JOD",
            "LYD",
            "OMR",
            "TND",
            "SAR" -> token
            else -> null
        }

    internal fun parseNumberToMinor(rawNumber: String, currency: String): Long? =
        PaymentDeepLinkBuilder.parseDecimalToMinor(
            raw = rawNumber,
            currency = currency,
            allowRounding = true,
            allowZero = false,
        )

    private fun cleanItemLabel(raw: String): String {
        val trimmed = raw.trim { it.isWhitespace() || it in "-:.·*,;" }
        return if (trimmed.isNotEmpty() && trimmed.any { it.isLetter() }) trimmed else ""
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
    const val MAX_PARTICIPANTS = 32

    fun isValidParticipantCount(count: Int): Boolean = count in 1..MAX_PARTICIPANTS

    /**
     * Splits [totalMinor] equally among [participantIds] (deduplicated case-insensitively and
     * ordered by ascending Unicode scalar ID). Remainder pennies go to [remainderAbsorberId] first
     * if present, otherwise 1 minor unit per participant in sorted order.
     */
    fun computeEqualShares(
        totalMinor: Long,
        participantIds: List<String>,
        remainderAbsorberId: String? = null,
    ): Map<String, Long> {
        val unique =
            participantIds
                .map { it.lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct()
                .sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)
        if (unique.isEmpty() || totalMinor !in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR) {
            return emptyMap()
        }
        val n = unique.size.toLong()
        val base = totalMinor / n
        val rem = (totalMinor % n).toInt()
        val orderedForRemainder = ArrayList(unique)
        val preferred = remainderAbsorberId?.lowercase(Locale.ROOT)
        if (preferred != null) {
            val idx = orderedForRemainder.indexOf(preferred)
            if (idx > 0) {
                orderedForRemainder.removeAt(idx)
                orderedForRemainder.add(0, preferred)
            }
        }
        val out = LinkedHashMap<String, Long>(unique.size)
        for (id in unique) out[id] = base
        for (i in 0 until rem) {
            val target = orderedForRemainder[i]
            out[target] = out.getValue(target) + 1L
        }
        return out
    }

    /**
     * Splits [totalMinor] proportionally by positive integer weights using exact BigInteger Largest
     * Remainder (Hamilton) arithmetic, summing duplicate case-insensitive keys and breaking ties by
     * ascending lowercase Unicode scalar participant ID.
     */
    fun computeSharesByIntegerWeights(
        totalMinor: Long,
        weightsByParticipant: Map<String, Long>,
    ): Map<String, Long> {
        if (totalMinor !in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR) return emptyMap()
        val merged = LinkedHashMap<String, BigInteger>()
        for ((key, weight) in weightsByParticipant) {
            if (weight <= 0L) continue
            val norm = key.lowercase(Locale.ROOT)
            merged[norm] = (merged[norm] ?: BigInteger.ZERO) + BigInteger.valueOf(weight)
        }
        if (merged.isEmpty()) return emptyMap()
        val positive =
            merged.entries.sortedWith(
                Comparator { a, b ->
                    CollabJsonValue.UNICODE_SCALAR_COMPARATOR.compare(a.key, b.key)
                }
            )
        var totalWeight = BigInteger.ZERO
        for ((_, weight) in positive) totalWeight += weight
        if (totalWeight <= BigInteger.ZERO) return emptyMap()

        val totalBig = BigInteger.valueOf(totalMinor)
        data class Bucket(val id: String, val floorVal: Long, val remainder: BigInteger)
        val buckets = ArrayList<Bucket>(positive.size)
        var sumFloors = 0L
        for ((id, weight) in positive) {
            val divRem = (totalBig * weight).divideAndRemainder(totalWeight)
            val floorVal = divRem[0].toLong()
            sumFloors += floorVal
            buckets.add(Bucket(id, floorVal, divRem[1]))
        }
        val remaining = (totalMinor - sumFloors).coerceIn(0L, buckets.size.toLong()).toInt()
        val byRemainder =
            buckets.sortedWith(
                compareByDescending<Bucket> { it.remainder }
                    .thenComparator { a, b ->
                        CollabJsonValue.UNICODE_SCALAR_COMPARATOR.compare(a.id, b.id)
                    }
            )
        val out = LinkedHashMap<String, Long>(buckets.size)
        for (b in buckets) out[b.id] = b.floorVal
        for (i in 0 until remaining) {
            val target = byRemainder[i].id
            out[target] = out.getValue(target) + 1L
        }
        return out
    }

    /**
     * Splits [totalMinor] proportionally by positive [weightsByParticipant] using Largest-Remainder
     * (Hamilton) rounding, summing duplicate case-insensitive keys with zero penny drift.
     */
    fun computeWeightedShares(
        totalMinor: Long,
        weightsByParticipant: Map<String, Double>,
    ): Map<String, Long> {
        if (totalMinor !in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR) return emptyMap()
        val merged = LinkedHashMap<String, Double>()
        for ((key, weight) in weightsByParticipant) {
            if (!weight.isFinite() || weight <= 0.0) continue
            val norm = key.lowercase(Locale.ROOT)
            val next = (merged[norm] ?: 0.0) + weight
            if (!next.isFinite()) return emptyMap()
            merged[norm] = next
        }
        if (merged.isEmpty()) return emptyMap()
        val positive =
            merged.entries.sortedWith(
                Comparator { a, b ->
                    CollabJsonValue.UNICODE_SCALAR_COMPARATOR.compare(a.key, b.key)
                }
            )
        val totalWeight = positive.sumOf { it.value }
        if (!totalWeight.isFinite() || totalWeight <= 0.0) return emptyMap()

        data class Bucket(val id: String, val floorVal: Long, val frac: Double)
        val buckets = ArrayList<Bucket>(positive.size)
        var sumFloors = 0L
        for ((id, weight) in positive) {
            val ratio = weight / totalWeight
            val exact = totalMinor.toDouble() * ratio
            if (!ratio.isFinite() || !exact.isFinite() || exact < 0.0) return emptyMap()
            val fl = floor(exact).toLong()
            sumFloors += fl
            buckets.add(Bucket(id, fl, exact - fl.toDouble()))
        }
        val remaining = (totalMinor - sumFloors).coerceIn(0L, buckets.size.toLong()).toInt()
        val byRemainder = buckets.sortedWith { a, b ->
            if (abs(a.frac - b.frac) > 1e-12) b.frac.compareTo(a.frac)
            else CollabJsonValue.UNICODE_SCALAR_COMPARATOR.compare(a.id, b.id)
        }
        val out = LinkedHashMap<String, Long>(buckets.size)
        for (b in buckets) out[b.id] = b.floorVal
        for (i in 0 until remaining) {
            val target = byRemainder[i].id
            out[target] = out.getValue(target) + 1L
        }
        return out
    }

    /**
     * Computes itemized receipt shares: each claimed item splits equally across its claimants, and
     * [taxMinor], [tipMinor], and [serviceMinor] distribute proportionally via exact integer
     * Hamilton largest-remainder arithmetic with ascending lowercase participant ID tie-breaks.
     */
    fun computeReceiptShares(
        items: List<ParsedReceiptLineItem>,
        claimsByItemId: Map<String, Set<String>>,
        taxMinor: Long = 0L,
        tipMinor: Long = 0L,
        serviceMinor: Long = 0L,
        fallbackParticipants: List<String> = emptyList(),
        creditorId: String? = null,
    ): Map<String, ParticipantSplitShare> {
        val maxAmount = PaymentRequestPayload.MAX_AMOUNT_MINOR
        val subtotals = LinkedHashMap<String, Long>()
        for (p in fallbackParticipants) {
            val norm = p.lowercase(Locale.ROOT)
            if (norm.isNotEmpty() && norm !in subtotals) subtotals[norm] = 0L
        }
        for (item in items) {
            if (item.amountMinor <= 0L) continue
            val claimants =
                claimsByItemId[item.id]
                    ?.map { it.lowercase(Locale.ROOT) }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    ?: fallbackParticipants
                        .map { it.lowercase(Locale.ROOT) }
                        .filter { it.isNotBlank() }
                        .distinct()
            if (claimants.isEmpty()) continue
            val perItem = computeEqualShares(item.amountMinor, claimants, creditorId)
            for ((pid, share) in perItem) {
                val cur = subtotals[pid] ?: 0L
                if (share > maxAmount - cur) return emptyMap()
                subtotals[pid] = cur + share
            }
        }
        val activeSubtotals = subtotals.filterValues { it > 0L }
        if (activeSubtotals.isEmpty()) return emptyMap()

        val taxShares =
            if (taxMinor > 0L) computeSharesByIntegerWeights(taxMinor, activeSubtotals)
            else emptyMap()
        val tipShares =
            if (tipMinor > 0L) computeSharesByIntegerWeights(tipMinor, activeSubtotals)
            else emptyMap()
        val svcShares =
            if (serviceMinor > 0L) computeSharesByIntegerWeights(serviceMinor, activeSubtotals)
            else emptyMap()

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

    /**
     * Converts a major-unit decimal string (e.g. `"142.50"`, `"10.500"`, `"1200.00"`) to minor
     * units.
     */
    fun parseMajorInputToMinor(raw: String, currency: String): Long? =
        PaymentDeepLinkBuilder.parseUserAmountToMinor(raw, currency)
}
