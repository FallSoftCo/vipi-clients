import Foundation

/// Supported E2EE payment rails (exact cross-platform raw values matching Android byte-for-byte).
public enum PaymentRailKind: String, Codable, Equatable, Hashable, CaseIterable, Identifiable, Sendable {
    case venmo = "venmo"
    case cashapp = "cashapp"
    case paypal = "paypal"
    case revolut = "revolut"
    case monzo = "monzo"
    case wise = "wise"
    case upi = "upi"
    case pixEvp = "pix_evp"
    case zelle = "zelle"
    case appleCash = "apple_cash"
    case sepaIban = "sepa_iban"

    public var id: String { rawValue }

    /// PII / copy-only rails never synthesize external payment URLs and require explicit user confirmation.
    public var isCopyOnly: Bool {
        switch self {
        case .zelle, .appleCash, .sepaIban, .pixEvp:
            return true
        case .venmo, .cashapp, .paypal, .revolut, .monzo, .wise, .upi:
            return false
        }
    }

    public var displayName: String {
        switch self {
        case .venmo: return "Venmo"
        case .cashapp: return "Cash App"
        case .paypal: return "PayPal"
        case .revolut: return "Revolut"
        case .monzo: return "Monzo"
        case .wise: return "Wise"
        case .upi: return "UPI"
        case .pixEvp: return "Pix (Random Key)"
        case .zelle: return "Zelle"
        case .appleCash: return "Apple Cash"
        case .sepaIban: return "SEPA IBAN"
        }
    }

    public var defaultCurrency: String {
        switch self {
        case .venmo, .cashapp, .zelle, .appleCash: return "USD"
        case .monzo: return "GBP"
        case .upi: return "INR"
        case .pixEvp: return "BRL"
        case .sepaIban, .revolut: return "EUR"
        case .paypal, .wise: return "USD"
        }
    }

    public var handlePlaceholder: String {
        switch self {
        case .venmo: return "maya-chen"
        case .cashapp: return "mayachen"
        case .paypal: return "mayachen"
        case .revolut: return "mayac"
        case .monzo: return "mayachen"
        case .wise: return "mayachen"
        case .upi: return "maya@okaxis"
        case .pixEvp: return "123e4567-e89b-12d3-a456-426614174000"
        case .zelle: return "maya@example.com or +15551234567"
        case .appleCash: return "+15551234567 or maya@icloud.com"
        case .sepaIban: return "DE89 3704 0044 0532 0130 00"
        }
    }

    public var systemImage: String {
        switch self {
        case .zelle, .appleCash, .sepaIban, .pixEvp:
            return "doc.on.doc"
        default:
            return "arrow.up.right.square"
        }
    }
}

/// Three-tier local privacy scope for E2EE payment handle sharing (default: `.off`).
public enum PaymentProfileVisibilityScope: String, Codable, Equatable, Hashable, CaseIterable, Identifiable, Sendable {
    case off = "off"
    case onSplitOnly = "on_split_only"
    case trustedContacts = "trusted_contacts"

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .off: return "Off"
        case .onSplitOnly: return "On splits only"
        case .trustedContacts: return "Trusted contacts"
        }
    }

    public var subtitle: String {
        switch self {
        case .off:
            return "Never shared automatically. You can still pay splits or enter a handle once."
        case .onSplitOnly:
            return "Included end-to-end encrypted only inside tab splits you create."
        case .trustedContacts:
            return "Shared end-to-end encrypted with accepted contacts and approved groups."
        }
    }
}

/// Single validated payment rail entry carried inside `payment_profile` and `payment_request`.
/// Never carries raw URLs on the wire — only `(kind, canonical_handle, currency, priority)`.
public struct PaymentRail: Codable, Equatable, Hashable, Sendable, Identifiable {
    public let kind: PaymentRailKind
    public let handle: String
    public let currency: String
    public let priority: Int

    public var id: String { "\(kind.rawValue):\(handle)" }

    public init(kind: PaymentRailKind, handle: String, currency: String, priority: Int) {
        self.kind = kind
        self.handle = handle
        self.currency = currency.uppercased()
        self.priority = priority
    }

    public func validated() -> PaymentRail? {
        guard let normalizedHandle = PaymentHandleValidator.normalizeAndValidate(handle, kind: kind),
            let normalizedCurrency = PaymentHandleValidator.normalizeCurrency(currency),
            (1...100).contains(priority)
        else { return nil }
        return PaymentRail(kind: kind, handle: normalizedHandle, currency: normalizedCurrency, priority: priority)
    }
}

private struct FailablePaymentRail: Decodable {
    let value: PaymentRail?

    init(from decoder: Decoder) throws {
        value = try? PaymentRail(from: decoder)
    }
}

/// Zero-knowledge E2EE payment profile piggybacked under `"payment_profile"` in 1:1 and Group payloads.
/// Wire format (exact Android parity):
/// `{ "version": 1, "revision": <epoch_ms>, "default_currency": "USD", "rails": [...] }`
/// Tombstone when cleared: `"rails": []` with bumped `revision`.
public struct PeerPaymentProfile: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let maxRails = 12

    public let version: Int
    public let revision: Int64
    public let defaultCurrency: String
    public let rails: [PaymentRail]

    public var isEmpty: Bool { rails.isEmpty }

    public init(
        version: Int = PeerPaymentProfile.currentVersion,
        revision: Int64,
        defaultCurrency: String = "USD",
        rails: [PaymentRail]
    ) {
        self.version = version
        self.revision = revision
        self.defaultCurrency = defaultCurrency.uppercased()
        self.rails = rails
    }

    public static func cleared(revision: Int64, defaultCurrency: String = "USD") -> PeerPaymentProfile {
        PeerPaymentProfile(
            version: currentVersion,
            revision: revision,
            defaultCurrency: PaymentHandleValidator.normalizeCurrency(defaultCurrency) ?? "USD",
            rails: []
        )
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case revision
        case defaultCurrency = "default_currency"
        case rails
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        revision = try c.decode(Int64.self, forKey: .revision)
        defaultCurrency = try c.decode(String.self, forKey: .defaultCurrency).uppercased()
        let rawRails = try c.decode([FailablePaymentRail].self, forKey: .rails)
        guard rawRails.count <= Self.maxRails else {
            throw DecodingError.dataCorruptedError(
                forKey: .rails, in: c, debugDescription: "Too many payment rails")
        }
        let validRails = rawRails.compactMap { $0.value?.validated() }
        // Never allow an array of all-invalid rails to masquerade as an intentional clearing tombstone.
        if !rawRails.isEmpty && validRails.isEmpty {
            throw DecodingError.dataCorruptedError(
                forKey: .rails, in: c, debugDescription: "All payment rails failed validation")
        }
        rails = validRails
    }

    public func validated() -> PeerPaymentProfile? {
        guard version == Self.currentVersion,
            revision > 0,
            let normalizedDefault = PaymentHandleValidator.normalizeCurrency(defaultCurrency),
            rails.count <= Self.maxRails
        else { return nil }
        var validatedRails: [PaymentRail] = []
        var seen = Set<String>()
        for rail in rails {
            guard let clean = rail.validated() else { continue }
            let dedupKey = "\(clean.kind.rawValue)|\(clean.handle.lowercased())"
            if seen.insert(dedupKey).inserted {
                validatedRails.append(clean)
            }
        }
        if !rails.isEmpty && validatedRails.isEmpty {
            return nil
        }
        validatedRails.sort { lhs, rhs in
            if lhs.priority != rhs.priority { return lhs.priority < rhs.priority }
            return lhs.kind.rawValue < rhs.kind.rawValue
        }
        return PeerPaymentProfile(
            version: version,
            revision: revision,
            defaultCurrency: normalizedDefault,
            rails: validatedRails
        )
    }

    /// Stable local fingerprint distinguishing materially different outbound states.
    public var fingerprint: String {
        let railParts = rails.map { "\($0.kind.rawValue):\($0.handle):\($0.currency):\($0.priority)" }
        return "\(defaultCurrency)|" + railParts.joined(separator: ";")
    }
}

/// Fault-tolerant wire wrapper so malformed or future `payment_profile` payloads never break valid messages.
public struct EncodedPaymentProfile: Codable, Equatable, Sendable {
    public let value: PeerPaymentProfile?

    public init(_ profile: PeerPaymentProfile) {
        self.value = profile
    }

    public init(from decoder: Decoder) throws {
        self.value = try? PeerPaymentProfile(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Auto-dispatched 1:1 E2EE Payment Request DM card carried under `"payment_request"` in `ChatPayload`.
public struct PaymentRequestPayload: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let maxTitleLength = 120
    public static let maxMemoLength = 120

    public let version: Int
    public let splitID: String
    public let groupID: String?
    public let title: String
    public let amountMinor: Int64
    public let currency: String
    public let memo: String
    public let creditorID: String
    public let creditorRails: [PaymentRail]

    public init(
        version: Int = PaymentRequestPayload.currentVersion,
        splitID: String,
        groupID: String? = nil,
        title: String,
        amountMinor: Int64,
        currency: String,
        memo: String,
        creditorID: String,
        creditorRails: [PaymentRail]
    ) {
        self.version = version
        self.splitID = splitID.lowercased()
        self.groupID = groupID?.lowercased()
        self.title = title
        self.amountMinor = amountMinor
        self.currency = currency.uppercased()
        self.memo = memo
        self.creditorID = creditorID.lowercased()
        self.creditorRails = creditorRails
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case splitID = "split_id"
        case groupID = "group_id"
        case title
        case amountMinor = "amount_minor"
        case currency
        case memo
        case creditorID = "creditor_id"
        case creditorRails = "creditor_rails"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        splitID = try c.decode(String.self, forKey: .splitID).lowercased()
        groupID = try c.decodeIfPresent(String.self, forKey: .groupID)?.lowercased()
        title = try c.decode(String.self, forKey: .title)
        amountMinor = try c.decode(Int64.self, forKey: .amountMinor)
        currency = try c.decode(String.self, forKey: .currency).uppercased()
        memo = try c.decode(String.self, forKey: .memo)
        creditorID = try c.decode(String.self, forKey: .creditorID).lowercased()
        let rawRails = (try? c.decode([FailablePaymentRail].self, forKey: .creditorRails)) ?? []
        creditorRails = rawRails.compactMap { $0.value?.validated() }
    }

    public func validated() -> PaymentRequestPayload? {
        guard version == Self.currentVersion,
            let splitUUID = UUID(uuidString: splitID),
            let creditorUUID = UUID(uuidString: creditorID),
            amountMinor > 0, amountMinor <= 1_000_000_000,
            let normalizedCurrency = PaymentHandleValidator.normalizeCurrency(currency),
            creditorRails.count <= PeerPaymentProfile.maxRails
        else { return nil }
        let normalizedGroup: String?
        if let groupID {
            guard let groupUUID = UUID(uuidString: groupID) else { return nil }
            normalizedGroup = groupUUID.uuidString.lowercased()
        } else {
            normalizedGroup = nil
        }
        let cleanTitle = Self.sanitizeText(title, maxLen: Self.maxTitleLength)
        guard !cleanTitle.isEmpty else { return nil }
        let cleanMemo = Self.sanitizeText(memo, maxLen: Self.maxMemoLength)
        let validRails = creditorRails.compactMap { $0.validated() }.sorted { $0.priority < $1.priority }
        return PaymentRequestPayload(
            version: version,
            splitID: splitUUID.uuidString.lowercased(),
            groupID: normalizedGroup,
            title: cleanTitle,
            amountMinor: amountMinor,
            currency: normalizedCurrency,
            memo: cleanMemo.isEmpty ? cleanTitle : cleanMemo,
            creditorID: creditorUUID.uuidString.lowercased(),
            creditorRails: validRails
        )
    }

    private static func sanitizeText(_ raw: String, maxLen: Int) -> String {
        let filtered = String(raw.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
        return String(filtered.trimmingCharacters(in: .whitespacesAndNewlines).prefix(maxLen))
    }

    public func fallbackText() -> String {
        let formatted = TabSplitCurrency.format(minor: amountMinor, currency: currency)
        let amountLabel = formatted.hasSuffix(" \(currency)") ? formatted : "\(formatted) \(currency)"
        return "Tab split: \(title) · Your share: \(amountLabel)"
    }
}

/// Fault-tolerant wire wrapper for `payment_request`.
public struct EncodedPaymentRequest: Codable, Equatable, Sendable {
    public let value: PaymentRequestPayload?

    public init(_ request: PaymentRequestPayload) {
        self.value = request
    }

    public init(from decoder: Decoder) throws {
        self.value = try? PaymentRequestPayload(from: decoder)
    }

    public func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

/// Strict per-rail anti-phishing handle validator rejecting URLs, query/fragment injection,
/// path traversal, whitespace, control characters, and non-ASCII Unicode confusables.
public enum PaymentHandleValidator: Sendable {
    private static let forbiddenSubstrings = [
        "://", "http:", "https:", "javascript:", "data:", "tel:", "mailto:", "venmo:", "upi:", ".."
    ]

    public static func normalizeCurrency(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard trimmed.count == 3,
            trimmed.unicodeScalars.allSatisfy({ $0.value >= 0x41 && $0.value <= 0x5A })
        else { return nil }
        return trimmed
    }

    public static func isValid(_ raw: String, kind: PaymentRailKind) -> Bool {
        normalizeAndValidate(raw, kind: kind) != nil
    }

    public static func normalizeAndValidate(_ raw: String, kind: PaymentRailKind) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= 128 else { return nil }

        // Strict ASCII-only anti-confusable & control-character guard.
        for scalar in trimmed.unicodeScalars {
            if scalar.value < 0x20 || scalar.value >= 0x7F {
                return nil
            }
        }

        // For non-IBAN rails, reject ANY whitespace inside the handle.
        let working: String
        if kind == .sepaIban {
            working = trimmed.replacingOccurrences(of: " ", with: "").uppercased()
        } else {
            if trimmed.contains(where: { $0 == " " || $0 == "\t" }) { return nil }
            working = trimmed
        }

        // Reject URL schemes, path traversal, and injection delimiters universally.
        let lower = working.lowercased()
        for forbidden in forbiddenSubstrings {
            if lower.contains(forbidden) { return nil }
        }
        let forbiddenChars: Set<Character> = ["?", "#", "/", "\\", "<", ">", "\"", "'", "`", ";", "&", "="]
        if working.contains(where: { forbiddenChars.contains($0) }) {
            return nil
        }

        switch kind {
        case .venmo:
            let stripped = working.hasPrefix("@") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z0-9][A-Za-z0-9_-]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .cashapp:
            let stripped = working.hasPrefix("$") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z][A-Za-z0-9_]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .paypal:
            let stripped = working.hasPrefix("@") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .revolut:
            let stripped = working.hasPrefix("@") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .monzo:
            let stripped = working.hasPrefix("@") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .wise:
            let stripped = working.hasPrefix("@") ? String(working.dropFirst()) : working
            guard matches(stripped, pattern: "^[A-Za-z0-9][A-Za-z0-9._-]{0,62}[A-Za-z0-9]$") else { return nil }
            return stripped

        case .upi:
            guard working.filter({ $0 == "@" }).count == 1,
                matches(working, pattern: "^[A-Za-z0-9][A-Za-z0-9._-]{1,63}@[A-Za-z0-9]{2,32}$")
            else { return nil }
            return working.lowercased()

        case .pixEvp:
            guard
                matches(
                    working,
                    pattern: "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
                )
            else { return nil }
            return working.lowercased()

        case .zelle, .appleCash:
            if working.contains("@") {
                guard working.filter({ $0 == "@" }).count == 1,
                    matches(working, pattern: "^[A-Za-z0-9._+-]{1,64}@[A-Za-z0-9.-]{1,128}\\.[A-Za-z]{2,24}$")
                else { return nil }
                return working.lowercased()
            } else {
                let digitsOnly = working.replacingOccurrences(of: "-", with: "")
                guard
                    matches(digitsOnly, pattern: "^\\+[1-9][0-9]{7,14}$")
                        || matches(digitsOnly, pattern: "^[2-9][0-9]{9}$")
                else { return nil }
                return digitsOnly
            }

        case .sepaIban:
            guard matches(working, pattern: "^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$"),
                verifyIBANChecksum(working)
            else { return nil }
            return working
        }
    }

    private static func matches(_ value: String, pattern: String) -> Bool {
        value.range(of: pattern, options: .regularExpression) != nil
    }

    /// ISO 13616 Mod-97 checksum verification for SEPA IBAN handles.
    public static func verifyIBANChecksum(_ iban: String) -> Bool {
        guard iban.count >= 15, iban.count <= 34 else { return false }
        let rearranged = String(iban.dropFirst(4)) + String(iban.prefix(4))
        var remainder = 0
        for scalar in rearranged.unicodeScalars {
            if scalar.value >= 0x30 && scalar.value <= 0x39 {
                remainder = (remainder * 10 + Int(scalar.value - 0x30)) % 97
            } else if scalar.value >= 0x41 && scalar.value <= 0x5A {
                let value = Int(scalar.value - 0x41) + 10
                remainder = (remainder * 100 + value) % 97
            } else {
                return false
            }
        }
        return remainder == 1
    }
}

/// Result of locally synthesizing a payment deep link or copy-only instruction from a validated rail.
public struct PaymentDeepLinkAction: Equatable, Hashable, Sendable {
    public let rail: PaymentRail
    public let url: URL?
    public let fallbackWebURL: URL?
    public let isCopyOnly: Bool
    public let copyText: String
    public let instructionSummary: String

    public init(
        rail: PaymentRail,
        url: URL?,
        fallbackWebURL: URL?,
        isCopyOnly: Bool,
        copyText: String,
        instructionSummary: String
    ) {
        self.rail = rail
        self.url = url
        self.fallbackWebURL = fallbackWebURL
        self.isCopyOnly = isCopyOnly
        self.copyText = copyText
        self.instructionSummary = instructionSummary
    }
}

/// Locally synthesizes validated payment deep links or formatted copy-only instructions.
/// Never trusts or transmits raw payment URLs over the wire.
public enum PaymentDeepLinkBuilder: Sendable {
    /// Strict rail-currency compatibility preventing cross-currency amount amplification
    /// (e.g., KRW/JPY minor amounts prefilled into a USD-only Venmo or Cash App link).
    public static func isCurrencyCompatible(rail: PaymentRail, currency rawCurrency: String) -> Bool {
        guard let currency = PaymentHandleValidator.normalizeCurrency(rawCurrency) else { return false }
        switch rail.kind {
        case .venmo, .zelle, .appleCash:
            return currency == "USD"
        case .upi:
            return currency == "INR"
        case .monzo:
            return currency == "GBP"
        case .pixEvp:
            return currency == "BRL"
        case .sepaIban:
            return currency == "EUR"
        case .cashapp:
            return (currency == "USD" || currency == "GBP") && currency == rail.currency.uppercased()
        case .paypal:
            // PayPal.me carries an explicit currency suffix (`/<amount><CURRENCY>`).
            return true
        case .revolut, .wise:
            // Revolut and Wise links do not prefill an amount.
            return true
        }
    }

    public static func buildAction(
        rail rawRail: PaymentRail,
        amountMinor: Int64,
        currency rawCurrency: String,
        memo rawMemo: String
    ) -> PaymentDeepLinkAction? {
        guard amountMinor > 0, amountMinor <= TabSplitCurrency.maxAmountMinor,
            let rail = rawRail.validated(),
            let currency = PaymentHandleValidator.normalizeCurrency(rawCurrency),
            isCurrencyCompatible(rail: rail, currency: currency)
        else { return nil }

        let amountString = TabSplitCurrency.decimalString(minor: amountMinor, currency: currency)
        let formattedDisplay = TabSplitCurrency.format(minor: amountMinor, currency: currency)
        let amountLabel =
            formattedDisplay.hasSuffix(" \(currency)") ? formattedDisplay : "\(formattedDisplay) \(currency)"
        let cleanMemo = String(
            rawMemo.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }
        ).trimmingCharacters(in: .whitespacesAndNewlines)
        let safeMemo = String((cleanMemo.isEmpty ? "Vipi Tab Split" : cleanMemo).prefix(80))
        let encodedMemo = queryEncode(safeMemo)
        let handle = rail.handle

        if rail.kind.isCopyOnly {
            let formattedHandle = rail.kind == .sepaIban ? formatIBAN(handle) : handle
            let instruction =
                "Send \(amountLabel) via \(rail.kind.displayName) to \(formattedHandle) (Memo: \(safeMemo))"
            return PaymentDeepLinkAction(
                rail: rail,
                url: nil,
                fallbackWebURL: nil,
                isCopyOnly: true,
                copyText: formattedHandle,
                instructionSummary: instruction
            )
        }

        let primaryURL: URL?
        let fallbackURL: URL?
        switch rail.kind {
        case .venmo:
            primaryURL = URL(
                string: "venmo://paycharge?txn=pay&recipients=\(handle)&amount=\(amountString)&note=\(encodedMemo)")
            fallbackURL = URL(string: "https://venmo.com/u/\(handle)")
        case .cashapp:
            primaryURL = URL(string: "https://cash.app/$\(handle)/\(amountString)")
            fallbackURL = nil
        case .paypal:
            primaryURL = URL(string: "https://paypal.me/\(handle)/\(amountString)\(currency)")
            fallbackURL = nil
        case .upi:
            primaryURL = URL(
                string: "upi://pay?pa=\(handle)&am=\(amountString)&cu=INR&tn=\(encodedMemo)")
            fallbackURL = nil
        case .revolut:
            primaryURL = URL(string: "https://revolut.me/\(handle)")
            fallbackURL = nil
        case .monzo:
            primaryURL = URL(string: "https://monzo.me/\(handle)/\(amountString)")
            fallbackURL = nil
        case .wise:
            primaryURL = URL(string: "https://wise.com/pay/me/\(handle)")
            fallbackURL = nil
        case .pixEvp, .zelle, .appleCash, .sepaIban:
            primaryURL = nil
            fallbackURL = nil
        }

        guard let primaryURL else { return nil }
        return PaymentDeepLinkAction(
            rail: rail,
            url: primaryURL,
            fallbackWebURL: fallbackURL,
            isCopyOnly: false,
            copyText: handle,
            instructionSummary: "Pay \(amountLabel) on \(rail.kind.displayName)"
        )
    }

    /// Orders creditor rails so shared rails with the debtor (matching currency first) come first.
    public static func prioritizedRails(
        creditorRails: [PaymentRail],
        debtorRails: [PaymentRail],
        currency: String
    ) -> [PaymentRail] {
        let validCreditor = creditorRails.compactMap { $0.validated() }
        let debtorKinds = Set(debtorRails.compactMap { $0.validated()?.kind })
        let normalizedCurrency = currency.uppercased()
        return validCreditor.sorted { lhs, rhs in
            let lhsCompat = isCurrencyCompatible(rail: lhs, currency: normalizedCurrency)
            let rhsCompat = isCurrencyCompatible(rail: rhs, currency: normalizedCurrency)
            if lhsCompat != rhsCompat { return lhsCompat }
            let lhsShared = debtorKinds.contains(lhs.kind)
            let rhsShared = debtorKinds.contains(rhs.kind)
            if lhsShared != rhsShared { return lhsShared }
            let lhsCur = lhs.currency == normalizedCurrency
            let rhsCur = rhs.currency == normalizedCurrency
            if lhsCur != rhsCur { return lhsCur }
            if lhs.kind.isCopyOnly != rhs.kind.isCopyOnly { return !lhs.kind.isCopyOnly }
            if lhs.priority != rhs.priority { return lhs.priority < rhs.priority }
            return lhs.kind.rawValue < rhs.kind.rawValue
        }
    }

    private static func queryEncode(_ value: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return value.addingPercentEncoding(withAllowedCharacters: allowed) ?? ""
    }

    private static func formatIBAN(_ compact: String) -> String {
        var groups: [String] = []
        var idx = compact.startIndex
        while idx < compact.endIndex {
            let next = compact.index(idx, offsetBy: 4, limitedBy: compact.endIndex) ?? compact.endIndex
            groups.append(String(compact[idx..<next]))
            idx = next
        }
        return groups.joined(separator: " ")
    }
}

/// Currency minor-unit math and formatting helpers shared by Tab Splitting and Receipt OCR.
public enum TabSplitCurrency: Sendable {
    public static let maxAmountMinor: Int64 = 1_000_000_000
    public static let zeroDecimalCurrencies: Set<String> = ["JPY", "KRW", "VND", "CLP", "ISK"]
    public static let threeDecimalCurrencies: Set<String> = ["BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND"]

    public static let supportedCurrencies: [String] = [
        "USD", "EUR", "GBP", "JPY", "INR", "BRL", "CHF", "CAD", "AUD", "KRW",
        "ILS", "SAR", "VND", "CLP", "ISK", "BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND"
    ]

    public static func minorExponent(for currency: String) -> Int {
        let code = currency.uppercased()
        if zeroDecimalCurrencies.contains(code) { return 0 }
        if threeDecimalCurrencies.contains(code) { return 3 }
        return 2
    }

    private static func prefixSymbol(for currency: String) -> String? {
        switch currency.uppercased() {
        case "USD": return "$"
        case "CAD": return "CA$"
        case "AUD": return "A$"
        case "EUR": return "€"
        case "GBP": return "£"
        case "JPY": return "¥"
        case "INR": return "₹"
        case "BRL": return "R$"
        case "KRW": return "₩"
        case "CHF": return "CHF "
        default: return nil
        }
    }

    public static func symbol(for currency: String) -> String {
        prefixSymbol(for: currency) ?? (currency.uppercased() + " ")
    }

    /// Picker display label avoiding doubled ISO codes (e.g. `"$ USD"`, `"KWD"`, `"CHF"`, `"SAR"`).
    public static func pickerLabel(for currency: String) -> String {
        let code = currency.uppercased()
        let sym = symbol(for: code).trimmingCharacters(in: .whitespaces)
        return sym.caseInsensitiveCompare(code) == .orderedSame ? code : "\(sym) \(code)"
    }

    /// Zero-value decimal input placeholder matching the currency's minor exponent
    /// (`"0"` for JPY, `"0.000"` for KWD, `"0.00"` for USD).
    public static func amountPlaceholder(for currency: String) -> String {
        switch minorExponent(for: currency) {
        case 0: return "0"
        case 3: return "0.000"
        default: return "0.00"
        }
    }

    /// Plain ASCII decimal string (`"35.50"`, `"1200"` for JPY, `"10.500"` for KWD) without thousands separators.
    public static func decimalString(minor: Int64, currency: String) -> String {
        let sign = minor < 0 ? "-" : ""
        let absVal: UInt64 = minor.magnitude
        switch minorExponent(for: currency) {
        case 0:
            return "\(sign)\(absVal)"
        case 3:
            let major = absVal / 1000
            let frac = absVal % 1000
            return String(format: "%@%llu.%03llu", sign, major, frac)
        default:
            let major = absVal / 100
            let frac = absVal % 100
            return String(format: "%@%llu.%02llu", sign, major, frac)
        }
    }

    /// Human-readable formatted amount matching `receipt-currency-vectors-v1.json`:
    /// known prefix symbols without thousands separators (`"$35.50"`, `"¥1200"`, `"CA$12.00"`),
    /// and `"{decimal} {CODE}"` for 3-decimal and other ISO codes (`"10.500 KWD"`, `"45000 VND"`).
    public static func format(minor: Int64, currency: String) -> String {
        let code = currency.uppercased()
        let sign = minor < 0 ? "-" : ""
        let absDecimal = unsignedDecimalString(minor.magnitude, currency: code)
        if let sym = prefixSymbol(for: code) {
            return "\(sign)\(sym)\(absDecimal)"
        }
        return "\(sign)\(absDecimal) \(code)"
    }

    private static func unsignedDecimalString(_ absVal: UInt64, currency: String) -> String {
        switch minorExponent(for: currency) {
        case 0:
            return String(absVal)
        case 3:
            return String(format: "%llu.%03llu", absVal / 1000, absVal % 1000)
        default:
            return String(format: "%llu.%02llu", absVal / 100, absVal % 100)
        }
    }

    private static func allowedTokens(for code: String) -> [String] {
        switch code {
        case "USD": return ["$"]
        case "CAD": return ["CA$", "$"]
        case "AUD": return ["A$", "$"]
        case "EUR": return ["€"]
        case "GBP": return ["£"]
        case "JPY": return ["¥", "￥"]
        case "INR": return ["₹"]
        case "BRL": return ["R$"]
        case "KRW": return ["₩"]
        case "CHF": return ["CHF"]
        case "ILS": return ["₪"]
        case "KWD": return ["د.ك"]
        default: return []
        }
    }

    /// Parses a user-entered decimal string into minor units using exact overflow-checked integer arithmetic.
    /// Zero-decimal currencies accept integers and exact zero tails (`"1200.00"` -> `1200`) and reject
    /// non-zero fractional input (`"1200.50"` -> `nil`). Three-decimal currencies reject `> 3` fractional digits.
    public static func parseUserAmount(_ raw: String, currency: String) -> Int64? {
        var cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return nil }
        cleaned = cleaned.replacingOccurrences(of: " ", with: "")
            .replacingOccurrences(of: "\u{00A0}", with: "")
            .replacingOccurrences(of: "\t", with: "")
        let code = currency.uppercased()
        for token in allowedTokens(for: code) {
            if cleaned.hasPrefix(token) {
                cleaned = String(cleaned.dropFirst(token.count))
                break
            } else if cleaned.hasSuffix(token) {
                cleaned = String(cleaned.dropLast(token.count))
                break
            }
        }
        if cleaned.hasPrefix(code) {
            cleaned = String(cleaned.dropFirst(code.count))
        } else if cleaned.hasSuffix(code) {
            cleaned = String(cleaned.dropLast(code.count))
        }
        guard !cleaned.isEmpty else { return nil }
        return parseDecimalToMinor(cleaned, currency: code, allowRounding: false, allowZero: true)
    }

    /// Exact overflow-checked decimal string parser shared by manual user entry and receipt OCR.
    /// Rejects signs, scientific notation (`5e18`), values outside signed `Int64`, and values `> maxAmountMinor`.
    static func parseDecimalToMinor(
        _ raw: String,
        currency: String,
        allowRounding: Bool,
        allowZero: Bool
    ) -> Int64? {
        let exponent = minorExponent(for: currency)
        guard let (intDigits, fracDigits) = splitDecimalDigits(raw, exponent: exponent, allowRounding: allowRounding)
        else { return nil }

        // Accumulate integer part scaled by 10^exponent using overflow-checked Int64 arithmetic.
        var total: Int64 = 0
        for scalar in intDigits.unicodeScalars {
            guard scalar.value >= 0x30 && scalar.value <= 0x39 else { return nil }
            let digit = Int64(scalar.value - 0x30)
            let (shifted, mulOverflow) = total.multipliedReportingOverflow(by: 10)
            guard !mulOverflow else { return nil }
            let (added, addOverflow) = shifted.addingReportingOverflow(digit)
            guard !addOverflow, added <= maxAmountMinor else { return nil }
            total = added
        }
        for _ in 0..<exponent {
            let (shifted, mulOverflow) = total.multipliedReportingOverflow(by: 10)
            guard !mulOverflow, shifted <= maxAmountMinor else { return nil }
            total = shifted
        }

        // Apply fractional part with exact HALF_UP rounding (OCR) or strict tail validation (manual).
        let fracScalars = Array(fracDigits.unicodeScalars)
        for scalar in fracScalars {
            guard scalar.value >= 0x30 && scalar.value <= 0x39 else { return nil }
        }
        var fracMinor: Int64 = 0
        var scalePlace = 0
        for idx in 0..<min(fracScalars.count, exponent) {
            fracMinor = fracMinor * 10 + Int64(fracScalars[idx].value - 0x30)
            scalePlace += 1
        }
        while scalePlace < exponent {
            fracMinor *= 10
            scalePlace += 1
        }

        if fracScalars.count > exponent {
            if allowRounding {
                let roundDigit = fracScalars[exponent].value - 0x30
                if roundDigit >= 5 {
                    let (rounded, overflow) = fracMinor.addingReportingOverflow(1)
                    guard !overflow else { return nil }
                    fracMinor = rounded
                }
            } else {
                // Zero-decimal user input allows exact zero tails ("1200.00" -> 1200);
                // non-zero tails ("1200.50") and >exponent tails on 2/3-decimal currencies are rejected.
                guard exponent == 0, fracScalars.allSatisfy({ $0.value == 0x30 }) else { return nil }
            }
        }

        let (result, overflow) = total.addingReportingOverflow(fracMinor)
        guard !overflow, result <= maxAmountMinor, result >= (allowZero ? 0 : 1) else { return nil }
        return result
    }

    private static func matchesThousandsGroup(_ raw: String, separator: Character) -> Bool {
        let escaped = separator == "." ? "\\." : ","
        return raw.range(of: "^[0-9]{1,3}(?:\(escaped)[0-9]{3})+$", options: .regularExpression) != nil
    }

    private static func splitDecimalDigits(
        _ raw: String,
        exponent: Int,
        allowRounding: Bool
    ) -> (intDigits: String, fracDigits: String)? {
        guard !raw.isEmpty,
            let first = raw.first, let last = raw.last,
            first.isASCII && first.isNumber, last.isASCII && last.isNumber,
            raw.unicodeScalars.allSatisfy({ ($0.value >= 0x30 && $0.value <= 0x39) || $0 == "." || $0 == "," })
        else { return nil }
        let lastDot = raw.lastIndex(of: ".")
        let lastComma = raw.lastIndex(of: ",")
        if let lastDot, let lastComma {
            return splitMixedSeparators(raw, lastDot: lastDot, lastComma: lastComma)
        }
        if let lastComma {
            return splitCommaOnly(raw, lastComma: lastComma)
        }
        if let lastDot {
            return splitDotOnly(raw, lastDot: lastDot, exponent: exponent, allowRounding: allowRounding)
        }
        return (raw, "")
    }

    private static func splitMixedSeparators(
        _ raw: String,
        lastDot: String.Index,
        lastComma: String.Index
    ) -> (intDigits: String, fracDigits: String)? {
        let decIdx = lastDot > lastComma ? lastDot : lastComma
        let decChar = raw[decIdx]
        let groupChar: Character = decChar == "." ? "," : "."
        let intRaw = raw[..<decIdx]
        guard !intRaw.contains(decChar) else { return nil }
        if intRaw.contains(groupChar) && !matchesThousandsGroup(String(intRaw), separator: groupChar) {
            return nil
        }
        let intDigits = intRaw.filter { $0 != groupChar }
        let fracDigits = String(raw[raw.index(after: decIdx)...])
        return (!intDigits.isEmpty && !fracDigits.isEmpty) ? (String(intDigits), fracDigits) : nil
    }

    private static func splitCommaOnly(
        _ raw: String,
        lastComma: String.Index
    ) -> (intDigits: String, fracDigits: String)? {
        if matchesThousandsGroup(raw, separator: ",") {
            return (raw.replacingOccurrences(of: ",", with: ""), "")
        }
        guard raw.filter({ $0 == "," }).count == 1 else { return nil }
        return (String(raw[..<lastComma]), String(raw[raw.index(after: lastComma)...]))
    }

    private static func splitDotOnly(
        _ raw: String,
        lastDot: String.Index,
        exponent: Int,
        allowRounding: Bool
    ) -> (intDigits: String, fracDigits: String)? {
        if raw.filter({ $0 == "." }).count > 1 {
            guard matchesThousandsGroup(raw, separator: ".") else { return nil }
            return (raw.replacingOccurrences(of: ".", with: ""), "")
        }
        let tailLen = raw.distance(from: raw.index(after: lastDot), to: raw.endIndex)
        let dotIsThousands =
            allowRounding && (exponent == 0 || (exponent == 2 && tailLen == 3))
            && matchesThousandsGroup(raw, separator: ".")
        if dotIsThousands {
            return (raw.replacingOccurrences(of: ".", with: ""), "")
        }
        return (String(raw[..<lastDot]), String(raw[raw.index(after: lastDot)...]))
    }
}
