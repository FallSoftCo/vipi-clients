import Foundation

/// Presentation value shared by live full-message, incremental, and source-only bubbles.
public enum ImmersionPresentation: Sendable, Equatable {
    case complete(ImmersionResult)
    case sourceOnly(original: String, target: String)

    public var original: String {
        switch self {
        case .complete(let value): value.original
        case .sourceOnly(let original, _): original
        }
    }

    public var translation: String? {
        switch self {
        case .complete(let value): value.translation
        case .sourceOnly: nil
        }
    }

    public var spans: [ImmersionSpan] {
        switch self {
        case .complete(let value): value.spans
        case .sourceOnly: []
        }
    }

    public func speech(source: String, target: String, revealed: Set<Int> = []) -> [SpeechSpan] {
        switch self {
        case .complete(let value):
            value.speech(source: source, target: target, revealed: revealed)
        case .sourceOnly(let original, _):
            original.isEmpty ? [] : [.init(text: original, language: source)]
        }
    }
}
