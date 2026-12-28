import Foundation
import Security

struct DeviceCredential: Codable, Sendable {
    let id: UUID
    let secret: String
    static func load(vault: MessageVault) throws -> Self {
        try vault.transaction {
            if let data = try vault.get("local", "service-device") {
                return try JSONDecoder().decode(Self.self, from: data)
            }
            let result = try generate()
            try vault.put("local", "service-device", JSONEncoder().encode(result))
            return result
        }
    }
    static func registered(vault: MessageVault) throws -> Self {
        try vault.readTransaction {
            guard let data = try vault.get("local", "service-device") else {
                throw ServiceFailure(status: 0, code: "device_registration_required")
            }
            let value = try JSONDecoder().decode(Self.self, from: data)
            guard try vault.get("local", "registered-device") == Data(value.id.uuidString.lowercased().utf8) else {
                throw ServiceFailure(status: 0, code: "device_registration_required")
            }
            return value
        }
    }
    static func generate() throws -> Self {
        var bytes = [UInt8](repeating: 0, count: 32)
        guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else {
            throw MessageVault.Failure.invalidRecord
        }
        let secret = Data(bytes).base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(
            of: "/", with: "_"
        ).replacingOccurrences(of: "=", with: "")
        return Self(id: UUID(), secret: secret)
    }

}

struct ServiceFailure: Error {
    let status: Int
    let code: String
    let nextChangeAt: String?
    let retryAfterSeconds: TimeInterval?
    let homePublicURL: String?

    init(
        status: Int, code: String, nextChangeAt: String? = nil, retryAfterSeconds: TimeInterval? = nil,
        homePublicURL: String? = nil
    ) {
        self.status = status
        self.code = code
        self.nextChangeAt = nextChangeAt
        self.retryAfterSeconds = retryAfterSeconds
        self.homePublicURL = homePublicURL
    }

    static func parseRetryAfter(_ response: HTTPURLResponse, now: Date = Date()) -> TimeInterval? {
        guard [429, 503].contains(response.statusCode),
            let raw = response.value(forHTTPHeaderField: "Retry-After")?
                .trimmingCharacters(in: .whitespacesAndNewlines),
            !raw.isEmpty
        else { return nil }
        if let seconds = Double(raw), seconds.isFinite {
            return min(300, max(0, seconds))
        }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        for format in [
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy"
        ] {
            formatter.dateFormat = format
            if let date = formatter.date(from: raw) {
                return min(300, max(0, date.timeIntervalSince(now)))
            }
        }
        return nil
    }
}
