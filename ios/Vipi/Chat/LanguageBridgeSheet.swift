import SwiftUI
import VipiCore

/// Formatting and visual presentation for 1:1 Language Bridge and Group language tags.
enum PeerLearningCopy {
    static func modeTitle(_ mode: LearningContextMode) -> String {
        switch mode {
        case .shallow: String(localized: "Shallow")
        case .deep: String(localized: "Deep")
        }
    }

    static func directSubtitle(
        myKnown: String,
        myPractice: String,
        peerContext: PeerLearningContext?,
        compact: Bool = false
    ) -> String? {
        guard let practice = peerContext?.practice else { return nil }
        let relation = LanguageBridgePolicy.relation(myKnown: myKnown, myPractice: myPractice, peer: peerContext)
        let practiceName = VipiLanguage.named(practice).localizedName
        let practiceCode = LanguageBridgePolicy.shortCode(practice)
        let modeSuffix = peerContext?.mode.map { " · " + modeTitle($0) } ?? ""
        if relation == .tandem {
            let pair = "\(LanguageBridgePolicy.shortCode(myKnown)) ⇄ \(LanguageBridgePolicy.shortCode(myPractice))"
            return compact ? pair : String(localized: "\(pair) · Learning \(practiceName)")
        }
        if compact {
            return practiceCode + modeSuffix
        }
        return String(localized: "Learning \(practiceName)\(modeSuffix)")
    }

    static func memberPracticingTag(_ context: PeerLearningContext?) -> String? {
        guard let practice = context?.practice else { return nil }
        let name = VipiLanguage.named(practice).localizedName
        let modeSuffix = context?.mode.map { " · " + modeTitle($0) } ?? ""
        return String(localized: "Practicing \(name)\(modeSuffix)")
    }

    static func groupHeaderSubtitle(memberCount: Int, languageCount: Int, compact: Bool = false) -> String? {
        guard memberCount > 0 else { return nil }
        let peopleText =
            memberCount == 1
            ? String(localized: "1 person")
            : String(localized: "\(memberCount) people")
        guard languageCount > 0 else { return peopleText }
        if compact {
            return languageCount == 1
                ? String(localized: "1 language")
                : String(localized: "\(languageCount) languages")
        }
        let languagesText =
            languageCount == 1
            ? String(localized: "1 language")
            : String(localized: "\(languageCount) languages")
        return "\(peopleText) · \(languagesText)"
    }
}

struct LanguageBridgeSheet: View {
    let peerName: String
    let myKnown: String
    let myPractice: String
    let myMode: ImmersionMode
    let peerContext: PeerLearningContext?
    let globalSharingEnabled: Bool
    @Binding var chatSharingEnabled: Bool
    var allowGentleRecasts: Binding<Bool> = .constant(false)
    let onMatchLanguage: (String) -> Void
    var peerTimeZoneID: String? = nil
    var sharedMediaSummary: String? = nil
    var onOpenMediaDrawer: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var myContextMode: LearningContextMode {
        myMode == .fullMessages ? .deep : .shallow
    }

    private var relation: LanguageBridgeRelation {
        LanguageBridgePolicy.relation(myKnown: myKnown, myPractice: myPractice, peer: peerContext)
    }

    private var suggestedMatch: String? {
        LanguageBridgePolicy.suggestedMatchTarget(
            myKnown: myKnown,
            myPractice: myPractice,
            peer: peerContext,
            allowedLanguageCodes: LocalLanguageCatalog.codes
        )
    }

    private var myRouteText: String {
        let knownCode = LanguageBridgePolicy.shortCode(myKnown)
        let practiceCode = LanguageBridgePolicy.shortCode(myPractice)
        return "\(knownCode) → \(practiceCode) · \(PeerLearningCopy.modeTitle(myContextMode))"
    }

    private var peerRouteText: String {
        guard let practice = peerContext?.practice else {
            return String(localized: "Not shared")
        }
        let practiceCode = LanguageBridgePolicy.shortCode(practice)
        let modeText = peerContext?.mode.map { " · " + PeerLearningCopy.modeTitle($0) } ?? ""
        if let known = peerContext?.known {
            return "\(LanguageBridgePolicy.shortCode(known)) → \(practiceCode)\(modeText)"
        }
        return String(localized: "Learning \(practiceCode)\(modeText)")
    }

    private var relationHeading: String {
        switch relation {
        case .tandem: String(localized: "Tandem exchange")
        case .sharedTarget: String(localized: "Practicing together")
        case .oneWay: String(localized: "Different practice languages")
        case .unshared: String(localized: "Private to each phone")
        }
    }

    private var explanationText: String {
        let myPracticeName = VipiLanguage.named(myPractice).localizedName
        guard let peerPractice = peerContext?.practice else {
            return String(
                localized:
                    "\(peerName) hasn’t shared a practice language yet, or is using an older version of Vipi. Messages still translate privately on your device."
            )
        }
        let peerPracticeName = VipiLanguage.named(peerPractice).localizedName
        switch relation {
        case .tandem:
            return String(
                localized:
                    "\(peerName) is learning \(peerPracticeName) while you’re learning \(myPracticeName). Write naturally in your own language—each phone translates privately."
            )
        case .sharedTarget:
            return String(
                localized:
                    "You and \(peerName) are both practicing \(myPracticeName) in this chat. Your reading aids stay private on each device."
            )
        case .oneWay:
            return String(
                localized:
                    "\(peerName) is practicing \(peerPracticeName) while you’re learning \(myPracticeName). Everything adapts locally on each phone without changing the other person’s view."
            )
        case .unshared:
            return ""
        }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 12) {
                            bridgeSide(title: String(localized: "You"), detail: myRouteText, alignment: .leading)
                            Image(systemName: "arrow.left.arrow.right")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.accent)
                                .accessibilityHidden(true)
                            bridgeSide(title: peerName, detail: peerRouteText, alignment: .trailing)
                        }
                        if peerContext?.allowGentleRecasts == true {
                            Text("Open to gentle phrasing tips")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(VipiDesign.accent)
                                .accessibilityIdentifier("language-bridge-peer-recasts-badge")
                        }
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                    )
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("language-bridge-visual")

                    VStack(alignment: .leading, spacing: 6) {
                        Text(relationHeading)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        VipiBrandText(
                            verbatim: explanationText,
                            font: .subheadline,
                            baseFontSize: 15,
                            foregroundColor: VipiDesign.secondary
                        )
                        .fixedSize(horizontal: false, vertical: true)
                    }

                    if let matchCode = suggestedMatch {
                        let matchName = VipiLanguage.named(matchCode).localizedName
                        Button {
                            withVipiAnimation(
                                VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                            ) {
                                onMatchLanguage(matchCode)
                            }
                        } label: {
                            Label(
                                String(localized: "Match \(peerName)’s language (\(matchName))"),
                                systemImage: "arrow.triangle.2.circlepath"
                            )
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(VipiDesign.highlight)
                        .foregroundStyle(VipiDesign.onHighlight)
                        .accessibilityIdentifier("language-bridge-match")
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Toggle(
                            "Share my language in this chat",
                            isOn: Binding(
                                get: { globalSharingEnabled && chatSharingEnabled },
                                set: { chatSharingEnabled = $0 }
                            )
                        )
                        .disabled(!globalSharingEnabled)
                        .accessibilityIdentifier("language-bridge-share-toggle")
                        Text(
                            globalSharingEnabled
                                ? String(
                                    localized:
                                        "Encrypted end-to-end. Turning this off clears your practice language on your next message in this chat."
                                )
                                : String(localized: "Sharing is turned off globally in Privacy settings.")
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)

                        Divider()
                            .padding(.vertical, 4)

                        let effectiveSharing = globalSharingEnabled && chatSharingEnabled
                        Toggle(
                            "Allow gentle phrasing tips",
                            isOn: Binding(
                                get: { effectiveSharing && allowGentleRecasts.wrappedValue },
                                set: { allowGentleRecasts.wrappedValue = $0 }
                            )
                        )
                        .disabled(!effectiveSharing)
                        .accessibilityIdentifier("language-bridge-recasts-toggle")
                        Text(
                            effectiveSharing
                                ? String(
                                    localized:
                                        "Encrypted end-to-end. Off by default. Lets \(peerName) suggest gentler phrasing on your messages in this chat."
                                )
                                : String(
                                    localized: "Turn on language sharing in this chat to allow gentle phrasing tips."
                                )
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(14)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                    )

                    if let peerTimeZoneID {
                        LanguageBridgeLocalTimeCard(peerName: peerName, peerTimeZoneID: peerTimeZoneID)
                    }

                    if let onOpenMediaDrawer {
                        Button(action: onOpenMediaDrawer) {
                            DrawerEntrySummaryCard(
                                title: "Shared media & links",
                                subtitle: sharedMediaSummary
                                    ?? String(localized: "Browse links, photos & voice notes")
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("language-bridge-media-drawer")
                    }
                }
                .padding(20)
            }
            .background(VipiDesign.canvas)
            .navigationTitle("Language bridge")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .accessibilityIdentifier("language-bridge-sheet")
    }

    @ViewBuilder private func bridgeSide(title: String, detail: String, alignment: HorizontalAlignment) -> some View {
        VStack(alignment: alignment, spacing: 3) {
            Text(verbatim: title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .lineLimit(1)
            Text(verbatim: detail)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
                .multilineTextAlignment(alignment == .trailing ? .trailing : .leading)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: alignment == .trailing ? .trailing : .leading)
    }
}

struct ShareLearningLanguageToggle: View {
    let vault: MessageVault
    @Binding var isOn: Bool
    let identifier: String
    var onChanged: (() -> Void)? = nil

    var body: some View {
        Toggle(
            "Share my practice language with friends",
            isOn: Binding(
                get: { isOn },
                set: { value in
                    do {
                        try PeerLearningStore.setGlobalSharing(in: vault, enabled: value)
                        isOn = value
                        onChanged?()
                    } catch {
                        isOn = PeerLearningStore.isGlobalSharingEnabled(in: vault)
                    }
                })
        )
        .accessibilityIdentifier(identifier)
        VipiBrandText(
            "Encrypted end-to-end. Vipi’s servers can’t see what you’re learning.",
            font: .footnote,
            baseFontSize: 13,
            foregroundColor: VipiDesign.secondary
        )
    }
}

struct GroupLanguagesPillStrip: View {
    let summary: GroupLanguageSummary

    var body: some View {
        if summary.hasSharedLanguages {
            VStack(alignment: .leading, spacing: 8) {
                Text("Languages in this group")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(summary.pills) { pill in
                            HStack(spacing: 5) {
                                Text(verbatim: pill.name)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                if pill.count > 1 {
                                    Text(verbatim: "\(pill.count)")
                                        .font(.caption2.weight(.semibold))
                                        .monospacedDigit()
                                        .foregroundStyle(VipiDesign.secondary)
                                }
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(VipiDesign.surface, in: Capsule())
                            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                        }
                    }
                }
            }
            .padding(.vertical, 4)
            .accessibilityIdentifier("group-languages-summary")
        }
    }
}

extension FriendConversationView {
    var peerLearningContext: PeerLearningContext? {
        guard !isMessageRequest, !blocked else { return nil }
        return chat.peerLearningContext(direct: peer)
    }

    var directHeaderSubtitle: String? {
        if isMessageRequest {
            return chat.contacts[peer].map { "@" + $0.username }
        }
        return PeerLearningCopy.directSubtitle(
            myKnown: state.knownLanguage,
            myPractice: languageSelection.target,
            peerContext: peerLearningContext,
            compact: false
        )
    }

    var directCompactHeaderSubtitle: String? {
        guard !isMessageRequest else { return nil }
        return PeerLearningCopy.directSubtitle(
            myKnown: state.knownLanguage,
            myPractice: languageSelection.target,
            peerContext: peerLearningContext,
            compact: true
        )
    }

    func languageBridgeSheetContent(
        sharedMediaSummary: String? = nil,
        onOpenMediaDrawer: (() -> Void)? = nil
    ) -> LanguageBridgeSheet {
        LanguageBridgeSheet(
            peerName: chat.name(peer),
            myKnown: state.knownLanguage,
            myPractice: languageSelection.target,
            myMode: state.immersionMode,
            peerContext: peerLearningContext,
            globalSharingEnabled: chat.isGlobalLearningSharingEnabled(),
            chatSharingEnabled: Binding(
                get: { chat.isChatLearningSharingEnabled(for: conversationRef) },
                set: { chat.setChatLearningSharing($0, for: conversationRef) }
            ),
            allowGentleRecasts: Binding(
                get: { chat.isGentleRecastsAllowed(for: conversationRef) },
                set: { chat.setGentleRecastsAllowed($0, for: conversationRef) }
            ),
            onMatchLanguage: { target in
                languageSelection.select(target)
                ui.bindDownloadCompletion()
                ui.downloadCoordinator.request(
                    languages: [state.knownLanguage, target],
                    source: state.knownLanguage,
                    target: target,
                    sampleTexts: ui.messages.map(\.text)
                )
            },
            peerTimeZoneID: (!isMessageRequest && !blocked) ? chat.peerTimezoneHint(direct: peer)?.tz : nil,
            sharedMediaSummary: sharedMediaSummary,
            onOpenMediaDrawer: canOpenMediaDrawer ? onOpenMediaDrawer : nil
        )
    }
}
