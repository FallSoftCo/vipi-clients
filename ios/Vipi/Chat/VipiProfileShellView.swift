import SwiftUI
import UIKit
import VipiCore

/// Shared living-profile data model rendered identically for BOTH `VipiProfileShellMode.self`
/// (Floor `-1` `"Me"`) and `VipiProfileShellMode.contact` (1:1 conversation header sheet).
/// Any future `"Me"` feature added here automatically appears on contacts whenever shared.
struct VipiLivingProfileData: Equatable, Sendable {
    let id: UUID
    let displayName: String
    let username: String?
    var isGuest: Bool = false
    var placeId: String? = nil
    var localMinuteOfDay: Int = 540
    var placeLabel: String? = nil
    var rhythmLabel: String? = nil
    var localTimeLabel: String? = nil
    var languagesSummary: String? = nil
}

/// Footer actions unique to Floor `-1` `"Me"` (`.self`).
@MainActor
struct VipiProfileSelfActions {
    var onEditDisplayName: @MainActor @Sendable () -> Void = {}
    var onOpenYourLook: () -> Void = {}
    var onOpenRhythmWizard: () -> Void = {}
    var onOpenAloneTime: () -> Void = {}
    var onOpenSettings: () -> Void = {}
}

/// Footer actions unique to 1:1 Contact profile (`.contact`).
@MainActor
struct VipiProfileContactActions {
    var isBlocked: Bool = false
    var isMessageRequest: Bool = false
    var youKnown: String = "en"
    var youPractice: String = "es"
    var peerContext: PeerLearningContext? = nil
    var globalSharingEnabled: Bool = true
    var chatSharingEnabled: Bool = true
    var sharedMediaSummary: String? = nil
    var onCall: (() -> Void)? = nil
    var onAskCallBack: (() -> Void)? = nil
    var onSearch: (() -> Void)? = nil
    var onCustomSound: (() -> Void)? = nil
    var onOpenMediaDrawer: (() -> Void)? = nil
    var onOpenLanguageBridge: (() -> Void)? = nil
    var onMatchLanguage: ((String) -> Void)? = nil
    var onToggleChatSharing: (Bool) -> Void = { _ in }
    var onVerifyEncryption: () -> Void = {}
    var onReport: () -> Void = {}
    var onToggleBlock: () -> Void = {}
    var onDeleteChat: () -> Void = {}
}

/// Mode discriminator for the single unified `VipiProfileShellView`.
enum VipiProfileShellMode {
    case `self`(profile: VipiLivingProfileData, actions: VipiProfileSelfActions)
    case contact(profile: VipiLivingProfileData, actions: VipiProfileContactActions)
}

/// Shared Core hero + identity + Living Profile modules reused verbatim by BOTH Floor `-1` `"Me"`
/// and 1:1 Contact profile sheets.
struct VipiProfileShellHeaderCore<AvatarHero: View>: View {
    let profile: VipiLivingProfileData
    let editableDisplayName: Bool
    var onEditDisplayName: (@MainActor @Sendable () -> Void)? = nil
    @ViewBuilder var avatarHero: () -> AvatarHero
    @Environment(\.colorScheme) private var colorScheme
    @State private var copiedHandle = false

    private var editorialMetaLine: String? {
        let parts = [profile.placeLabel, profile.localTimeLabel, profile.rhythmLabel, profile.languagesSummary]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var resolvedPlaceId: String {
        if let placeId = profile.placeId?.trimmingCharacters(in: .whitespacesAndNewlines), !placeId.isEmpty {
            return placeId
        }
        return "us/ny/nyc/brooklyn/williamsburg"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .bottom) {
                LivingHorizonCanvas(
                    state: LivingHorizonUiState(
                        expandFraction: 1.0,
                        fullFillHeightPt: 152,
                        localMinuteOfDay: min(max(profile.localMinuteOfDay, 0), 1439),
                        showInSpaceBroadcastStrip: false,
                        placeId: resolvedPlaceId,
                        forcePlaceScene: true
                    ),
                    actions: LivingHorizonActions(),
                    reduceMotionOverride: true
                )
                LinearGradient(
                    colors: [
                        .clear,
                        .clear,
                        VipiDesign.canvas.opacity(0.92)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
            .frame(height: 152)
            .clipped()

            VStack(alignment: .leading, spacing: 4) {
                avatarHero()
                    .frame(width: 72, height: 72)
                    .background(VipiDesign.surface, in: Circle())
                    .overlay(Circle().stroke(VipiDesign.canvas, lineWidth: 3))
                    .overlay(Circle().stroke(VipiDesign.outline, lineWidth: 0.75))
                    .clipShape(Circle())
                    .offset(y: -34)
                    .padding(.bottom, -28)

                if editableDisplayName, let onEditDisplayName {
                    Button {
                        VipiHaptics.selectionChanged()
                        onEditDisplayName()
                    } label: {
                        HStack(spacing: 7) {
                            Text(profile.displayName)
                                .font(.system(size: 26, weight: .bold, design: .serif))
                                .foregroundStyle(VipiDesign.ink)
                                .lineLimit(2)
                            Image(systemName: "pencil")
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("Edit display name"))
                    .accessibilityIdentifier("profile-shell-display-name-edit")
                } else {
                    Text(profile.displayName)
                        .font(.system(size: 26, weight: .bold, design: .serif))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(2)
                        .accessibilityIdentifier("profile-shell-display-name")
                }

                HStack(spacing: 8) {
                    if let username = profile.username, !username.isEmpty {
                        let clean = username.hasPrefix("@") ? username : "@" + username
                        Button {
                            UIPasteboard.general.string = clean
                            VipiHaptics.selectionChanged()
                            copiedHandle = true
                            Task { @MainActor in
                                try? await Task.sleep(for: .seconds(1.6))
                                copiedHandle = false
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text(verbatim: copiedHandle ? String(localized: "Copied") : clean)
                                    .font(.subheadline)
                                    .foregroundStyle(VipiDesign.secondary)
                                Image(systemName: copiedHandle ? "checkmark" : "doc.on.doc")
                                    .font(.caption2)
                                    .foregroundStyle(VipiDesign.secondary.opacity(0.8))
                            }
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("profile-shell-handle")
                    }

                    if profile.isGuest {
                        Text("· Guest")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .accessibilityIdentifier("profile-shell-guest-badge")
                    }
                }

                if let metaLine = editorialMetaLine {
                    Text(verbatim: metaLine)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                        .padding(.top, 2)
                        .accessibilityIdentifier("profile-shell-living-modules")
                }
            }
            .padding(.horizontal, 20)
        }
    }
}

/// Unified `VipiProfileShellView` used for BOTH Floor `-1` `"Me"` (`.self`) and 1:1 Contact
/// profiles (`.contact`).
struct VipiProfileShellView<AvatarHero: View>: View {
    let mode: VipiProfileShellMode
    @ViewBuilder var avatarHero: () -> AvatarHero

    var body: some View {
        switch mode {
        case .self(let profile, let actions):
            VStack(alignment: .leading, spacing: 12) {
                VipiProfileShellHeaderCore(
                    profile: profile,
                    editableDisplayName: true,
                    onEditDisplayName: actions.onEditDisplayName,
                    avatarHero: avatarHero
                )
                selfFooterLinks(actions)
            }
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("vipi-profile-shell-self")

        case .contact(let profile, let actions):
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VipiProfileShellHeaderCore(
                        profile: profile,
                        editableDisplayName: false,
                        avatarHero: avatarHero
                    )
                    contactFooterSections(profile: profile, actions: actions)
                }
                .padding(.bottom, 28)
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("vipi-profile-shell-contact")
            }
            .background(VipiDesign.canvas)
        }
    }

    private func selfFooterLinks(_ actions: VipiProfileSelfActions) -> some View {
        HStack(spacing: 8) {
            selfChip(title: "Your look", systemImage: "paintbrush", action: actions.onOpenYourLook)
            selfChip(title: "Alone Time", systemImage: "moon", action: actions.onOpenAloneTime)
            selfChip(title: "Settings", systemImage: "gearshape", action: actions.onOpenSettings)
        }
        .padding(.horizontal, 20)
    }

    private func selfChip(
        title: LocalizedStringKey, systemImage: String, action: @escaping () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            Label(title, systemImage: systemImage)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(VipiDesign.outline.opacity(0.7), lineWidth: 0.75)
                )
        }
        .buttonStyle(.plain)
    }

    private func contactFooterSections(
        profile: VipiLivingProfileData,
        actions: VipiProfileContactActions
    ) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            if !actions.isBlocked && !actions.isMessageRequest {
                HStack(spacing: 8) {
                    if let onCall = actions.onCall {
                        quickActionTile(title: "Call", systemImage: "phone", action: onCall)
                    }
                    if let onAskCallBack = actions.onAskCallBack {
                        quickActionTile(title: "Call back", systemImage: "phone.arrow.down.left", action: onAskCallBack)
                    }
                    if let onSearch = actions.onSearch {
                        quickActionTile(title: "Search", systemImage: "magnifyingglass", action: onSearch)
                    }
                    if let onCustomSound = actions.onCustomSound {
                        quickActionTile(title: "Sound", systemImage: "bell.badge", action: onCustomSound)
                    }
                }
                .accessibilityIdentifier("contact-profile-quick-actions")
            }

            if !actions.isBlocked && !actions.isMessageRequest, let onOpenMedia = actions.onOpenMediaDrawer {
                Button(action: onOpenMedia) {
                    DrawerEntrySummaryCard(
                        title: "Shared media & links",
                        subtitle: actions.sharedMediaSummary
                            ?? String(localized: "Browse links, photos & voice notes")
                    )
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("contact-profile-media-drawer")
            }

            if !actions.isBlocked && !actions.isMessageRequest {
                let relation = LanguageBridgePolicy.relation(
                    myKnown: actions.youKnown, myPractice: actions.youPractice, peer: actions.peerContext)
                let suggestedMatch = LanguageBridgePolicy.suggestedMatchTarget(
                    myKnown: actions.youKnown, myPractice: actions.youPractice, peer: actions.peerContext,
                    allowedLanguageCodes: LocalLanguageCatalog.codes)
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: relation == .tandem ? "arrow.left.arrow.right" : "globe")
                            .foregroundStyle(VipiDesign.accent)
                        Text("Language bridge")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        Spacer()
                        if actions.onOpenLanguageBridge != nil {
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    let peerSummary: String = {
                        if let known = actions.peerContext?.known,
                            let practice = actions.peerContext?.practice
                        {
                            let knownCode = LanguageBridgePolicy.shortCode(known)
                            let practiceCode = LanguageBridgePolicy.shortCode(practice)
                            return "\(profile.displayName): \(knownCode) → \(practiceCode)"
                        }
                        if let practice = actions.peerContext?.practice {
                            return "Practicing \(VipiLanguage.named(practice).localizedName)"
                        }
                        return String(localized: "Language not shared yet")
                    }()
                    Text(
                        verbatim:
                            "You: \(LanguageBridgePolicy.shortCode(actions.youKnown)) → \(LanguageBridgePolicy.shortCode(actions.youPractice))  ·  \(peerSummary)"
                    )
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    if let matchCode = suggestedMatch, let onMatch = actions.onMatchLanguage {
                        let matchName = VipiLanguage.named(matchCode).localizedName
                        Button {
                            onMatch(matchCode)
                        } label: {
                            Text(String(localized: "Match \(profile.displayName)’s language (\(matchName))"))
                                .font(.subheadline.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 40)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(VipiDesign.highlight)
                        .foregroundStyle(VipiDesign.onHighlight)
                    }
                }
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .overlay(
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(VipiDesign.outline.opacity(0.7), lineWidth: 0.75)
                )
                .contentShape(Rectangle())
                .onTapGesture {
                    actions.onOpenLanguageBridge?()
                }
                .accessibilityIdentifier("contact-profile-language-bridge")
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Privacy & Safety")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .padding(.horizontal, 4)

                VStack(spacing: 0) {
                    if !actions.isBlocked && !actions.isMessageRequest {
                        Toggle(
                            "Share my language in this chat",
                            isOn: Binding(
                                get: { actions.globalSharingEnabled && actions.chatSharingEnabled },
                                set: { actions.onToggleChatSharing($0) }
                            )
                        )
                        .tint(VipiDesign.accent)
                        .disabled(!actions.globalSharingEnabled)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .accessibilityIdentifier("contact-profile-share-language-toggle")
                        Divider().padding(.leading, 16)
                    }
                    safetyRow(
                        title: "Verify encryption", systemImage: "lock.shield",
                        destructive: false, action: actions.onVerifyEncryption,
                        identifier: "contact-profile-verify-encryption")
                    Divider().padding(.leading, 16)
                    safetyRow(
                        title: "Report", systemImage: "flag",
                        destructive: false, action: actions.onReport,
                        identifier: "contact-profile-report")
                    Divider().padding(.leading, 16)
                    safetyRow(
                        title: actions.isBlocked ? "Unblock" : "Block",
                        systemImage: "hand.raised",
                        destructive: !actions.isBlocked,
                        action: actions.onToggleBlock,
                        identifier: "contact-profile-block")
                    Divider().padding(.leading, 16)
                    safetyRow(
                        title: "Delete chat", systemImage: "trash",
                        destructive: true, action: actions.onDeleteChat,
                        identifier: "contact-profile-delete-chat")
                }
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .overlay(
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(VipiDesign.outline.opacity(0.7), lineWidth: 0.75)
                )
            }
            .accessibilityIdentifier("contact-profile-privacy-safety")
        }
        .padding(.horizontal, 20)
    }

    private func quickActionTile(
        title: LocalizedStringKey, systemImage: String, action: @escaping () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            VStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.body.weight(.medium))
                    .foregroundStyle(VipiDesign.accent)
                Text(title)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, minHeight: 62)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(VipiDesign.outline.opacity(0.7), lineWidth: 0.75)
            )
        }
        .buttonStyle(.plain)
    }

    private func safetyRow(
        title: LocalizedStringKey, systemImage: String, destructive: Bool,
        action: @escaping () -> Void, identifier: String
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .frame(width: 20)
                Text(title)
                Spacer()
            }
            .font(.body)
            .foregroundStyle(destructive ? VipiDesign.destructiveText : VipiDesign.ink)
            .padding(.horizontal, 16)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}
