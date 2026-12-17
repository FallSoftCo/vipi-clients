import SwiftUI

struct RevealHintHistory: Codable, Equatable {
    private(set) var dailyCount = 0
    private var lastHintDay: Int?
    private(set) var unpromptedDays = Set<Int>()
    var dismissed = false
    var retired: Bool { dismissed || unpromptedDays.count >= 3 }

    // Convert the device's local civil date to an ordinal independent of DST duration.
    static func today(_ now: Date = Date(), timeZone: TimeZone = .current) -> Int {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let local = calendar.dateComponents([.year, .month, .day], from: now)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return Int(floor(calendar.date(from: local)!.timeIntervalSince1970 / 86_400))
    }
    mutating func offer(on day: Int) -> Bool {
        let interval = dailyCount < 21 ? 1 : 7
        guard !retired, lastHintDay.map({ day - $0 >= interval }) ?? true else { return false }
        dailyCount = min(21, dailyCount + 1)
        lastHintDay = day
        return true
    }
    mutating func reveal(on day: Int, prompted: Bool) {
        if !prompted && !retired { unpromptedDays.insert(day) }
    }
    static func load(_ vault: MessageVault) throws -> Self {
        let data = try vault.get("local", "reveal-hint-v1")
        return try data.map { try JSONDecoder().decode(Self.self, from: $0) } ?? Self()
    }
    static func update<T>(_ vault: MessageVault, _ change: (inout Self) -> T) throws -> T {
        try vault.transaction {
            let key = "reveal-hint-v1"
            let previous = try load(vault)
            var state = previous
            let result = change(&state)
            if state != previous { try vault.put("local", key, JSONEncoder().encode(state)) }
            return result
        }
    }
}

@MainActor @Observable final class RevealHintVisit {
    weak var vault: MessageVault?
    private(set) var offered = false
    private(set) var visible = false
    private(set) var reservedDuringReveal = false
    private var checkedDay: Int?
    private var recordedDay: Int?
    private var recalledThisVisit = false
    func check(on day: Int, quietReading: () async throws -> Void = { try await Task.sleep(for: .seconds(4)) }) async {
        guard let vault, day != checkedDay, !recalledThisVisit,
            let history = try? vault.transaction({ try RevealHintHistory.load(vault) })
        else { return }
        var candidate = history
        guard candidate.offer(on: day) else {
            checkedDay = day
            return
        }
        if history.dailyCount > 0 {
            do { try await quietReading() } catch { return }
        }
        guard !Task.isCancelled, !recalledThisVisit, self.vault === vault else { return }
        if (try? RevealHintHistory.update(vault, { $0.offer(on: day) })) == true {
            offered = true
            visible = true
        }
        checkedDay = day
    }
    func revealed(keepSpace: Bool) {
        reservedDuringReveal = visible && keepSpace
        guard let vault else { return }
        let day = RevealHintHistory.today()
        if !offered { recalledThisVisit = true }
        if !offered, recordedDay != day {
            try? RevealHintHistory.update(vault) { $0.reveal(on: day, prompted: false) }
            recordedDay = day
        }
        visible = false
    }
    func released() { reservedDuringReveal = false }
    func dismiss() {
        guard let vault else { return }
        try? RevealHintHistory.update(vault) { $0.dismissed = true }
        visible = false
    }
}

struct ChatRevealCue: View {
    let reading: ChatReadingState
    let vault: MessageVault?
    let composing: Bool
    @Environment(\.scenePhase) private var phase
    @State private var visit = RevealHintVisit()
    @State private var owner = UUID()
    @State private var day = RevealHintHistory.today()
    private struct Opportunity: Equatable {
        let eligible: Bool
        let day: Int
        let account: UUID?
    }
    private var eligible: Bool {
        reading.hasVisibleTranslation && !composing && !reading.showingMeaning && phase == .active
    }
    var body: some View {
        VStack(spacing: 0) {
            if !composing && ((visit.visible && phase == .active) || (visit.reservedDuringReveal && reading.holding)) {
                HStack(spacing: 4) {
                    Text("Hold to see the original").font(.footnote.weight(.medium))
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("chat-gesture-hint")
                    Button {
                        visit.dismiss()
                    } label: {
                        Image(systemName: "xmark").font(.caption2.weight(.semibold))
                            .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityLabel("Dismiss hint")
                }
                .foregroundStyle(VipiDesign.ink)
                .padding(.leading, 12).padding(.trailing, 4)
                .background {
                    Capsule()
                        .fill(VipiDesign.surface)
                        .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
                }
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .padding(.top, 4)
                .padding(.bottom, 2)
                .opacity(visit.visible && eligible ? 1 : 0)
                .accessibilityHidden(!visit.visible || !eligible)
                .allowsHitTesting(visit.visible && eligible)
            }
        }
        .frame(maxWidth: .infinity)
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            reading.setHintFrame($0, owner: owner)
        }
        .onAppear {
            visit.vault = vault
            reading.revealVisit = visit
            day = RevealHintHistory.today()
        }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in
            day = RevealHintHistory.today()
        }
        .onChange(of: phase) { _, value in if value == .active { day = RevealHintHistory.today() } }
        .task(id: Opportunity(eligible: eligible, day: day, account: vault?.account)) {
            visit.vault = vault
            reading.revealVisit = visit
            if eligible { await visit.check(on: day) }
        }
        .onDisappear {
            if reading.revealVisit === visit { reading.revealVisit = nil }
            reading.removeHintFrame(owner: owner)
        }
    }
}

enum ChatGesturesGuideStore {
    private static let key = "chat-gestures-guide-v1"
    static func isDismissed(_ vault: MessageVault?) -> Bool {
        guard let vault else { return false }
        return (try? vault.transaction { try vault.get("local", key) != nil }) ?? false
    }
    static func dismiss(_ vault: MessageVault?) {
        guard let vault else { return }
        try? vault.transaction { try vault.put("local", key, Data([1])) }
    }
}

struct ChatGesturesFloatingBanner: View {
    let reading: ChatReadingState
    let composing: Bool
    let dismissed: Bool
    let onOpenGuide: () -> Void
    let onDismiss: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var owner = UUID()
    private var revealVisible: Bool {
        reading.revealVisit?.visible == true && reading.hasVisibleTranslation && !reading.showingMeaning
    }
    private var visible: Bool {
        !dismissed && !composing && !revealVisible && reading.revealVisit?.offered != true
    }

    var body: some View {
        ZStack {
            if visible {
                let shape = Capsule()
                HStack(spacing: 4) {
                    Button(action: onOpenGuide) {
                        HStack(spacing: 6) {
                            Image(systemName: "hand.tap")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.highlight)
                            if typeSize.isAccessibilitySize {
                                Text("Message gestures")
                                    .font(.caption.weight(.medium))
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.8)
                                Text("Guide")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.highlight)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            } else {
                                Text("Tap · Hold · Double-tap · Swipe · React")
                                    .font(.caption.weight(.medium))
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)
                                Text("Guide")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.highlight)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            }
                        }
                        .dynamicTypeSize(...DynamicTypeSize.xLarge)
                        .padding(.leading, 12)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("chat-gestures-banner")
                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Dismiss gesture guide")
                    .accessibilityIdentifier("chat-gestures-dismiss")
                }
                .padding(.trailing, 4)
                .foregroundStyle(VipiDesign.ink)
                .background {
                    shape
                        .fill(VipiDesign.surface)
                        .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
                }
                .overlay(shape.strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .padding(.horizontal, 12)
                .padding(.vertical, 4)
                .onGeometryChange(for: CGRect.self) {
                    $0.frame(in: .global)
                } action: {
                    reading.setHintFrame($0, owner: owner)
                }
                .onDisappear { reading.removeHintFrame(owner: owner) }
                .vipiBannerTransition()
            }
        }
        .vipiBannerAnimation(isPresented: visible, value: visible)
    }
}

struct ChatGesturesGuideSheet: View {
    let onDismiss: () -> Void
    @Environment(\.layoutDirection) private var layoutDirection
    private struct Item: Identifiable {
        let id: String
        let symbol: String
        let title: String
        let detail: String
    }
    private var items: [Item] {
        let isRTL = layoutDirection == .rightToLeft
        return [
            .init(
                id: "tap", symbol: "speaker.wave.2.fill",
                title: String(localized: "Tap a message"),
                detail: String(
                    localized: "Hear it spoken aloud. Single taps anywhere except the quoted box trigger playback.")),
            .init(
                id: "hold", symbol: "hand.point.up.left.fill",
                title: String(localized: "Press & hold"),
                detail: String(localized: "Hold anywhere on a message to reveal its original meaning while you hold.")),
            .init(
                id: "double", symbol: "character.bubble.fill",
                title: String(localized: "Double-tap"),
                detail: String(localized: "Switch between native writing and its phonetic reading guide.")),
            .init(
                id: "swipe", symbol: "arrowshape.turn.up.left.fill",
                title: String(localized: "Swipe inward"),
                detail: isRTL
                    ? String(localized: "Swipe left on any message to reply. Swipe right in chat for Plans and Media.")
                    : String(localized: "Swipe right on any message to reply. Swipe left in chat for Plans and Media.")),
            .init(
                id: "react", symbol: "face.smiling.fill",
                title: String(localized: "Hold top-outer corner"),
                detail: isRTL
                    ? String(localized: "Press the top-left corner of their message or top-right of yours to react.")
                    : String(localized: "Press the top-right corner of their message or top-left of yours to react."))
        ]
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    ForEach(items) { item in
                        HStack(alignment: .top, spacing: 12) {
                            Image(systemName: item.symbol)
                                .font(.body.weight(.semibold))
                                .foregroundStyle(VipiDesign.highlight)
                                .frame(width: 24, height: 24)
                                .padding(.top, 2)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.title).font(.subheadline.weight(.semibold))
                                Text(item.detail).font(.footnote).foregroundStyle(VipiDesign.secondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    Text("You can reopen this guide anytime from Conversation options.")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .padding(.top, 4)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle("Message gestures")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Got it", action: onDismiss)
                        .accessibilityIdentifier("chat-gestures-got-it")
                }
            }
        }
        .presentationDetents([.medium, .large])
        .accessibilityIdentifier("chat-gestures-sheet")
    }
}
