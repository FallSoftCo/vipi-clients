import Foundation

/// Pure helper resolving concise personal-floor labels (`"Arjun Iyer"` -> `"Arjun"`, nil/blank -> `"You"`)
/// and natural phrasing when the `"You"` fallback is active.
enum PersonalFloorLabel: Sendable {
    static let fallbackLabel = "You"

    nonisolated static func resolve(displayName: String?) -> String {
        guard let raw = displayName else { return String(localized: "You") }
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "@"))
        guard !cleaned.isEmpty else { return String(localized: "You") }
        let firstToken = cleaned.split(whereSeparator: \.isWhitespace).first.map(String.init) ?? ""
        let lower = firstToken.lowercased()
        if firstToken.isEmpty || lower == "you" || lower == "me" {
            return String(localized: "You")
        }
        return firstToken
    }

    nonisolated static func isFallback(displayName: String?) -> Bool {
        let resolved = resolve(displayName: displayName).lowercased()
        return resolved == "you" || resolved == String(localized: "You").lowercased()
    }

    nonisolated static func jumpAccessibilityLabel(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Jump to your space")
        }
        let name = resolve(displayName: displayName)
        return String(format: String(localized: "Jump to %1$@’s space"), name)
    }

    nonisolated static func searchPlaceholder(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Search people, messages, or jot a note…")
        }
        let name = resolve(displayName: displayName)
        return String(format: String(localized: "Search people, messages, or tell %1$@…"), name)
    }

    nonisolated static func runActionTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Run in your space")
        }
        return String(format: String(localized: "Run in %1$@"), resolve(displayName: displayName))
    }

    nonisolated static func saveActionTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Save to your space")
        }
        return String(format: String(localized: "Save to %1$@"), resolve(displayName: displayName))
    }

    nonisolated static func meetCharacterHeadline(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Meet your character")
        }
        return String(format: String(localized: "Meet %1$@"), resolve(displayName: displayName))
    }

    nonisolated static func meetCharacterBody(displayName: String?, speciesName: String) -> String {
        if isFallback(displayName: displayName) {
            return String(
                format: String(
                    localized:
                        "We picked %1$@ for you. Scroll down into your space anytime to customize your look or pick a different character."
                ),
                speciesName
            )
        }
        let name = resolve(displayName: displayName)
        return String(
            format: String(
                localized:
                    "We picked %1$@ for you. Scroll down into %2$@ anytime to customize your look or pick a different character."
            ),
            speciesName,
            name
        )
    }

    nonisolated static func customizeActionTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Customize your look")
        }
        return String(format: String(localized: "Customize in %1$@"), resolve(displayName: displayName))
    }

    nonisolated static func justYoursTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Just yours")
        }
        return String(format: String(localized: "Just %1$@"), resolve(displayName: displayName))
    }

    nonisolated static func lookOnFriendsHorizonsTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Your look on friends’ Horizons")
        }
        return String(
            format: String(localized: "%1$@ on friends’ Horizons"),
            resolve(displayName: displayName)
        )
    }

    nonisolated static func openSpaceButtonTitle(displayName: String?) -> String {
        if isFallback(displayName: displayName) {
            return String(localized: "Open your space")
        }
        return String(format: String(localized: "Open %1$@"), resolve(displayName: displayName))
    }
}
