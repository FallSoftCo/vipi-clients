import Foundation
import VipiCore

/// Ownership: Bounded, strictly offline, zero-permission sender-side transcription helper for
/// short (`<= 30s`) voice notes and Walkie-Talkie clips.
/// Threading: Stateless `Sendable` enum; runs off `@MainActor` via structured task group timeout.
/// Security: Never prompts for Siri/TCC authorization, never downloads assets, and fails open
/// to `nil` immediately on unsupported OS, missing offline model, `> 30s` duration, error, or
/// timeout (`2.8s` budget) so sending is never blocked or delayed.
enum ShortVoiceTranscriptHelper: Sendable {
    static func candidateLanguageCodes(
        primary: String?,
        secondary: String?,
        fallbackLocaleIdentifier: String? = Locale.preferredLanguages.first
    ) -> [String] {
        var seen = Set<String>()
        var result: [String] = []
        for raw in [primary, secondary, fallbackLocaleIdentifier] {
            guard let raw else { continue }
            let canonical = VoiceTranscriptCatalog.canonicalBaseCode(raw)
            guard !canonical.isEmpty, !seen.contains(canonical) else { continue }
            seen.insert(canonical)
            result.append(canonical)
        }
        return result
    }

    static func transcribeShortClipBestEffort(
        audioURL: URL,
        durationMs: Int64,
        candidateLanguageCodes: [String],
        engine: any VoiceNoteTranscriptEngine = AppleOfflineVoiceTranscriber(allowAuthorizationPrompt: false),
        timeoutSeconds: TimeInterval = VoiceNoteTranscriptCore.senderTranscriptBudgetSeconds
    ) async -> (preview: String, lang: String)? {
        guard durationMs > 0,
            durationMs <= VoiceNoteTranscriptCore.shortNotificationTranscriptMaxDurationMs,
            timeoutSeconds.isFinite,
            timeoutSeconds > 0
        else { return nil }

        var seen = Set<String>()
        let uniqueCodes = candidateLanguageCodes.compactMap { raw -> String? in
            let canonical = VoiceTranscriptCatalog.canonicalBaseCode(raw)
            guard !canonical.isEmpty, seen.insert(canonical).inserted else { return nil }
            return canonical
        }
        guard !uniqueCodes.isEmpty else { return nil }

        let timeoutMs = max(1, Int64((timeoutSeconds * 1000.0).rounded()))
        return await withTaskGroup(of: (preview: String, lang: String)?.self) { group in
            group.addTask {
                for code in uniqueCodes {
                    if Task.isCancelled { return nil }
                    let capability = await engine.capability(for: code)
                    if Task.isCancelled { return nil }
                    guard case .availableOffline(_, let localeID, _) = capability else { continue }
                    guard
                        let metadata = try? await engine.transcribeResolved(
                            audioURL: audioURL,
                            languageCode: code,
                            localeIdentifier: localeID,
                            audioDurationMs: durationMs
                        )
                    else {
                        return nil
                    }
                    guard !Task.isCancelled,
                        let clean = VoiceNoteTranscriptCore.sanitizeTranscriptPreview(metadata.fullText)
                    else { return nil }
                    let resolvedLang =
                        VoiceNoteTranscriptCore.sanitizeTranscriptLanguage(
                            VoiceTranscriptCatalog.canonicalBaseCode(metadata.languageCode)
                        ) ?? code
                    return (preview: clean, lang: resolvedLang)
                }
                return nil
            }
            group.addTask {
                try? await Task.sleep(for: .milliseconds(timeoutMs))
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
    }
}
