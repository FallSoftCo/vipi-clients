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
    var biome: HorizonWorldBiome = .suburbanNeighborhood
    var isNight: Bool = false
    var placeLabel: String? = nil
    var rhythmLabel: String? = nil
    var localTimeLabel: String? = nil
    var languagesSummary: String? = nil
}

/// Footer actions unique to Floor `-1` `"Me"` (`.self`).
struct VipiProfileSelfActions: Sendable {
    var onEditDisplayName: @MainActor @Sendable () -> Void = {}
    var onOpenYourLook: @MainActor @Sendable () -> Void = {}
    var onOpenRhythmWizard: @MainActor @Sendable () -> Void = {}
    var onOpenAloneTime: @MainActor @Sendable () -> Void = {}
    var onOpenSettings: @MainActor @Sendable () -> Void = {}
}

/// Footer actions unique to 1:1 Contact profile (`.contact`).
struct VipiProfileContactActions: Sendable {
    var isBlocked: Bool = false
    var isMessageRequest: Bool = false
    var youKnown: String = "en"
    var youPractice: String = "es"
    var peerContext: PeerLearningContext? = nil
    var globalSharingEnabled: Bool = true
    var chatSharingEnabled: Bool = true
    var sharedMediaSummary: String? = nil
    var onCall: (@MainActor @Sendable () -> Void)? = nil
    var onAskCallBack: (@MainActor @Sendable () -> Void)? = nil
    var onSearch: (@MainActor @Sendable () -> Void)? = nil
    var onCustomSound: (@MainActor @Sendable () -> Void)? = nil
    var onOpenMediaDrawer: (@MainActor @Sendable () -> Void)? = nil
    var onOpenLanguageBridge: (@MainActor @Sendable () -> Void)? = nil
    var onMatchLanguage: (@MainActor @Sendable (String) -> Void)? = nil
    var onToggleChatSharing: @MainActor @Sendable (Bool) -> Void = { _ in }
    var onVerifyEncryption: @MainActor @Sendable () -> Void = {}
    var onReport: @MainActor @Sendable () -> Void = {}
    var onToggleBlock: @MainActor @Sendable () -> Void = {}
    var onDeleteChat: @MainActor @Sendable () -> Void = {}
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
    var onEditDisplayName: (@MainActor () -> Void)? = nil
    @ViewBuilder var avatarHero: () -> AvatarHero
    @Environment(\.colorScheme) private var colorScheme
    @State private var copiedHandle = false

    private var livingModules: [(symbol: String, text: String)] {
        var items: [(String, String)] = []
        if let place = profile.placeLabel, !place.isEmpty {
            items.append(("mappin.and.ellipse", place))
        }
        if let rhythm = profile.rhythmLabel, !rhythm.isEmpty {
            items.append(("clock", rhythm))
        }
        if let languages = profile.languagesSummary, !languages.isEmpty {
            items.append(("globe", languages))
        }
        return items
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .bottom) {
                Canvas { context, size in
                    HorizonBiomeArtwork.drawBackdrop(
                        profile.biome,
                        groundY: size.height * 0.80,
                        isNight: profile.isNight,
                        in: &context,
                        size: size
                    )
                }
                LinearGradient(
                    colors: [
                        .clear,
                        .black.opacity(colorScheme == .dark ? 0.25 : 0.08),
                        VipiDesign.canvas.opacity(0.94)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
            .frame(height: 116)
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
                        Text("Guest")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(VipiDesign.surface, in: Capsule())
                            .overlay(Capsule().stroke(VipiDesign.outline, lineWidth: 0.75))
                            .accessibilityIdentifier("profile-shell-guest-badge")
                    }

                    if let localTime = profile.localTimeLabel, !localTime.isEmpty {
                        HStack(spacing: 4) {
                            Image(systemName: "clock")
                                .font(.caption2)
                                .foregroundStyle(VipiDesign.accent)
                            Text(verbatim: localTime)
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(VipiDesign.surface, in: Capsule())
                        .accessibilityIdentifier("profile-shell-local-time")
                    }
                }

                if !livingModules.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(livingModules, id: \.text) { item in
                                HStack(spacing: 5) {
                                    Image(systemName: item.symbol)
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(VipiDesign.accent)
                                    Text(verbatim: item.text)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(VipiDesign.ink)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12)
                                        .stroke(VipiDesign.outline.opacity(0.7), lineWidth: 0.75)
                                )
                            }
                        }
                    }
                    .padding(.top, 8)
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
            }
            .background(VipiDesign.canvas)
            .accessibilityIdentifier("vipi-profile-shell-contact")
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
        title: LocalizedStringKey, systemImage: String, action: @escaping @MainActor () -> Void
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
                    let peerSummary =
                        actions.peerContext?.practice.map { VipiLanguage.named($0).localizedName }
                        ?? String(localized: "Not shared")
                    Text(
                        verbatim:
                            "\(LanguageBridgePolicy.shortCode(actions.youKnown)) → \(LanguageBridgePolicy.shortCode(actions.youPractice))  ·  \(peerSummary)"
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
                        .buttonStyle(.borderedTinted)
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
        title: LocalizedStringKey, systemImage: String, action: @escaping @MainActor () -> Void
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
        action: @escaping @MainActor () -> Void, identifier: String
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
