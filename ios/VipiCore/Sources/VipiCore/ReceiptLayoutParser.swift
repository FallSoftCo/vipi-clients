import Foundation

/// Single parsed line item extracted from an on-device OCR receipt scan.
public struct ReceiptLineItem: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: String
    public let label: String
    public let amountMinor: Int64
    public let quantity: Int

    public init(id: String = UUID().uuidString.lowercased(), label: String, amountMinor: Int64, quantity: Int = 1) {
        self.id = id
        self.label = label
        self.amountMinor = amountMinor
        self.quantity = max(1, quantity)
    }
}

/// Complete structured output of on-device receipt spatial layout parsing.
public struct ReceiptParseResult: Codable, Equatable, Hashable, Sendable {
    public let currency: String
    public let items: [ReceiptLineItem]
    public let subtotalMinor: Int64?
    public let taxMinor: Int64
    public let tipMinor: Int64
    public let serviceMinor: Int64
    public let totalMinor: Int64?
    public let hasReceiptAnchor: Bool
    public let priceRowCount: Int

    public init(
        currency: String,
        items: [ReceiptLineItem],
        subtotalMinor: Int64?,
        taxMinor: Int64,
        tipMinor: Int64,
        serviceMinor: Int64 = 0,
        totalMinor: Int64?,
        hasReceiptAnchor: Bool,
        priceRowCount: Int
    ) {
        self.currency = currency
        self.items = items
        self.subtotalMinor = subtotalMinor
        self.taxMinor = taxMinor
        self.tipMinor = tipMinor
        self.serviceMinor = serviceMinor
        self.totalMinor = totalMinor
        self.hasReceiptAnchor = hasReceiptAnchor
        self.priceRowCount = priceRowCount
    }

    private enum CodingKeys: String, CodingKey {
        case currency, items, subtotalMinor, taxMinor, tipMinor, serviceMinor, totalMinor, hasReceiptAnchor,
            priceRowCount
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        currency = try c.decode(String.self, forKey: .currency)
        items = try c.decode([ReceiptLineItem].self, forKey: .items)
        subtotalMinor = try c.decodeIfPresent(Int64.self, forKey: .subtotalMinor)
        taxMinor = try c.decode(Int64.self, forKey: .taxMinor)
        tipMinor = try c.decode(Int64.self, forKey: .tipMinor)
        serviceMinor = try c.decodeIfPresent(Int64.self, forKey: .serviceMinor) ?? 0
        totalMinor = try c.decodeIfPresent(Int64.self, forKey: .totalMinor)
        hasReceiptAnchor = try c.decode(Bool.self, forKey: .hasReceiptAnchor)
        priceRowCount = try c.decode(Int.self, forKey: .priceRowCount)
    }

    /// True when OCR detected at least 2 receipt prices AND a subtotal/tax/service/tip/total anchor.
    public var isReceipt: Bool {
        priceRowCount >= 2 && hasReceiptAnchor
    }

    public var computedItemsSumMinor: Int64 {
        items.reduce(0) { acc, item in
            let (sum, overflow) = acc.addingReportingOverflow(item.amountMinor)
            return overflow ? TabSplitCurrency.maxAmountMinor : min(sum, TabSplitCurrency.maxAmountMinor)
        }
    }

    /// Sum of parsed items + tax + tip + service, distinct from explicitly printed `totalMinor`.
    public var computedTotalMinor: Int64 {
        var total = computedItemsSumMinor
        for component in [taxMinor, tipMinor, serviceMinor] where component > 0 {
            let (sum, overflow) = total.addingReportingOverflow(component)
            if overflow || sum > TabSplitCurrency.maxAmountMinor {
                return TabSplitCurrency.maxAmountMinor
            }
            total = sum
        }
        return total
    }

    /// Prioritizes `computedTotalMinor` when positive (matching Kotlin & canonical vector policy),
    /// falling back to explicitly printed `totalMinor` when no line items summed above zero.
    public var effectiveTotalMinor: Int64 {
        let computed = computedTotalMinor
        if computed > 0 {
            return computed
        }
        return max(0, totalMinor ?? 0)
    }
}

/// Pure spatial receipt layout parser operating on Wave 5B-2's `[OcrLineInput]` (`OcrQuad` normalized boxes).
/// Clusters horizontal receipt rows (`|y_mid_a - y_mid_b| <= 0.55 * median_line_height`), parses
/// multi-currency prices (including European decimal commas), and separates subtotal/tax/tip/total rows.
public enum ReceiptLayoutParser: Sendable {
    public static let rowClusterHeightFactor: Double = 0.55

    private enum RowKind {
        case item
        case subtotal
        case tax
        case service
        case tip
        case total
        case ignored

        var isAnchor: Bool {
            switch self {
            case .subtotal, .tax, .service, .tip, .total: return true
            case .item, .ignored: return false
            }
        }
    }

    private struct ParsedPrice {
        let amountMinor: Int64
        let detectedCurrency: String?
        let matchedRange: Range<String.Index>
    }

    private static let subtotalKeywords = [
        "subtotal", "sub-total", "sub total", "sous-total", "zwischensumme", "subtotale", "小計",
        "المجموع الفرعي", "סיכום ביניים"
    ]
    private static let taxKeywords = [
        "sales tax", "tax", "vat", "iva", "tva", "gst", "hst", "mwst", "消費税", "税", "부가세",
        "ضريبة", "ضريبه", "מע\"מ", "מע״מ"
    ]
    private static let serviceKeywords = [
        "service charge", "service fee", "service", "servicio", "serviço", "coperto", "奉仕料",
        "رسوم الخدمة", "الخدمة", "خدمة", "דמי שירות", "שירות"
    ]
    private static let tipKeywords = [
        "tip", "gratuity", "propina", "إكرامية", "بقشيش", "טיפ"
    ]
    private static let totalKeywords = [
        "grand total", "amount due", "balance due", "total due", "total", "合計", "お会計", "합계", "importe",
        "totale", "gesamt", "المجموع", "الإجمالي", "الاجمالي", "סה\"כ", "סה״כ", "סך הכל"
    ]
    private static let ignoredKeywords = [
        "visa", "mastercard", "amex", "discover", "apple pay", "change", "cash tendered", "tendered",
        "card", "auth code", "approval", "merchant", "terminal", "thank you", "receipt #",
        "discount", "refund", "coupon", "credit"
    ]

    /// Parses spatial OCR lines into structured receipt items, tax, tip, service, total, and currency.
    /// Inspects both right and left edges of clustered rows so RTL Arabic/Hebrew receipts parse cleanly.
    public static func parse(lines: [OcrLineInput], fallbackCurrency: String = "USD") -> ReceiptParseResult {
        let nonEmpty = lines.filter { !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        guard !nonEmpty.isEmpty else {
            return ReceiptParseResult(
                currency: fallbackCurrency.uppercased(),
                items: [],
                subtotalMinor: nil,
                taxMinor: 0,
                tipMinor: 0,
                serviceMinor: 0,
                totalMinor: nil,
                hasReceiptAnchor: false,
                priceRowCount: 0
            )
        }

        // 1. Compute median OCR line height for horizontal row clustering.
        let heights = nonEmpty.map { $0.quad.lineHeight }.sorted()
        let medianHeight = heights[heights.count / 2]
        let yThreshold = max(2.0, rowClusterHeightFactor * medianHeight)

        // 2. Cluster lines into horizontal rows by vertical midpoint proximity.
        let sortedByY = nonEmpty.sorted { lhs, rhs in
            if abs(lhs.quad.center.y - rhs.quad.center.y) > 0.001 {
                return lhs.quad.center.y < rhs.quad.center.y
            }
            return lhs.quad.center.x < rhs.quad.center.x
        }

        var rows: [[OcrLineInput]] = []
        var rowYMeans: [Double] = []
        for line in sortedByY {
            let yMid = line.quad.center.y
            if let lastMean = rowYMeans.last, abs(yMid - lastMean) <= yThreshold {
                let idx = rows.count - 1
                rows[idx].append(line)
                let count = Double(rows[idx].count)
                rowYMeans[idx] = (lastMean * (count - 1.0) + yMid) / count
            } else {
                rows.append([line])
                rowYMeans.append(yMid)
            }
        }

        // Sort each row's OCR boxes left-to-right.
        for i in rows.indices {
            rows[i].sort { $0.quad.center.x < $1.quad.center.x }
        }

        // 3. First pass: detect dominant currency across all rows.
        var currencyCounts: [String: Int] = [:]
        for row in rows {
            let joined = row.map(\.text).joined(separator: " ")
            for code in detectCurrencyHints(in: joined) {
                currencyCounts[code, default: 0] += 1
            }
        }
        let detectedCurrency =
            currencyCounts.max { lhs, rhs in
                if lhs.value != rhs.value { return lhs.value < rhs.value }
                return lhs.key > rhs.key
            }?.key ?? (PaymentHandleValidator.normalizeCurrency(fallbackCurrency) ?? "USD")

        // 4. Second pass: classify each row and extract rightmost or RTL leftmost price + label.
        var items: [ReceiptLineItem] = []
        var subtotalMinor: Int64?
        var taxMinor: Int64 = 0
        var tipMinor: Int64 = 0
        var serviceMinor: Int64 = 0
        var totalMinor: Int64?
        var hasAnchor = false
        var priceRows = 0

        for (rowIndex, row) in rows.enumerated() {
            let combinedText = row.map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            let rowKind = classifyRow(combinedText)
            if rowKind.isAnchor {
                hasAnchor = true
            }

            let extracted = extractPriceAndLabel(from: row, combinedText: combinedText, currency: detectedCurrency)
            guard let (price, labelText) = extracted, price.amountMinor > 0 else { continue }
            priceRows += 1

            let finalKind = classifyRow(labelText.isEmpty ? combinedText : labelText)
            if finalKind.isAnchor {
                hasAnchor = true
            }

            switch finalKind {
            case .subtotal:
                subtotalMinor = price.amountMinor
            case .tax:
                taxMinor = saturatingAddAmount(taxMinor, price.amountMinor)
            case .service:
                serviceMinor = saturatingAddAmount(serviceMinor, price.amountMinor)
            case .tip:
                tipMinor = saturatingAddAmount(tipMinor, price.amountMinor)
            case .total:
                totalMinor = max(totalMinor ?? 0, price.amountMinor)
            case .ignored:
                break
            case .item:
                let cleanedLabel = cleanItemLabel(labelText)
                if !cleanedLabel.isEmpty {
                    let (qty, trimmedLabel) = extractLeadingQuantity(cleanedLabel)
                    items.append(
                        ReceiptLineItem(
                            id: "item-\(rowIndex)",
                            label: trimmedLabel.isEmpty ? cleanedLabel : trimmedLabel,
                            amountMinor: price.amountMinor,
                            quantity: qty
                        )
                    )
                }
            }
        }

        return ReceiptParseResult(
            currency: detectedCurrency,
            items: items,
            subtotalMinor: subtotalMinor,
            taxMinor: taxMinor,
            tipMinor: tipMinor,
            serviceMinor: serviceMinor,
            totalMinor: totalMinor,
            hasReceiptAnchor: hasAnchor,
            priceRowCount: priceRows
        )
    }

    private static func saturatingAddAmount(_ lhs: Int64, _ rhs: Int64) -> Int64 {
        let (sum, overflow) = lhs.addingReportingOverflow(rhs)
        if overflow || sum > TabSplitCurrency.maxAmountMinor {
            return TabSplitCurrency.maxAmountMinor
        }
        return sum
    }

    private static func extractPriceAndLabel(
        from row: [OcrLineInput],
        combinedText: String,
        currency: String
    ) -> (ParsedPrice, String)? {
        if row.count >= 2 {
            // LTR: inspect rightmost box first.
            if let lastBox = row.last,
                let price = parsePrice(in: lastBox.text, defaultCurrency: currency)
            {
                let prefixInLast = String(lastBox.text[..<price.matchedRange.lowerBound])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                let leftBoxes = row.dropLast().map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }
                let label = (leftBoxes + (prefixInLast.isEmpty ? [] : [prefixInLast]))
                    .filter { !$0.isEmpty }
                    .joined(separator: " ")
                return (price, label)
            }
            // RTL (Arabic / Hebrew): inspect leftmost box when price sits on the left side.
            if let firstBox = row.first,
                let price = parsePrice(in: firstBox.text, defaultCurrency: currency)
            {
                let suffixInFirst = String(firstBox.text[price.matchedRange.upperBound...])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                let rightBoxes = row.dropFirst().map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }
                let label = ((suffixInFirst.isEmpty ? [] : [suffixInFirst]) + rightBoxes)
                    .filter { !$0.isEmpty }
                    .joined(separator: " ")
                return (price, label)
            }
        }
        if let price = parsePrice(in: combinedText, defaultCurrency: currency) {
            let before = String(combinedText[..<price.matchedRange.lowerBound])
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let after = String(combinedText[price.matchedRange.upperBound...])
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let label = !before.isEmpty ? before : after
            return (price, label)
        }
        return nil
    }

    /// Parses a multi-currency price token (preferring the rightmost valid price in `text`).
    public static func parseRightmostPrice(in text: String, defaultCurrency: String = "USD") -> (
        amountMinor: Int64, currency: String
    )? {
        guard let parsed = parsePrice(in: text, defaultCurrency: defaultCurrency) else { return nil }
        return (parsed.amountMinor, parsed.detectedCurrency ?? defaultCurrency.uppercased())
    }

    private static func isNegativeAdjustmentRow(_ lower: String) -> Bool {
        if matchesKeyword(lower, keyword: "discount") || matchesKeyword(lower, keyword: "refund")
            || matchesKeyword(lower, keyword: "coupon")
        {
            return true
        }
        return matchesKeyword(lower, keyword: "credit") && !matchesKeyword(lower, keyword: "credit card")
    }

    private static func classifyRow(_ text: String) -> RowKind {
        let lower = text.lowercased()
        // Order matters: check subtotal before total, and tax/service/tip before generic total.
        if subtotalKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .subtotal }
        if taxKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .tax }
        if serviceKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .service }
        if tipKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .tip }
        if isNegativeAdjustmentRow(lower) { return .ignored }
        if totalKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .total }
        if ignoredKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .ignored }
        return .item
    }

    private static func matchesKeyword(_ text: String, keyword: String) -> Bool {
        if keyword.unicodeScalars.contains(where: { $0.value > 127 }) {
            return text.contains(keyword)
        }
        let escaped = NSRegularExpression.escapedPattern(for: keyword)
        return text.range(of: "\\b\(escaped)\\b", options: .regularExpression) != nil
    }

    private static func detectCurrencyHints(in text: String) -> [String] {
        var hints: [String] = []
        if text.contains("R$") { hints.append("BRL") }
        if text.contains("CA$") { hints.append("CAD") }
        if text.contains("A$") { hints.append("AUD") }
        if text.contains("€") || text.range(of: "\\bEUR\\b", options: .regularExpression) != nil {
            hints.append("EUR")
        }
        if text.contains("£") || text.range(of: "\\bGBP\\b", options: .regularExpression) != nil {
            hints.append("GBP")
        }
        if text.contains("¥") || text.contains("￥") || text.range(of: "\\bJPY\\b", options: .regularExpression) != nil {
            hints.append("JPY")
        }
        if text.contains("₹") || text.range(of: "\\bINR\\b", options: .regularExpression) != nil {
            hints.append("INR")
        }
        if text.contains("₩") || text.range(of: "\\bKRW\\b", options: .regularExpression) != nil {
            hints.append("KRW")
        }
        if text.contains("₪") || text.range(of: "\\bILS\\b", options: .regularExpression) != nil {
            hints.append("ILS")
        }
        if text.contains("د.ك") || text.range(of: "\\bKWD\\b", options: .regularExpression) != nil {
            hints.append("KWD")
        }
        for code in ["CHF", "VND", "CLP", "ISK", "BHD", "IQD", "JOD", "LYD", "OMR", "TND", "SAR"]
        where text.range(of: "\\b\(code)\\b", options: .regularExpression) != nil {
            hints.append(code)
        }
        if text.contains("$") && !text.contains("R$") && !text.contains("CA$") && !text.contains("A$") {
            hints.append("USD")
        }
        return hints
    }

    private static let currencyTokensPattern =
        "R\\$|CA\\$|A\\$|CHF|د\\.ك|USD|EUR|GBP|JPY|INR|BRL|KRW|VND|CLP|ISK|BHD|IQD|JOD|KWD|LYD|OMR|TND|ILS|SAR|\\$|€|£|¥|￥|₹|₩|₪"
    private static let rawNumberRegex = try? NSRegularExpression(
        pattern: "[0-9]+(?:[.,][0-9]+)*(?:[eE][+-]?[0-9]+)?")
    private static let currencySymbolRegex = try? NSRegularExpression(pattern: currencyTokensPattern)

    private static func isASCIIAlnum(_ ch: Character) -> Bool { ch.isASCII && (ch.isLetter || ch.isNumber) }
    private static func isASCIILetter(_ ch: Character) -> Bool { ch.isASCII && ch.isLetter }
    private static func isHorizontalSpace(_ ch: Character) -> Bool { ch == " " || ch == "\t" || ch == "\u{00A0}" }

    private static func isHorizontalGap(_ text: String, from start: String.Index, to end: String.Index) -> Bool {
        text[start..<end].allSatisfy(isHorizontalSpace)
    }

    private static func hasPrecedingUnaryMinus(text: String, at index: String.Index) -> Bool {
        guard index > text.startIndex else { return false }
        var i = text.index(before: index)
        if text[i] == "-" || text[i] == "\u{2212}" { return true }
        while isHorizontalSpace(text[i]) {
            if i == text.startIndex { return false }
            i = text.index(before: i)
        }
        if text[i] == "\u{2212}" { return true }
        guard text[i] == "-" else { return false }
        // Space-separated ASCII '-' is unary only at start-of-string or after a delimiter.
        if i == text.startIndex { return true }
        var j = text.index(before: i)
        while isHorizontalSpace(text[j]) {
            if j == text.startIndex { return true }
            j = text.index(before: j)
        }
        return ":([,;=".contains(text[j])
    }

    private static func isInvalidPriceContext(
        text: String, fullRange: Range<String.Index>, numRange: Range<String.Index>,
        hasDecimals: Bool, hasExplicitSymbol: Bool
    ) -> Bool {
        if hasPrecedingUnaryMinus(text: text, at: fullRange.lowerBound)
            || hasPrecedingUnaryMinus(text: text, at: numRange.lowerBound)
        {
            return true
        }
        if !hasDecimals && !hasExplicitSymbol {
            if numRange.lowerBound > text.startIndex {
                let prev = text[text.index(before: numRange.lowerBound)]
                if ":/-#".contains(prev) || isASCIIAlnum(prev) { return true }
            }
            if fullRange.upperBound < text.endIndex {
                let next = text[fullRange.upperBound]
                if next == ":" || next == "/" || next == "-" { return true }
            }
        }
        return false
    }

    private static func isValidCurrencyBoundary(text: String, sym: Range<String.Index>) -> Bool {
        if let first = text[sym].first, isASCIILetter(first), sym.lowerBound > text.startIndex,
            isASCIILetter(text[text.index(before: sym.lowerBound)])
        {
            return false
        }
        if let last = text[sym].last, isASCIILetter(last), sym.upperBound < text.endIndex,
            isASCIILetter(text[sym.upperBound])
        {
            return false
        }
        return true
    }

    private static func bindSymbolToLeft(
        text: String, leftNum: Range<String.Index>, sym: Range<String.Index>, rightNum: Range<String.Index>
    ) -> Bool {
        let gluedLeft = leftNum.upperBound == sym.lowerBound
        let gluedRight = sym.upperBound == rightNum.lowerBound
        if gluedLeft && !gluedRight { return true }
        if !gluedLeft && gluedRight { return false }
        let leftHasSep = text[leftNum].contains(".") || text[leftNum].contains(",")
        let rightHasSep = text[rightNum].contains(".") || text[rightNum].contains(",")
        let rightEnd = rightNum.upperBound
        let qty = rightEnd < text.endIndex && (text[rightEnd] == "x" || text[rightEnd] == "X")
        return (leftHasSep && !rightHasSep) || qty
    }

    private static func bindCurrencyTokens(
        text: String, numbers: [Range<String.Index>], symbols: [Range<String.Index>]
    ) -> [(num: Range<String.Index>, pre: Range<String.Index>?, suf: Range<String.Index>?, rejected: Bool)] {
        var prefixes = [Range<String.Index>?](repeating: nil, count: numbers.count)
        var suffixes = [Range<String.Index>?](repeating: nil, count: numbers.count)
        var rejected = [Bool](repeating: false, count: numbers.count)
        // Right-to-left so a middle symbol binds left when the right number already owns a currency.
        for sym in symbols.reversed() {
            let lIdx = numbers.lastIndex { $0.upperBound <= sym.lowerBound }
            let rIdx = numbers.firstIndex { $0.lowerBound >= sym.upperBound }
            let adjL = lIdx.flatMap {
                isHorizontalGap(text, from: numbers[$0].upperBound, to: sym.lowerBound) ? $0 : nil
            }
            let adjR = rIdx.flatMap {
                isHorizontalGap(text, from: sym.upperBound, to: numbers[$0].lowerBound) ? $0 : nil
            }
            guard isValidCurrencyBoundary(text: text, sym: sym) else {
                if let l = adjL, adjR == nil { rejected[l] = true }
                continue
            }
            if let l = adjL, let r = adjR {
                if suffixes[r] != nil || prefixes[r] != nil
                    || bindSymbolToLeft(text: text, leftNum: numbers[l], sym: sym, rightNum: numbers[r])
                {
                    suffixes[l] = sym
                } else {
                    prefixes[r] = sym
                }
            } else if let l = adjL {
                suffixes[l] = sym
            } else if let r = adjR {
                prefixes[r] = sym
            }
        }
        return numbers.indices.map { (numbers[$0], prefixes[$0], suffixes[$0], rejected[$0]) }
    }

    private static func parsePrice(in text: String, defaultCurrency: String) -> ParsedPrice? {
        guard let numRegex = rawNumberRegex, let symRegex = currencySymbolRegex else { return nil }
        let nsRange = NSRange(text.startIndex..., in: text)
        let numbers = numRegex.matches(in: text, range: nsRange).compactMap { Range($0.range, in: text) }
        guard !numbers.isEmpty else { return nil }
        let symbols = symRegex.matches(in: text, range: nsRange).compactMap { Range($0.range, in: text) }
        for token in bindCurrencyTokens(text: text, numbers: numbers, symbols: symbols).reversed() {
            let numberRaw = String(text[token.num])
            if numberRaw.contains("e") || numberRaw.contains("E") || token.rejected { continue }
            let fullStart = token.pre?.lowerBound ?? token.num.lowerBound
            let fullEnd = token.suf?.upperBound ?? token.num.upperBound
            let fullRange = fullStart..<fullEnd
            if token.suf == nil, fullRange.upperBound < text.endIndex {
                let nextChar = text[fullRange.upperBound]
                if nextChar == "%" || isASCIIAlnum(nextChar) { continue }
            }
            let currency =
                currencyFromSymbol(token.pre.map { String(text[$0]) })
                ?? currencyFromSymbol(token.suf.map { String(text[$0]) })
            let effectiveCurrency = currency ?? defaultCurrency.uppercased()
            let hasExplicitSymbol = currency != nil
            let hasDecimals = hasDecimalTail(numberRaw)
            if !hasDecimals {
                let isZero = TabSplitCurrency.minorExponent(for: effectiveCurrency) == 0
                if isZero ? (!hasExplicitSymbol && numberRaw.count < 2) : !hasExplicitSymbol { continue }
            }
            if isInvalidPriceContext(
                text: text, fullRange: fullRange, numRange: token.num,
                hasDecimals: hasDecimals, hasExplicitSymbol: hasExplicitSymbol)
            {
                continue
            }
            guard let minor = parseNumberToMinor(numberRaw, currency: effectiveCurrency) else { continue }
            return ParsedPrice(amountMinor: minor, detectedCurrency: currency, matchedRange: fullRange)
        }
        return nil
    }

    private static func currencyFromSymbol(_ token: String?) -> String? {
        guard let token else { return nil }
        switch token {
        case "R$", "BRL": return "BRL"
        case "CA$": return "CAD"
        case "A$": return "AUD"
        case "$", "USD": return "USD"
        case "€", "EUR": return "EUR"
        case "£", "GBP": return "GBP"
        case "¥", "￥", "JPY": return "JPY"
        case "₹", "INR": return "INR"
        case "₩", "KRW": return "KRW"
        case "₪", "ILS": return "ILS"
        case "د.ك", "KWD": return "KWD"
        case "CHF", "VND", "CLP", "ISK", "BHD", "IQD", "JOD", "LYD", "OMR", "TND", "SAR":
            return token
        default: return nil
        }
    }

    private static func hasDecimalTail(_ raw: String) -> Bool {
        raw.range(of: "[.,][0-9]+$", options: .regularExpression) != nil
    }

    private static func parseNumberToMinor(_ raw: String, currency: String) -> Int64? {
        TabSplitCurrency.parseDecimalToMinor(raw, currency: currency, allowRounding: true, allowZero: false)
    }

    private static func cleanItemLabel(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(.punctuationCharacters))
        guard !trimmed.isEmpty, trimmed.rangeOfCharacter(from: .letters) != nil else { return "" }
        return trimmed
    }

    private static func extractLeadingQuantity(_ label: String) -> (Int, String) {
        let pattern = "^([0-9]{1,2})\\s*[xX×]?\\s+(.+)$"
        guard let regex = try? NSRegularExpression(pattern: pattern),
            let match = regex.firstMatch(in: label, range: NSRange(label.startIndex..., in: label)),
            let qtyRange = Range(match.range(at: 1), in: label),
            let restRange = Range(match.range(at: 2), in: label),
            let qty = Int(label[qtyRange]), (1...99).contains(qty)
        else {
            return (1, label)
        }
        return (qty, String(label[restRange]).trimmingCharacters(in: .whitespacesAndNewlines))
    }
}

/// Per-participant component breakdown for an itemized receipt split.
public struct ReceiptSplitParticipantBreakdown: Equatable, Hashable, Sendable {
    public let itemSubtotalMinor: Int64
    public let taxMinor: Int64
    public let tipMinor: Int64
    public let serviceMinor: Int64
    public let totalMinor: Int64

    public init(
        itemSubtotalMinor: Int64,
        taxMinor: Int64,
        tipMinor: Int64,
        serviceMinor: Int64,
        totalMinor: Int64
    ) {
        self.itemSubtotalMinor = itemSubtotalMinor
        self.taxMinor = taxMinor
        self.tipMinor = tipMinor
        self.serviceMinor = serviceMinor
        self.totalMinor = totalMinor
    }
}

/// Exact penny-balanced split math for Equal, Shares/Custom, and Itemized Receipt modes.
public enum TabSplitCalculator: Sendable {
    private static func scalarSort(_ lhs: String, _ rhs: String) -> Bool {
        lhs.unicodeScalars.lexicographicallyPrecedes(rhs.unicodeScalars)
    }

    /// Splits `totalMinor` equally across `participantIDs` with exact penny balance.
    /// Remainder pennies go to `remainderRecipientID` first (if present), then deterministically sorted IDs.
    public static func splitEqual(
        totalMinor: Int64,
        participantIDs: [String],
        remainderRecipientID: String? = nil
    ) -> [String: Int64] {
        let unique = Array(Set(participantIDs.map { $0.lowercased() })).sorted(by: scalarSort)
        guard totalMinor > 0, !unique.isEmpty else { return [:] }
        let count = Int64(unique.count)
        let base = totalMinor / count
        let remainder = Int(totalMinor % count)

        var orderedForRemainder = unique
        if let preferred = remainderRecipientID?.lowercased(), let idx = orderedForRemainder.firstIndex(of: preferred) {
            orderedForRemainder.remove(at: idx)
            orderedForRemainder.insert(preferred, at: 0)
        }

        var result: [String: Int64] = [:]
        for id in unique {
            result[id] = base
        }
        for i in 0..<remainder {
            result[orderedForRemainder[i], default: 0] += 1
        }
        return result
    }

    /// Splits `totalMinor` proportionally by positive integer weights using exact Largest Remainder
    /// (Hamilton) arithmetic, summing duplicate case-insensitive keys and breaking ties by ascending lowercase scalar ID.
    public static func splitByIntegerWeights(totalMinor: Int64, weights: [String: Int64]) -> [String: Int64] {
        var merged: [String: UInt64] = [:]
        for (key, val) in weights where val > 0 {
            let norm = key.lowercased()
            let (next, overflow) = merged[norm, default: 0].addingReportingOverflow(UInt64(val))
            guard !overflow else { return [:] }
            merged[norm] = next
        }
        let positive = merged.sorted { scalarSort($0.key, $1.key) }
        guard totalMinor > 0, totalMinor <= TabSplitCurrency.maxAmountMinor, !positive.isEmpty else { return [:] }
        var totalWeight: UInt64 = 0
        for (_, weight) in positive {
            let (next, overflow) = totalWeight.addingReportingOverflow(weight)
            guard !overflow else { return [:] }
            totalWeight = next
        }
        guard totalWeight > 0 else { return [:] }
        let totalU64 = UInt64(totalMinor)
        var floors: [(id: String, floorVal: Int64, remainder: UInt64)] = []
        var sumFloors: Int64 = 0
        for (id, weight) in positive {
            let (high, low) = totalU64.multipliedFullWidth(by: weight)
            let (q, rem) = totalWeight.dividingFullWidth((high: high, low: low))
            guard let floorVal = Int64(exactly: q) else { return [:] }
            let (nextSum, overflow) = sumFloors.addingReportingOverflow(floorVal)
            guard !overflow else { return [:] }
            sumFloors = nextSum
            floors.append((id, floorVal, rem))
        }
        let remaining = Int(min(max(0, totalMinor - sumFloors), Int64(floors.count)))
        let byRemainder = floors.sorted {
            $0.remainder != $1.remainder ? $0.remainder > $1.remainder : scalarSort($0.id, $1.id)
        }
        var result = Dictionary(uniqueKeysWithValues: floors.map { ($0.id, $0.floorVal) })
        for i in 0..<min(remaining, byRemainder.count) { result[byRemainder[i].id, default: 0] += 1 }
        return result
    }

    /// Splits `totalMinor` proportionally by positive weights using the Largest Remainder (Hamilton) method,
    /// summing duplicate case-insensitive keys.
    public static func splitByWeights(totalMinor: Int64, weights: [String: Double]) -> [String: Int64] {
        var merged: [String: Double] = [:]
        for (key, val) in weights where val.isFinite && val > 0 {
            let norm = key.lowercased()
            let next = merged[norm, default: 0.0] + val
            guard next.isFinite else { return [:] }
            merged[norm] = next
        }
        let positive = merged.sorted { scalarSort($0.key, $1.key) }
        let totalWeight = positive.reduce(0.0) { $0 + $1.value }
        guard totalMinor > 0, totalMinor <= TabSplitCurrency.maxAmountMinor, totalWeight.isFinite, totalWeight > 0
        else { return [:] }
        var floors: [(id: String, floorVal: Int64, remainder: Double)] = []
        var sumFloors: Int64 = 0
        for (id, weight) in positive {
            let ratio = weight / totalWeight
            let exact = Double(totalMinor) * ratio
            guard ratio.isFinite, exact.isFinite, exact >= 0, let floorVal = Int64(exactly: floor(exact))
            else { return [:] }
            let (nextSum, overflow) = sumFloors.addingReportingOverflow(floorVal)
            guard !overflow else { return [:] }
            sumFloors = nextSum
            floors.append((id, floorVal, exact - Double(floorVal)))
        }
        let remaining = Int(min(max(0, totalMinor - sumFloors), Int64(floors.count)))
        let byRemainder = floors.sorted {
            abs($0.remainder - $1.remainder) > 1e-12 ? $0.remainder > $1.remainder : scalarSort($0.id, $1.id)
        }
        var result = Dictionary(uniqueKeysWithValues: floors.map { ($0.id, $0.floorVal) })
        for i in 0..<min(remaining, byRemainder.count) { result[byRemainder[i].id, default: 0] += 1 }
        return result
    }

    /// Splits itemized receipt claims across participants, distributing `taxMinor`, `tipMinor`, and
    /// `serviceMinor` separately using exact Hamilton largest-remainder arithmetic with ascending
    /// lowercase participant ID tie-breaks.
    public static func splitReceiptDetailed(
        items: [ReceiptLineItem],
        claimsByItemID: [String: Set<String>],
        taxMinor: Int64,
        tipMinor: Int64,
        serviceMinor: Int64 = 0,
        creditorID: String? = nil
    ) -> [String: ReceiptSplitParticipantBreakdown] {
        var subtotals: [String: Int64] = [:]
        for item in items where item.amountMinor > 0 {
            let claimants = Array(claimsByItemID[item.id] ?? []).map { $0.lowercased() }.sorted(by: scalarSort)
            guard !claimants.isEmpty else { continue }
            let itemShares = splitEqual(
                totalMinor: item.amountMinor,
                participantIDs: claimants,
                remainderRecipientID: creditorID
            )
            for (person, share) in itemShares {
                let (next, overflow) = subtotals[person, default: 0].addingReportingOverflow(share)
                guard !overflow, next <= TabSplitCurrency.maxAmountMinor else { return [:] }
                subtotals[person] = next
            }
        }
        guard !subtotals.isEmpty else { return [:] }

        let taxShares = taxMinor > 0 ? splitByIntegerWeights(totalMinor: taxMinor, weights: subtotals) : [:]
        let tipShares = tipMinor > 0 ? splitByIntegerWeights(totalMinor: tipMinor, weights: subtotals) : [:]
        let serviceShares = serviceMinor > 0 ? splitByIntegerWeights(totalMinor: serviceMinor, weights: subtotals) : [:]

        var breakdown: [String: ReceiptSplitParticipantBreakdown] = [:]
        for (person, subtotal) in subtotals {
            let tax = taxShares[person] ?? 0
            let tip = tipShares[person] ?? 0
            let service = serviceShares[person] ?? 0
            let total = subtotal + tax + tip + service
            breakdown[person] = ReceiptSplitParticipantBreakdown(
                itemSubtotalMinor: subtotal,
                taxMinor: tax,
                tipMinor: tip,
                serviceMinor: service,
                totalMinor: total
            )
        }
        return breakdown
    }

    /// Splits itemized receipt claims across participants, distributing `taxMinor`, `tipMinor`, and
    /// `serviceMinor` proportionally to each person's claimed item subtotal with exact penny conservation.
    public static func splitReceipt(
        items: [ReceiptLineItem],
        claimsByItemID: [String: Set<String>],
        taxMinor: Int64,
        tipMinor: Int64,
        serviceMinor: Int64 = 0,
        creditorID: String? = nil
    ) -> [String: Int64] {
        splitReceiptDetailed(
            items: items,
            claimsByItemID: claimsByItemID,
            taxMinor: taxMinor,
            tipMinor: tipMinor,
            serviceMinor: serviceMinor,
            creditorID: creditorID
        ).mapValues(\.totalMinor)
    }
}

public enum TabSplitMode: String, Codable, Equatable, Hashable, CaseIterable, Identifiable, Sendable {
    case equal = "equal"
    case custom = "custom"
    case receipt = "receipt"

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .equal: return "Equal"
        case .custom: return "Custom"
        case .receipt: return "Receipt"
        }
    }
}

public enum TabSplitSettlementStatus: String, Codable, Equatable, Hashable, Sendable {
    case unpaid = "unpaid"
    case claimedPaid = "claimed_paid"
    case confirmed = "confirmed"
}

/// Decoded view of a `VipiCollabObject` with `kind == .tabSplit`.
public struct TabSplitViewModel: Equatable, Sendable {
    public let splitID: String
    public let groupID: String?
    public let title: String
    public let currency: String
    public let totalMinor: Int64
    public let creditorID: String
    public let mode: TabSplitMode
    public let sharesMinor: [String: Int64]
    public let creditorRails: [PaymentRail]
    public let statusByParticipant: [String: TabSplitSettlementStatus]
    public let claimedRailByParticipant: [String: String]

    /// Non-creditor participants who owe a positive amount.
    public var debtorIDs: [String] {
        sharesMinor
            .filter { $0.key != creditorID && $0.value > 0 }
            .keys
            .sorted()
    }

    public var settledDebtorCount: Int {
        debtorIDs.filter { statusByParticipant[$0] == .confirmed }.count
    }

    public var totalDebtorCount: Int {
        debtorIDs.count
    }

    public var progressSummary: String {
        "\(settledDebtorCount) of \(totalDebtorCount) settled"
    }
}

/// Encodes and decodes `kind = "tab_split"` objects over the unified `VipiCollab` CRDT spine.
public enum TabSplitCollabCodec: Sendable {
    public static func makeCreatePayload(
        splitID: UUID = UUID(),
        groupID: UUID? = nil,
        title: String,
        currency: String,
        totalMinor: Int64,
        creditorID: UUID,
        mode: TabSplitMode,
        sharesMinor: [String: Int64],
        creditorRails: [PaymentRail],
        receiptItems: [ReceiptLineItem] = [],
        nowMs: Int64
    ) -> VipiCollabPayload {
        let creditorKey = creditorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: creditorKey).rawValue
        let cleanCurrency = PaymentHandleValidator.normalizeCurrency(currency) ?? "USD"
        let cleanTitle = String(
            title.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }
        ).trimmingCharacters(in: .whitespacesAndNewlines)
        let finalTitle = cleanTitle.isEmpty ? "Tab split" : String(cleanTitle.prefix(120))

        let clampedTotal = min(max(0, totalMinor), TabSplitCurrency.maxAmountMinor)
        var fields: [String: CollabRegister] = [
            "currency": CollabRegister(v: .string(cleanCurrency), hlc: hlc),
            "total_minor": CollabRegister(v: .int(clampedTotal), hlc: hlc),
            "creditor_id": CollabRegister(v: .string(creditorKey), hlc: hlc),
            "mode": CollabRegister(v: .string(mode.rawValue), hlc: hlc)
        ]
        if let groupID {
            fields["group_id"] = CollabRegister(v: .string(groupID.uuidString.lowercased()), hlc: hlc)
        }

        var shareObjects: [String: CollabJsonValue] = [:]
        for (participantID, share) in sharesMinor where share > 0 {
            shareObjects[participantID.lowercased()] = .int(share)
        }
        fields["shares_minor"] = CollabRegister(v: .object(shareObjects), hlc: hlc)

        let validRails = creditorRails.compactMap { $0.validated() }
        if !validRails.isEmpty {
            let railJson: [CollabJsonValue] = validRails.map { rail in
                .object([
                    "kind": .string(rail.kind.rawValue),
                    "handle": .string(rail.handle),
                    "currency": .string(rail.currency),
                    "priority": .int(Int64(rail.priority))
                ])
            }
            fields["creditor_rails"] = CollabRegister(v: .array(railJson), hlc: hlc)
        }

        var items: [String: CollabItem] = [:]
        var prevRank: String?
        // Cross-platform parity with Android `TabSplitCollabCodec`: encode per-participant shares as
        // `share:<participant_id>` CRDT items so Android & iOS share identical tab_split wire records.
        for participantKey in sharesMinor.keys.map({ $0.lowercased() }).sorted() {
            guard let share = sharesMinor[participantKey] ?? sharesMinor[participantKey.uppercased()], share > 0 else {
                continue
            }
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            items["share:\(participantKey)"] = CollabItem(
                rank: rank,
                deleted: false,
                hlc: hlc,
                data: [
                    "participant_id": .string(participantKey),
                    "amount_minor": .int(share)
                ]
            )
        }
        for line in receiptItems where line.amountMinor > 0 {
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            items["receipt:\(line.id)"] = CollabItem(
                rank: rank,
                deleted: false,
                hlc: hlc,
                data: [
                    "label": .string(line.label),
                    "amount_minor": .int(line.amountMinor),
                    "quantity": .int(Int64(line.quantity))
                ]
            )
        }

        return VipiCollabReducer.makePayload(
            id: splitID.uuidString.lowercased(),
            kind: .tabSplit,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: items,
            actorState: [:]
        )
    }

    public static func makeDebtorMarkSentPatch(
        splitID: String,
        groupID: String? = nil,
        debtorID: UUID,
        railKind: String?,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let debtorKey = debtorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: debtorKey
        ).rawValue
        var actorEntries: [String: CollabRegister] = [
            "payment_status": CollabRegister(v: .string(TabSplitSettlementStatus.claimedPaid.rawValue), hlc: hlc),
            "paid_at_ms": CollabRegister(v: .int(nowMs), hlc: hlc)
        ]
        if let railKind, !railKind.isEmpty {
            actorEntries["rail"] = CollabRegister(v: .string(railKind), hlc: hlc)
        }
        var fields: [String: CollabRegister] = [:]
        if let groupID, UUID(uuidString: groupID) != nil {
            fields["group_id"] = CollabRegister(v: .string(groupID.lowercased()), hlc: hlc)
        }
        return VipiCollabReducer.makePayload(
            id: splitID.lowercased(),
            kind: .tabSplit,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: fields,
            items: [:],
            actorState: [debtorKey: actorEntries]
        )
    }

    public static func makeCreditorConfirmPaidPatch(
        splitID: String,
        groupID: String? = nil,
        creditorID: UUID,
        debtorID: String,
        confirmed: Bool = true,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let creditorKey = creditorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: creditorKey
        ).rawValue
        let value = confirmed ? TabSplitSettlementStatus.confirmed.rawValue : TabSplitSettlementStatus.unpaid.rawValue
        let key = "confirmed_\(debtorID.lowercased())"
        var fields: [String: CollabRegister] = [:]
        if let groupID, UUID(uuidString: groupID) != nil {
            fields["group_id"] = CollabRegister(v: .string(groupID.lowercased()), hlc: hlc)
        }
        return VipiCollabReducer.makePayload(
            id: splitID.lowercased(),
            kind: .tabSplit,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: fields,
            items: [:],
            actorState: [creditorKey: [key: CollabRegister(v: .string(value), hlc: hlc)]]
        )
    }

    public static func fallbackSummaryText(
        title: String,
        totalMinor: Int64,
        currency: String,
        debtorCount: Int
    ) -> String {
        let formatted = TabSplitCurrency.format(minor: totalMinor, currency: currency)
        return "Tab split: \(title) · \(formatted) · 0 of \(debtorCount) settled"
    }

    public static func parseState(from object: VipiCollabObject) -> TabSplitViewModel? {
        guard object.kind == .tabSplit,
            let creditorID = object.fields["creditor_id"]?.v.stringValue?.lowercased(),
            let rawCurrency = object.fields["currency"]?.v.stringValue,
            let currency = PaymentHandleValidator.normalizeCurrency(rawCurrency),
            let totalMinor = object.fields["total_minor"]?.v.intValue,
            totalMinor > 0, totalMinor <= TabSplitCurrency.maxAmountMinor
        else { return nil }
        let groupID = object.fields["group_id"]?.v.stringValue?.lowercased()
        let modeRaw = object.fields["mode"]?.v.stringValue ?? TabSplitMode.equal.rawValue
        let mode = TabSplitMode(rawValue: modeRaw) ?? .equal
        var sharesMinor: [String: Int64] = [:]
        for (itemID, item) in object.orderedActiveItems() where itemID.hasPrefix("share:") {
            if let pid = item.data["participant_id"]?.stringValue?.lowercased(),
                let amount = item.data["amount_minor"]?.intValue,
                amount > 0, amount <= TabSplitCurrency.maxAmountMinor
            {
                sharesMinor[pid] = amount
            }
        }
        if sharesMinor.isEmpty, let shareObj = object.fields["shares_minor"]?.v.objectValue {
            for (k, v) in shareObj {
                if let amount = v.intValue, amount > 0, amount <= TabSplitCurrency.maxAmountMinor {
                    sharesMinor[k.lowercased()] = amount
                }
            }
        }
        var creditorRails: [PaymentRail] = []
        if let railList = object.fields["creditor_rails"]?.v.arrayValue {
            for entry in railList {
                guard let dict = entry.objectValue,
                    let kindRaw = dict["kind"]?.stringValue,
                    let kind = PaymentRailKind(rawValue: kindRaw),
                    let handle = dict["handle"]?.stringValue,
                    let railCur = dict["currency"]?.stringValue,
                    let priority = dict["priority"]?.intValue,
                    let validated = PaymentRail(
                        kind: kind, handle: handle, currency: railCur, priority: Int(clamping: priority)
                    ).validated()
                else { continue }
                creditorRails.append(validated)
            }
        }

        let creditorActorState = object.actorState[creditorID] ?? [:]
        var statusMap: [String: TabSplitSettlementStatus] = [:]
        var railMap: [String: String] = [:]

        for participantID in sharesMinor.keys {
            if participantID == creditorID {
                statusMap[participantID] = .confirmed
                continue
            }
            let creditorConfirmed =
                creditorActorState["confirmed_\(participantID)"]?.v.stringValue
                ?? creditorActorState["settled_\(participantID)"]?.v.stringValue
            let debtorClaim =
                object.actorState[participantID]?["payment_status"]?.v.stringValue
                ?? object.actorState[participantID]?["status"]?.v.stringValue
            if creditorConfirmed == TabSplitSettlementStatus.confirmed.rawValue {
                statusMap[participantID] = .confirmed
            } else if debtorClaim == TabSplitSettlementStatus.claimedPaid.rawValue {
                statusMap[participantID] = .claimedPaid
            } else {
                statusMap[participantID] = .unpaid
            }
            if let rail = object.actorState[participantID]?["rail"]?.v.stringValue {
                railMap[participantID] = rail
            }
        }

        return TabSplitViewModel(
            splitID: object.id,
            groupID: groupID,
            title: object.title ?? "Tab split",
            currency: currency,
            totalMinor: totalMinor,
            creditorID: creditorID,
            mode: mode,
            sharesMinor: sharesMinor,
            creditorRails: creditorRails,
            statusByParticipant: statusMap,
            claimedRailByParticipant: railMap
        )
    }
}
