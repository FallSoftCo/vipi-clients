import Foundation
import VipiCore

#if canImport(FoundationModels)
    import FoundationModels
#endif

/// Result of a single local `"My Phone"` reply attempt (after bounded context trimming).
enum MyPhoneAiReplyResult: Sendable, Equatable {
    case success(text: String, trimmedContext: Bool)
    case failure(MyPhoneAiFailureKind)
}

/// Typed error thrown by a `MyPhoneAiBackend` implementation without leaking raw error text.
struct MyPhoneAiBackendError: Error, Sendable, Equatable {
    let kind: MyPhoneAiFailureKind
}

/// Swappable backend boundary around Apple's `FoundationModels` framework.
protocol MyPhoneAiBackend: Sendable {
    func availability() -> MyPhoneAiAvailability
    func generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        onPartial: @Sendable (String) async -> Void
    ) async throws -> String
}

/// Production backend using Apple's native on-device `FoundationModels` on iOS 26+.
struct FoundationModelsMyPhoneAiBackend: MyPhoneAiBackend {
    func availability() -> MyPhoneAiAvailability {
        #if canImport(FoundationModels)
            if #available(iOS 26.0, *) {
                switch SystemLanguageModel.default.availability {
                case .available:
                    return .available
                case .unavailable(.deviceNotEligible):
                    return .unavailable
                case .unavailable(.appleIntelligenceNotEnabled):
                    return .appleIntelligenceDisabled
                case .unavailable(.modelNotReady):
                    return .modelNotReady
                @unknown default:
                    return .unavailable
                }
            }
        #endif
        return .unavailable
    }

    func generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        onPartial: @Sendable (String) async -> Void
    ) async throws -> String {
        #if canImport(FoundationModels)
            if #available(iOS 26.0, *) {
                let current = availability()
                guard current == .available else {
                    throw MyPhoneAiBackendError(
                        kind: current == .modelNotReady ? .notReady : .unavailable
                    )
                }
                let session = LanguageModelSession(instructions: systemInstructions)
                let options = GenerationOptions(maximumResponseTokens: maxOutputTokens)
                var latestText = ""
                do {
                    let stream = session.streamResponse(to: prompt, options: options)
                    for try await snapshot in stream {
                        try Task.checkCancellation()
                        latestText = snapshot.content
                        if !latestText.isEmpty {
                            await onPartial(latestText)
                        }
                    }
                    let finalText = latestText.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !finalText.isEmpty else {
                        throw MyPhoneAiBackendError(kind: .other)
                    }
                    return finalText
                } catch is CancellationError {
                    throw MyPhoneAiBackendError(kind: .cancelled)
                } catch let error as MyPhoneAiBackendError {
                    throw error
                } catch let error as LanguageModelSession.GenerationError {
                    throw MyPhoneAiBackendError(kind: Self.classifyGenerationError(error))
                } catch {
                    throw MyPhoneAiBackendError(kind: .other)
                }
            }
        #endif
        throw MyPhoneAiBackendError(kind: .unavailable)
    }

    #if canImport(FoundationModels)
        @available(iOS 26.0, *)
        private static func classifyGenerationError(
            _ error: LanguageModelSession.GenerationError
        ) -> MyPhoneAiFailureKind {
            switch error {
            case .exceededContextWindowSize:
                return .contextWindowExceeded
            case .assetsUnavailable:
                return .notReady
            case .guardrailViolation, .refusal:
                return .safetyRefusal
            case .unsupportedLanguageOrLocale:
                return .unsupportedLanguage
            case .rateLimited, .concurrentRequests:
                return .busyOrRateLimited
            case .decodingFailure, .unsupportedGuide:
                return .other
            @unknown default:
                return .other
            }
        }
    #endif
}

/// On-device `"My Phone"` conversation engine backed by Apple's `FoundationModels`.
///
/// Serializes generation calls inside an actor, enforces bounded multi-turn context,
/// quietly trims oldest turns on `exceededContextWindowSize`, and never makes network calls.
actor MyPhoneAiEngine {
    private let backend: any MyPhoneAiBackend

    init(backend: any MyPhoneAiBackend = FoundationModelsMyPhoneAiBackend()) {
        self.backend = backend
    }

    nonisolated func availability() -> MyPhoneAiAvailability {
        backend.availability()
    }

    func reply(
        systemInstructions: String,
        priorTurns: [MyPhoneAiMessage],
        userText: String,
        onPartial: @Sendable (String) async -> Void
    ) async -> MyPhoneAiReplyResult {
        let cleanedUser = userText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanedUser.isEmpty else {
            return .failure(.other)
        }
        var turns = MyPhoneAiPromptPolicy.selectContextTurns(history: priorTurns)
        var trimmedContext = turns.count < priorTurns.count
        while true {
            if Task.isCancelled {
                return .failure(.cancelled)
            }
            let prompt = MyPhoneAiPromptPolicy.formatConversationTranscript(
                priorTurns: turns,
                latestUserText: cleanedUser
            )
            do {
                let text = try await backend.generateStream(
                    systemInstructions: systemInstructions,
                    prompt: prompt,
                    maxOutputTokens: MyPhoneAiPromptPolicy.maxOutputTokens,
                    onPartial: onPartial
                )
                return .success(text: text, trimmedContext: trimmedContext)
            } catch let error as MyPhoneAiBackendError {
                if error.kind == .contextWindowExceeded && !turns.isEmpty {
                    let nextTurns = MyPhoneAiPromptPolicy.trimOldestTurns(turns: turns, dropCount: 2)
                    if nextTurns.count < turns.count {
                        turns = nextTurns
                        trimmedContext = true
                        await onPartial("")
                        continue
                    }
                }
                return .failure(error.kind)
            } catch is CancellationError {
                return .failure(.cancelled)
            } catch {
                return .failure(.other)
            }
        }
    }
}
