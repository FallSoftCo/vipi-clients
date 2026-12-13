import Foundation

/// Curated target-language ambient chrome helpers (date locales and Deep-mode composer placeholders).
public enum AmbientChromeLocale: Sendable {
    private static let composerPlaceholders: [String: String] = [
        "en": "Message",
        "es": "Mensaje",
        "fr": "Message",
        "de": "Nachricht",
        "it": "Messaggio",
        "pt": "Mensagem",
        "ja": "メッセージ",
        "ko": "메시지",
        "zh": "消息",
        "ar": "رسالة",
        "sw": "Ujumbe",
        "ru": "Сообщение",
        "hi": "संदेश",
        "tr": "Mesaj",
        "vi": "Tin nhắn",
        "id": "Pesan",
        "nl": "Bericht",
        "pl": "Wiadomość",
        "uk": "Повідомлення",
        "sv": "Meddelande",
        "da": "Besked",
        "no": "Melding",
        "fi": "Viesti",
        "el": "Μήνυμα",
        "he": "הודעה",
        "th": "ข้อความ",
        "ro": "Mesaj",
        "cs": "Zpráva",
        "hu": "Üzenet",
        "fa": "پیام",
        "ur": "پیغام",
        "bn": "বার্তা",
        "ta": "செய்தி",
        "te": "సందేశం",
        "ca": "Missatge",
        "hr": "Poruka",
        "sk": "Správa",
        "sl": "Sporočilo",
        "bg": "Съобщение",
        "af": "Boodskap"
    ]

    public static func canonicalCode(_ identifier: String) -> String {
        let base =
            identifier
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
            .split(separator: "-")
            .first
            .map(String.init) ?? ""
        switch base {
        case "nb", "nn": return "no"
        case "iw": return "he"
        case "in": return "id"
        case "fil": return "tl"
        default: return base
        }
    }

    public static func locale(for targetLanguage: String?, fallback: Locale = .current) -> Locale {
        guard let raw = targetLanguage?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return fallback
        }
        let normalized = raw.replacingOccurrences(of: "_", with: "-")
        let code = canonicalCode(normalized)
        guard !code.isEmpty else { return fallback }
        if normalized.contains("-") {
            return Locale(identifier: normalized)
        }
        return Locale(identifier: code == "no" ? "nb" : code)
    }

    public static func composerPlaceholder(
        for targetLanguage: String?,
        fallback: String = "Message"
    ) -> String {
        guard let targetLanguage else { return fallback }
        let code = canonicalCode(targetLanguage)
        guard !code.isEmpty else { return fallback }
        return composerPlaceholders[code] ?? fallback
    }
}
