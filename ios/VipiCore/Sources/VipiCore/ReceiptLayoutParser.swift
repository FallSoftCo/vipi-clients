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
    public let totalMinor: Int64?
    public let hasReceiptAnchor: Bool
    public let priceRowCount: Int

    public init(
        currency: String,
        items: [ReceiptLineItem],
        subtotalMinor: Int64?,
        taxMinor: Int64,
        tipMinor: Int64,
        totalMinor: Int64?,
        hasReceiptAnchor: Bool,
        priceRowCount: Int
    ) {
        self.currency = currency
        self.items = items
        self.subtotalMinor = subtotalMinor
        self.taxMinor = taxMinor
        self.tipMinor = tipMinor
        self.totalMinor = totalMinor
        self.hasReceiptAnchor = hasReceiptAnchor
        self.priceRowCount = priceRowCount
    }

    /// True when OCR detected at least 2 receipt prices AND a subtotal/tax/tip/total anchor.
    public var isReceipt: Bool {
        priceRowCount >= 2 && hasReceiptAnchor
    }

    public var computedItemsSumMinor: Int64 {
        items.reduce(0) { $0 + $1.amountMinor }
    }

    public var effectiveTotalMinor: Int64 {
        if let totalMinor, totalMinor > 0 {
            return totalMinor
        }
        return computedItemsSumMinor + taxMinor + tipMinor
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
        case tip
        case total
        case ignored
    }

    private struct ParsedPrice {
        let amountMinor: Int64
        let detectedCurrency: String?
        let matchedRange: Range<String.Index>
    }

    private static let subtotalKeywords = [
        "subtotal", "sub-total", "sub total", "sous-total", "zwischensumme", "subtotale", "小計"
    ]
    private static let taxKeywords = [
        "sales tax", "tax", "vat", "iva", "tva", "gst", "hst", "mwst", "消費税", "税", "부가세"
    ]
    private static let tipKeywords = [
        "tip", "gratuity", "service charge", "service fee", "service", "propina", "servicio", "serviço", "coperto",
        "奉仕料"
    ]
    private static let totalKeywords = [
        "grand total", "amount due", "balance due", "total due", "total", "合計", "お会計", "합계", "importe",
        "totale", "gesamt"
    ]
    private static let ignoredKeywords = [
        "visa", "mastercard", "amex", "discover", "apple pay", "change", "cash tendered", "tendered",
        "card", "auth code", "approval", "merchant", "terminal", "thank you", "receipt #"
    ]

    /// Parses spatial OCR lines into structured receipt items, tax, tip, total, and currency.
    public static func parse(lines: [OcrLineInput], fallbackCurrency: String = "USD") -> ReceiptParseResult {
        let nonEmpty = lines.filter { !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        guard !nonEmpty.isEmpty else {
            return ReceiptParseResult(
                currency: fallbackCurrency.uppercased(),
                items: [],
                subtotalMinor: nil,
                taxMinor: 0,
                tipMinor: 0,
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

        // 4. Second pass: classify each row and extract rightmost price + left label.
        var items: [ReceiptLineItem] = []
        var subtotalMinor: Int64?
        var taxMinor: Int64 = 0
        var tipMinor: Int64 = 0
        var totalMinor: Int64?
        var hasAnchor = false
        var priceRows = 0

        for (rowIndex, row) in rows.enumerated() {
            let combinedText = row.map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            let rowKind = classifyRow(combinedText)
            if rowKind == .subtotal || rowKind == .tax || rowKind == .tip || rowKind == .total {
                hasAnchor = true
            }

            // Try rightmost box first; fall back to extracting trailing price from combined text.
            var extractedPrice: ParsedPrice?
            var labelText: String = ""
            if row.count >= 2,
                let lastBox = row.last,
                let price = parsePrice(in: lastBox.text, defaultCurrency: detectedCurrency)
            {
                extractedPrice = price
                let prefixInLast = String(lastBox.text[..<price.matchedRange.lowerBound])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                let leftBoxes = row.dropLast().map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }
                labelText = (leftBoxes + (prefixInLast.isEmpty ? [] : [prefixInLast]))
                    .filter { !$0.isEmpty }
                    .joined(separator: " ")
            } else if let price = parsePrice(in: combinedText, defaultCurrency: detectedCurrency) {
                extractedPrice = price
                labelText = String(combinedText[..<price.matchedRange.lowerBound])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
            }

            guard let price = extractedPrice, price.amountMinor > 0 else { continue }
            priceRows += 1

            let finalKind = classifyRow(labelText.isEmpty ? combinedText : labelText)
            if finalKind == .subtotal || finalKind == .tax || finalKind == .tip || finalKind == .total {
                hasAnchor = true
            }

            switch finalKind {
            case .subtotal:
                subtotalMinor = price.amountMinor
            case .tax:
                taxMinor += price.amountMinor
            case .tip:
                tipMinor += price.amountMinor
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
            totalMinor: totalMinor,
            hasReceiptAnchor: hasAnchor,
            priceRowCount: priceRows
        )
    }

    /// Parses a multi-currency price token (preferring the rightmost valid price in `text`).
    public static func parseRightmostPrice(in text: String, defaultCurrency: String = "USD") -> (
        amountMinor: Int64, currency: String
    )? {
        guard let parsed = parsePrice(in: text, defaultCurrency: defaultCurrency) else { return nil }
        return (parsed.amountMinor, parsed.detectedCurrency ?? defaultCurrency.uppercased())
    }

    private static func classifyRow(_ text: String) -> RowKind {
        let lower = text.lowercased()
        // Order matters: check subtotal before total, and tax/tip before generic total.
        if subtotalKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .subtotal }
        if taxKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .tax }
        if tipKeywords.contains(where: { matchesKeyword(lower, keyword: $0) }) { return .tip }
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
        if text.range(of: "\\bCHF\\b", options: .regularExpression) != nil {
            hints.append("CHF")
        }
        if text.contains("$") && !text.contains("R$") {
            hints.append("USD")
        }
        return hints
    }

    private static func parsePrice(in text: String, defaultCurrency: String) -> ParsedPrice? {
        // Matches optional currency prefix/suffix with US decimals (`14.50`), European decimals (`14,50`),
        // thousand-grouped decimals (`1,250.00` or `1.250,00`), thousand-grouped integers (`¥1,280`),
        // or plain integers when paired with a currency symbol or zero-decimal currency (`$5`, `¥680`).
        let pattern =
            "(?:(R\\$|CHF|\\$|€|£|¥|￥|₹|₩)\\s*)?([0-9]{1,3}(?:[.,][0-9]{3})+(?:[.,][0-9]{2})?|[0-9]+[.,][0-9]{2}|[0-9]{1,7})(?:\\s*(€|£|¥|￥|₹|₩|CHF|USD|EUR|GBP|JPY|INR|BRL|KRW))?"
        guard let regex = try? NSRegularExpression(pattern: pattern, options: []) else { return nil }
        let nsRange = NSRange(text.startIndex..., in: text)
        let matches = regex.matches(in: text, options: [], range: nsRange)

        for match in matches.reversed() {
            guard let fullRange = Range(match.range, in: text),
                let numRange = Range(match.range(at: 2), in: text)
            else { continue }
            let prefixSym = Range(match.range(at: 1), in: text).map { String(text[$0]) }
            let suffixSym = Range(match.range(at: 3), in: text).map { String(text[$0]) }
            let numberRaw = String(text[numRange])

            let currency = currencyFromSymbol(prefixSym) ?? currencyFromSymbol(suffixSym)
            let effectiveCurrency = currency ?? defaultCurrency.uppercased()
            let hasExplicitSymbol = currency != nil
            let hasDecimals = hasDecimalTail(numberRaw)
            let isZeroDecimal = TabSplitCurrency.minorExponent(for: effectiveCurrency) == 0

            // Reject bare integers unless currency is zero-decimal (`¥680`, `₩12000`) or an explicit symbol is present.
            if !hasDecimals {
                if isZeroDecimal {
                    if !hasExplicitSymbol && numberRaw.count < 2 { continue }
                } else if !hasExplicitSymbol {
                    continue
                }
            }

            // Avoid matching date/time fragments like `12:30` or `2026`.
            if !hasDecimals && !hasExplicitSymbol,
                fullRange.lowerBound > text.startIndex
            {
                let prevChar = text[text.index(before: fullRange.lowerBound)]
                if prevChar == ":" || prevChar == "/" || prevChar == "-" || prevChar == "#" {
                    continue
                }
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
        case "$", "USD": return "USD"
        case "€", "EUR": return "EUR"
        case "£", "GBP": return "GBP"
        case "¥", "￥", "JPY": return "JPY"
        case "₹", "INR": return "INR"
        case "₩", "KRW": return "KRW"
        case "CHF": return "CHF"
        default: return nil
        }
    }

    private static func hasDecimalTail(_ raw: String) -> Bool {
        raw.range(of: "[.,][0-9]{2}$", options: .regularExpression) != nil
    }

    private static func parseNumberToMinor(_ raw: String, currency: String) -> Int64? {
        let exponent = TabSplitCurrency.minorExponent(for: currency)
        if exponent == 0 {
            let cleaned = raw.replacingOccurrences(of: ",", with: "").replacingOccurrences(of: ".", with: "")
            return Int64(cleaned)
        }
        // Determine whether `.` or `,` is the decimal separator.
        let lastDot = raw.lastIndex(of: ".")
        let lastComma = raw.lastIndex(of: ",")
        let normalized: String
        if let lastComma, lastDot == nil || lastComma > lastDot! {
            let tailLen = raw.distance(from: raw.index(after: lastComma), to: raw.endIndex)
            if tailLen == 2 {
                let integerPart = raw[..<lastComma].replacingOccurrences(of: ".", with: "").replacingOccurrences(
                    of: ",", with: "")
                let fracPart = raw[raw.index(after: lastComma)...]
                normalized = "\(integerPart).\(fracPart)"
            } else {
                normalized = raw.replacingOccurrences(of: ",", with: "")
            }
        } else if let lastDot {
            let tailLen = raw.distance(from: raw.index(after: lastDot), to: raw.endIndex)
            if tailLen == 2 {
                let integerPart = raw[..<lastDot].replacingOccurrences(of: ",", with: "").replacingOccurrences(
                    of: ".", with: "")
                let fracPart = raw[raw.index(after: lastDot)...]
                normalized = "\(integerPart).\(fracPart)"
            } else {
                normalized = raw.replacingOccurrences(of: ".", with: "")
            }
        } else {
            normalized = raw
        }
        guard let value = Double(normalized), value.isFinite, value > 0, value <= 10_000_000 else { return nil }
        return Int64((value * 100.0).rounded())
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

/// Exact penny-balanced split math for Equal, Shares/Custom, and Itemized Receipt modes.
public enum TabSplitCalculator: Sendable {
    /// Splits `totalMinor` equally across `participantIDs` with exact penny balance.
    /// Remainder pennies go to `remainderRecipientID` first (if present), then deterministically sorted IDs.
    public static func splitEqual(
        totalMinor: Int64,
        participantIDs: [String],
        remainderRecipientID: String? = nil
    ) -> [String: Int64] {
        let unique = Array(Set(participantIDs.map { $0.lowercased() })).sorted()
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

    /// Splits `totalMinor` proportionally by positive weights using the Largest Remainder (Hamilton) method.
    public static func splitByWeights(totalMinor: Int64, weights: [String: Double]) -> [String: Int64] {
        let positive = weights.compactMap { key, val -> (id: String, weight: Double)? in
            guard val.isFinite, val > 0 else { return nil }
            return (key.lowercased(), val)
        }.sorted { $0.id < $1.id }
        let totalWeight = positive.reduce(0.0) { $0 + $1.weight }
        guard totalMinor > 0, totalMinor <= TabSplitCurrency.maxAmountMinor,
            totalWeight.isFinite, totalWeight > 0
        else { return [:] }

        var floors: [(id: String, floorVal: Int64, remainder: Double)] = []
        var sumFloors: Int64 = 0
        for entry in positive {
            let ratio = entry.weight / totalWeight
            let exact = Double(totalMinor) * ratio
            guard ratio.isFinite, exact.isFinite, exact >= 0,
                let floorVal = Int64(exactly: floor(exact))
            else { return [:] }
            let (nextSum, overflow) = sumFloors.addingReportingOverflow(floorVal)
            guard !overflow else { return [:] }
            sumFloors = nextSum
            floors.append((entry.id, floorVal, exact - Double(floorVal)))
        }

        let remaining64 = max(0, totalMinor - sumFloors)
        let remaining = Int(min(remaining64, Int64(floors.count)))
        let byRemainder = floors.sorted { lhs, rhs in
            if abs(lhs.remainder - rhs.remainder) > 1e-12 {
                return lhs.remainder > rhs.remainder
            }
            return lhs.id < rhs.id
        }

        var result: [String: Int64] = [:]
        for entry in floors {
            result[entry.id] = entry.floorVal
        }
        for i in 0..<min(remaining, byRemainder.count) {
            result[byRemainder[i].id, default: 0] += 1
        }
        return result
    }

    /// Splits itemized receipt claims across participants, distributing `taxMinor` and `tipMinor`
    /// proportionally to each person's claimed item subtotal with exact penny conservation.
    public static func splitReceipt(
        items: [ReceiptLineItem],
        claimsByItemID: [String: Set<String>],
        taxMinor: Int64,
        tipMinor: Int64,
        creditorID: String? = nil
    ) -> [String: Int64] {
        var preTaxSubtotals: [String: Int64] = [:]
        for item in items where item.amountMinor > 0 {
            let claimants = Array(claimsByItemID[item.id] ?? []).map { $0.lowercased() }.sorted()
            guard !claimants.isEmpty else { continue }
            let itemShares = splitEqual(
                totalMinor: item.amountMinor,
                participantIDs: claimants,
                remainderRecipientID: creditorID
            )
            for (person, share) in itemShares {
                preTaxSubtotals[person, default: 0] += share
            }
        }
        guard !preTaxSubtotals.isEmpty else { return [:] }

        let weights = preTaxSubtotals.mapValues { Double($0) }
        let extraMinor = max(0, taxMinor) + max(0, tipMinor)
        let extraShares = extraMinor > 0 ? splitByWeights(totalMinor: extraMinor, weights: weights) : [:]

        var finalTotals = preTaxSubtotals
        for (person, share) in extraShares {
            finalTotals[person, default: 0] += share
        }
        return finalTotals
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
            totalMinor >= 0, totalMinor <= TabSplitCurrency.maxAmountMinor
        else { return nil }
        let groupID = object.fields["group_id"]?.v.stringValue?.lowercased()
        let modeRaw = object.fields["mode"]?.v.stringValue ?? TabSplitMode.equal.rawValue
        let mode = TabSplitMode(rawValue: modeRaw) ?? .equal
        var sharesMinor: [String: Int64] = [:]
        for (_, item) in object.orderedActiveItems() {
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
