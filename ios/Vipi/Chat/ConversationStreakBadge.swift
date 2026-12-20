import SwiftUI

private struct StreakDayKey: EnvironmentKey {
    static var defaultValue: Int64 { ConversationStreak.today() }
}
private extension EnvironmentValues {
    var conversationDay: Int64 {
        get { self[StreakDayKey.self] }
        set { self[StreakDayKey.self] = newValue }
    }
}
struct ConversationStreakClock: ViewModifier {
    @Environment(\.scenePhase) private var phase
    @State private var day = ConversationStreak.today()
    @State private var clockChange = 0
    func body(content: Content) -> some View {
        content.environment(\.conversationDay, day)
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) {
                _ in clockChange += 1
            }
            .task(id: "\(phase)-\(clockChange)") {
                guard phase == .active else { return }
                while !Task.isCancelled {
                    let now = Date()
                    day = ConversationStreak.today(now)
                    let next = TimeInterval(day + 1) * 86_400
                    do { try await Task.sleep(for: .seconds(next - now.timeIntervalSince1970)) } catch { return }
                }
            }
    }
}
/// Load once for all width variants of a header, including when its streak
/// changes the size of the identity being measured.
struct ConversationStreakReader<Content: View>: View {
    let vault: MessageVault?
    let scope: StreakScope
    let id: UUID
    let revision: Int
    @ViewBuilder let content: (Int) -> Content
    @Environment(\.conversationDay) private var day
    @State private var shown: Result?
    private struct Result {
        let account: UUID
        let scope: StreakScope
        let id: UUID
        let day: Int64
        let count: Int
    }
    private var count: Int {
        guard let shown, shown.account == vault?.account, shown.scope == scope, shown.id == id, shown.day == day else {
            return 0
        }
        return shown.count
    }
    var body: some View {
        content(count)
            .task(id: "\(vault?.account.uuidString ?? "")/\(scope.rawValue)/\(id)/\(revision)/\(day)") {
                guard let vault else {
                    shown = nil
                    return
                }
                do {
                    let value = try await ConversationStreak.load(vault, scope: scope, id: id, through: day)
                    try Task.checkCancellation()
                    shown = Result(account: vault.account, scope: scope, id: id, day: day, count: value)
                } catch { if !Task.isCancelled { shown = nil } }
            }
    }
}

struct ConversationStreakBadge: View {
    let vault: MessageVault?
    let scope: StreakScope
    let id: UUID
    let revision: Int

    var body: some View {
        ConversationStreakReader(vault: vault, scope: scope, id: id, revision: revision) { count in
            ConversationStreakLabel(count: count, scope: scope)
        }
    }
}

struct ConversationStreakLabel: View {
    let count: Int
    let scope: StreakScope
    var headerName: String? = nil
    var headerSubtitle: String? = nil
    var compactHeaderSubtitle: String? = nil
    var avatar: ContactAvatar? = nil
    var onIdentityTap: (() -> Void)? = nil
    @Environment(\.locale) private var locale
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @ScaledMetric(relativeTo: .subheadline) private var size: CGFloat = 18
    @State private var explaining = false
    private var number: String { count.formatted(.number.locale(locale)) }
    private var label: String {
        String(format: String(localized: "Days in a row: %@", table: "ConversationStreak"), locale: locale, number)
    }
    private var meaning: String {
        scope == .direct
            ? String(
                localized:
                    "A day counts when you both send a message to each other and both messages are delivered. Days start at midnight UTC.",
                table: "ConversationStreak")
            : String(
                localized:
                    "A day counts when at least two different group members send a message. Days start at midnight UTC.",
                table: "ConversationStreak")
    }
    private var mark: some View {
        HStack(spacing: 3) {
            Image("FriendStreakWave").renderingMode(.template).resizable().scaledToFit()
                .frame(
                    width: headerName == nil ? min(24, size) : min(16, size),
                    height: headerName == nil ? min(24, size) : min(16, size)
                )
                .foregroundStyle(VipiDesign.accent).accessibilityHidden(true)
            Text(verbatim: number)
                .font(headerName == nil ? .subheadline.bold() : .caption.weight(.semibold))
                .monospacedDigit()
                .contentTransition(.numericText(value: Double(count)))
                .foregroundStyle(headerName == nil ? VipiDesign.ink : VipiDesign.secondary)
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: count)
        }.fixedSize().accessibilityElement(children: .ignore).accessibilityLabel(label)
    }
    private func title(_ name: String) -> some View {
        Text(verbatim: name).font(.headline).foregroundStyle(VipiDesign.ink).lineLimit(1)
    }
    @ViewBuilder private func identityText(_ name: String, subtitle: String?, tightened: Bool = false) -> some View {
        if let subtitle, !subtitle.isEmpty {
            VStack(alignment: .leading, spacing: 1) {
                if tightened {
                    title(name).allowsTightening(true).minimumScaleFactor(0.85)
                } else {
                    title(name)
                }
                Text(verbatim: subtitle)
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .allowsTightening(true)
                    .minimumScaleFactor(0.82)
            }
        } else if tightened {
            title(name).allowsTightening(true).minimumScaleFactor(0.85)
        } else {
            title(name)
        }
    }
    @ViewBuilder private func identityBlock(_ name: String, showsAvatar: Bool, subtitle: String?) -> some View {
        let block = HStack(spacing: 6) {
            if showsAvatar { avatar }
            identityText(name, subtitle: subtitle)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: subtitle.map { "\(name), \($0)" } ?? name))
        .accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("conversation-contact-identity")
        if let onIdentityTap {
            Button(action: onIdentityTap) {
                block
                    .frame(minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        } else {
            block
        }
    }
    private func streakTriggerButton(_ name: String) -> some View {
        Button {
            explaining = true
        } label: {
            mark
                .frame(minWidth: 45, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: name))
        .accessibilityValue(label)
        .accessibilityHint(meaning)
        .accessibilityIdentifier("streak-explanation")
    }
    @ViewBuilder private func headerContent(_ name: String) -> some View {
        let hasCompact = compactHeaderSubtitle != nil && compactHeaderSubtitle != headerSubtitle
        if count >= 2 {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 4) {
                    identityBlock(name, showsAvatar: avatar != nil, subtitle: headerSubtitle)
                    streakTriggerButton(name)
                }.fixedSize(horizontal: true, vertical: false)
                if avatar != nil {
                    HStack(spacing: 4) {
                        identityBlock(name, showsAvatar: false, subtitle: headerSubtitle)
                        streakTriggerButton(name)
                    }.fixedSize(horizontal: true, vertical: false)
                }
                if hasCompact {
                    HStack(spacing: 4) {
                        identityBlock(name, showsAvatar: false, subtitle: compactHeaderSubtitle)
                        streakTriggerButton(name)
                    }.fixedSize(horizontal: true, vertical: false)
                }
                GeometryReader { available in
                    if available.size.width >= 92, onIdentityTap != nil {
                        HStack(spacing: 2) {
                            identityBlock(name, showsAvatar: false, subtitle: compactHeaderSubtitle ?? headerSubtitle)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            streakTriggerButton(name)
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                    } else {
                        Button {
                            explaining = true
                        } label: {
                            if available.size.width < 64 {
                                // At the smallest width, keep both the person's
                                // initial and their streak visible on one line.
                                HStack(spacing: 2) {
                                    title(String(name.prefix(1)))
                                    Text(verbatim: number).font(.caption.bold()).monospacedDigit()
                                        .contentTransition(.numericText(value: Double(count)))
                                }
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                            } else {
                                let subtitle = compactHeaderSubtitle ?? headerSubtitle
                                VStack(alignment: .leading, spacing: 1) {
                                    HStack(spacing: 3) {
                                        title(name).allowsTightening(true).minimumScaleFactor(0.85)
                                        Text(verbatim: number).font(.caption.weight(.semibold))
                                            .monospacedDigit()
                                            .contentTransition(.numericText(value: Double(count)))
                                            .foregroundStyle(VipiDesign.accent).fixedSize()
                                    }
                                    if let subtitle, !subtitle.isEmpty {
                                        Text(verbatim: subtitle)
                                            .font(.caption2)
                                            .foregroundStyle(VipiDesign.secondary)
                                            .lineLimit(1)
                                            .allowsTightening(true)
                                            .minimumScaleFactor(0.82)
                                    }
                                }
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.plain)
                        .frame(minWidth: 45, minHeight: 44).contentShape(Rectangle())
                        .accessibilityLabel(Text(verbatim: name)).accessibilityValue(label)
                        .accessibilityHint(meaning)
                        .accessibilityIdentifier("streak-explanation")
                    }
                }
                .frame(minWidth: 45, minHeight: 44)
            }
            .alert(label, isPresented: $explaining) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(verbatim: meaning)
            }
        } else {
            ViewThatFits(in: .horizontal) {
                identityBlock(name, showsAvatar: avatar != nil, subtitle: headerSubtitle)
                    .fixedSize(horizontal: true, vertical: false)
                if avatar != nil {
                    identityBlock(name, showsAvatar: false, subtitle: headerSubtitle)
                        .fixedSize(horizontal: true, vertical: false)
                }
                if hasCompact {
                    identityBlock(name, showsAvatar: false, subtitle: compactHeaderSubtitle)
                        .fixedSize(horizontal: true, vertical: false)
                }
                identityBlock(name, showsAvatar: false, subtitle: compactHeaderSubtitle ?? headerSubtitle)
            }
        }
    }
    var body: some View {
        ZStack {
            if let name = headerName {
                headerContent(name)
            } else if count >= 2 {
                mark
                    .vipiBadgePopTransition()
            }
        }
        .animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (headerName == nil
                    ? (count >= 2 ? VipiMotion.bouncyMicro : VipiMotion.exitFast)
                    : VipiMotion.inkCrossfade),
            value: count >= 2
        )
    }
}
