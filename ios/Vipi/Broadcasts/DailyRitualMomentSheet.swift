import SwiftUI
import VipiCore

/// Presentation token for opening the atmospheric Sun/Moon Daily Ritual composer sheet.
struct DailyRitualSheetPresentation: Identifiable, Equatable {
    let kind: GreetingRitualKind
    let sceneId: String
    var id: String { "\(kind.rawValue):\(sceneId)" }

    static func current(for minuteOfDay: Int? = nil) -> DailyRitualSheetPresentation {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let window: ActiveRitualWindow
        let resolvedMinute: Int
        if let minuteOfDay {
            resolvedMinute = ((minuteOfDay % 1_440) + 1_440) % 1_440
            window = BroadcastsDeckEngine.activeRitualWindowForMinuteOfDay(resolvedMinute)
        } else {
            let comps = Calendar.current.dateComponents(
                [.hour, .minute], from: Date(timeIntervalSince1970: Double(nowMs) / 1_000.0))
            let rawMinute = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
            resolvedMinute = ((rawMinute % 1_440) + 1_440) % 1_440
            window = DailyRitualMomentPolicy.activeRitualWindow(
                nowMs: nowMs,
                localZoneId: TimeZone.current.identifier
            )
        }
        let isMoonMinute = resolvedMinute < 360 || resolvedMinute >= 1_140
        let kind: GreetingRitualKind =
            (window == .goodnight || (window == .dissolved && isMoonMinute))
            ? .goodnight
            : .morning
        return DailyRitualSheetPresentation(kind: kind, sceneId: kind.defaultSceneId)
    }
}

/// Atmospheric modal sheet opened directly when tapping the glowing Sun or Moon on the Living Horizon.
struct DailyRitualMomentSheet: View {
    let initialKind: GreetingRitualKind
    let initialSceneId: String
    let broadcastsStore: BroadcastsLocalStore?
    var onPublishRitual: (@MainActor (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil
    var onPublished: ((GreetingRitualKind) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @State private var selectedSceneId: String
    @State private var noteDraft = ""
    @State private var sending = false
    @State private var errorMessage: String?

    init(
        initialKind: GreetingRitualKind,
        initialSceneId: String? = nil,
        broadcastsStore: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull(),
        onPublishRitual: (@MainActor (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil,
        onPublished: ((GreetingRitualKind) -> Void)? = nil
    ) {
        self.initialKind = initialKind
        self.initialSceneId = initialSceneId ?? initialKind.defaultSceneId
        self.broadcastsStore = broadcastsStore
        self.onPublishRitual = onPublishRitual
        self.onPublished = onPublished
        _selectedSceneId = State(initialValue: initialSceneId ?? initialKind.defaultSceneId)
    }

    private var matchingScenes: [DailyRitualSceneSpec] {
        let filtered = DailyRitualProceduralCatalog.allScenes.filter { $0.ritualKind == initialKind }
        return filtered.isEmpty ? DailyRitualProceduralCatalog.allScenes : filtered
    }

    private var activeSpec: DailyRitualSceneSpec {
        DailyRitualProceduralCatalog.resolve(sceneId: selectedSceneId, fallbackKind: initialKind)
    }

    private var isNight: Bool { initialKind == .goodnight }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    ZStack(alignment: .bottomLeading) {
                        DailyRitualCanvasView(spec: activeSpec)
                            .frame(height: 220)

                        LinearGradient(
                            colors: [.clear, Color.black.opacity(0.45)],
                            startPoint: .center,
                            endPoint: .bottom
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .allowsHitTesting(false)

                        VStack(alignment: .leading, spacing: 4) {
                            Text(isNight ? "Goodnight Lantern" : "Morning Sunrise")
                                .font(.title2.weight(.bold))
                                .foregroundStyle(.white)
                            Text(
                                isNight
                                    ? "Send a quiet goodnight postcard to your close circle."
                                    : "Share a warm morning greeting to open the day."
                            )
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.90))
                        }
                        .padding(18)
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(matchingScenes) { scene in
                                let selected = scene.sceneId == selectedSceneId
                                Button {
                                    VipiHaptics.selectionChanged()
                                    selectedSceneId = scene.sceneId
                                } label: {
                                    HStack(spacing: 8) {
                                        DailyRitualCanvasView(spec: scene)
                                            .frame(width: 28, height: 28)
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        Text(verbatim: scene.localizedTitle)
                                            .font(.footnote.weight(selected ? .semibold : .medium))
                                            .foregroundStyle(VipiDesign.ink)
                                    }
                                    .padding(.leading, 6)
                                    .padding(.trailing, 12)
                                    .frame(minHeight: 44)
                                    .background(
                                        selected ? VipiDesign.highlight.opacity(0.14) : VipiDesign.surface,
                                        in: Capsule()
                                    )
                                    .overlay(
                                        Capsule().strokeBorder(
                                            selected ? VipiDesign.highlight : VipiDesign.outline.opacity(0.45),
                                            lineWidth: selected ? 1.5 : 1
                                        )
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    TextField(
                        isNight ? "Add a quiet note (optional)" : "Add a short note (optional)",
                        text: $noteDraft,
                        axis: .vertical
                    )
                    .lineLimit(1...3)
                    .padding(14)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(VipiDesign.outline.opacity(0.4), lineWidth: 1)
                    )

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.destructiveText)
                    }

                    Button {
                        sendRitual()
                    } label: {
                        HStack(spacing: 8) {
                            if sending {
                                ProgressView().tint(VipiDesign.onHighlight)
                            } else {
                                Image(systemName: isNight ? "moon.stars.fill" : "sun.horizon.fill")
                                    .accessibilityHidden(true)
                                Text(isNight ? "Send Goodnight" : "Send Good Morning")
                                    .fontWeight(.semibold)
                            }
                        }
                        .foregroundStyle(VipiDesign.onHighlight)
                        .frame(maxWidth: .infinity, minHeight: 50)
                        .background(VipiDesign.highlight, in: Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .disabled(sending)
                    .accessibilityIdentifier("daily-ritual-send-button")
                }
                .padding(20)
            }
            .background(VipiDesign.canvas.ignoresSafeArea())
            .navigationTitle(isNight ? "Evening Ritual" : "Morning Ritual")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .accessibilityIdentifier("daily-ritual-moment-sheet")
    }

    private func sendRitual() {
        guard !sending else { return }
        sending = true
        errorMessage = nil
        let cleanNote = noteDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        let noteArg = cleanNote.isEmpty ? nil : String(cleanNote.prefix(140))
        let content = BroadcastInnerContent.greetingRitual(
            GreetingRitualPayload(ritualKind: initialKind, sceneId: selectedSceneId, note: noteArg)
        )
        Task { @MainActor in
            defer { sending = false }
            guard let store = broadcastsStore, let onPublishRitual else {
                errorMessage = String(localized: "Couldn’t send right now. Try again in a moment.")
                return
            }
            let ok = await onPublishRitual(content, store)
            if ok {
                VipiHaptics.selectionChanged()
                onPublished?(initialKind)
                dismiss()
            } else {
                errorMessage = String(localized: "Couldn’t send right now. Try again in a moment.")
            }
        }
    }
}
