import SwiftUI

enum MamboOnboardingCopy {
    static let homeURL = "https://mambovipi.app"
    static var shareMessage: String {
        String(localized: "Try Vipi—learn a language in the chats you already have.") + "\n" + homeURL
    }
}

private enum MamboPage: Int, CaseIterable {
    case name, languages, shallow, deep, listen, invite, privacy
}

private enum MamboLanguagePicker: String, Identifiable {
    case known, target
    var id: String { rawValue }
}

#if DEBUG
/// Store-capture entry point. Release builds begin at the welcome page.
private enum MamboOnboardingCaptureState {
    private static func argument(_ name: String) -> String? {
        let args = ProcessInfo.processInfo.arguments
        guard let index = args.firstIndex(of: name), args.indices.contains(index + 1) else { return nil }
        return args[index + 1]
    }
    static var page: Int {
        guard let value = argument("-vipi-mambo-page").flatMap(Int.init),
            (1...MamboPage.allCases.count).contains(value)
        else { return 0 }
        return value - 1
    }
}
#endif

/// The example follows the selected pair while its translation models download.
struct OnboardingView: View {
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    #if DEBUG
    @State private var page = MamboOnboardingCaptureState.page
    #else
    @State private var page = MamboPage.name.rawValue
    #endif
    @State private var picker: MamboLanguagePicker?
    @State private var pendingLanguageSelection = false
    @State private var accountSheet = false
    @State private var outgoingInvite: InviteDraft?
    @State private var creatingInvite = false
    @State private var inviteFailed = false

    private var pair: TranslationPair { .init(source: state.knownLanguage, target: state.targetLanguage) }
    private var current: MamboPage { MamboPage(rawValue: page) ?? .name }
    private var sceneMode: ImmersionMode { current == .deep || current == .listen ? .fullMessages : .incremental }

    var body: some View {
        ZStack {
            ConversationWaterScene(mode: sceneMode, motionEnabled: state.animateConversationBackground)
                .ignoresSafeArea()
                .accessibilityIdentifier("mambo-background")
            VStack(spacing: 0) {
                header
                Group {
                    switch current {
                    case .name: namePage
                    case .languages: languagesPage
                    case .shallow:
                        demoPage(
                            title: "Shallow immersion", detail: "Shows one new word per message.",
                            mode: .incremental)
                    case .deep:
                        demoPage(
                            title: "Deep immersion",
                            detail: "Shows the full message in \(VipiLanguage.named(pair.target).localizedName).",
                            mode: .fullMessages)
                    case .listen: listenPage
                    case .invite: invitePage
                    case .privacy: privacyPage
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .id(current)
            }
        }
        .onChange(of: state.invitations.pending?.id, initial: true) { _, invite in
            if invite != nil { picker = nil; page = MamboPage.name.rawValue }
        }
        .sheet(item: $picker, onDismiss: applyLanguageSelection) { kind in languageSheet(kind) }
        .sheet(isPresented: $accountSheet) {
            OnboardingAccountSheet(continueWithoutAccount: { state.continueWithoutAccount() })
        }

    }

    private var header: some View {
        HStack(spacing: 10) {
            if current != .name {
                Button {
                    goBack()
                } label: {
                    Image(systemName: "chevron.left").font(.body.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Back")
                .accessibilityIdentifier("mambo-back")
            }
            VipiMark(size: 46, accessibleName: "Vipi")
            Spacer(minLength: 8)
            Text("\(page + 1) of \(MamboPage.allCases.count)")
                .font(.footnote.weight(.medium)).foregroundStyle(VipiDesign.secondary)
                .accessibilityLabel("Step \(page + 1) of \(MamboPage.allCases.count)")
                .accessibilityIdentifier("mambo-step")
        }
        .padding(.horizontal, 20).padding(.top, 8).frame(minHeight: 52)
    }

    private var namePage: some View {
        fullPage {
            Spacer(minLength: 36)
            onboardingCopy(
                "Mambo Vipi", "A Swahili greeting meaning “What’s up?” It’s where our name comes from.",
                titleIdentifier: "mambo-name-title")
            if let notice = state.invitations.notice { Text(notice) }
            if state.invitationUsername != nil || state.invitations.pending != nil {
                if let username = state.invitationUsername {
                    PendingFriendInvitation(username: username)
                } else {
                    Text("Your invitation is ready. Sign in to open your conversation.")
                    Button("Dismiss invitation") { state.invitations.cancel() }
                }
                Spacer(minLength: 16)
                PrimaryButton(title: "Sign in") { accountSheet = true }
                    .accessibilityIdentifier("mambo-invitation-sign-in")
                Button("Continue") { advance() }
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .accessibilityIdentifier("mambo-continue")
            } else {
                Spacer(minLength: 36)
                PrimaryButton(title: "Continue") { advance() }
                    .accessibilityIdentifier("mambo-continue")
            }
        }
    }

    private var languagesPage: some View {
        fullPage {
            onboardingCopy(
                "Your languages",
                "Choose what you speak and what you want to learn. Vipi will download your languages for chat.",
                titleIdentifier: "mambo-languages-title")
            VStack(alignment: .leading, spacing: 18) {
                languageField("I speak", code: state.knownLanguage, identifier: "mambo-known-language") {
                    picker = .known
                }
                languageField("I’m learning", code: state.targetLanguage, identifier: "mambo-target-language") {
                    picker = .target
                }
            }
            downloadStatus
            Spacer(minLength: 20)
            PrimaryButton(title: "Continue") {
                beginLanguageDownload()
                advance()
            }
            .accessibilityIdentifier("mambo-continue")
        }
    }

    private var listenPage: some View {
        chatPage {
            onboardingCopy("Hear it", nil, titleIdentifier: "mambo-listen-title")
            BundledImmersionPreview(pair: pair, mode: .fullMessages)
            downloadStatus
            Spacer(minLength: 20)
            PrimaryButton(title: "Continue") { advance() }
                .accessibilityIdentifier("mambo-continue")
        }
    }

    private func demoPage(title: LocalizedStringKey, detail: LocalizedStringKey, mode: ImmersionMode) -> some View {
        chatPage {
            onboardingCopy(
                title, detail, titleIdentifier: mode == .fullMessages ? "mambo-deep-title" : "mambo-shallow-title")
            BundledImmersionPreview(pair: pair, mode: mode)
            downloadStatus
            Spacer(minLength: 20)
            PrimaryButton(title: "Continue") { advance() }
                .accessibilityIdentifier("mambo-continue")
        }
    }

    @ViewBuilder private var downloadStatus: some View {
        if state.onboardingDownloadPair == pair {
            let preparation = state.onboardingLanguagePreparation
            let checking = preparation.pair != pair || preparation.availability == .checking
            VStack(alignment: .leading, spacing: 8) {
                Label {
                    Text(checking ? String(localized: "Checking this device…") : preparation.statusText)
                        .fixedSize(horizontal: false, vertical: true)
                } icon: {
                    if checking || preparation.busy {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(
                            systemName: preparation.availability == .installed
                                ? "checkmark.circle" : "arrow.down.circle")
                    }
                }
                .font(.callout)
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityIdentifier("mambo-language-download-status")

                if !checking, let message = preparation.message {
                    Text(message).font(.callout).foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if preparation.availability == .downloadable {
                        Button("Try again") { preparation.prepare() }.frame(minHeight: 44)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
        }
    }

    private func beginLanguageDownload() {
        if state.onboardingDownloadPair != pair { state.onboardingDownloadPair = pair }
    }

    private func applyLanguageSelection() {
        guard pendingLanguageSelection else { return }
        pendingLanguageSelection = false
        beginLanguageDownload()
    }

    private var invitePage: some View {
        fullPage {
            onboardingCopy(
                "Invite a friend",
                "Invite any friend—even if they only text in their own language, Vipi translates their replies on your phone.",
                titleIdentifier: "mambo-invite-title")
            Spacer(minLength: 20)
            Button {
                creatingInvite = true
                inviteFailed = false
                Task {
                    defer { creatingInvite = false }
                    do {
                        let url = try await state.invitations.createDraftLink()
                        outgoingInvite = .make(
                            channel: .share,
                            body: String(
                                localized:
                                    "Chat with me on Vipi—just text in your own language and I’ll read it in my practice language."
                            ) + "\n" + url.absoluteString)
                    } catch let error as ServiceFailure where error.status == 404 || error.status == 503 {
                        outgoingInvite = .make(channel: .share, body: MamboOnboardingCopy.shareMessage)
                    } catch {
                        inviteFailed = true
                    }
                }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "square.and.arrow.up").font(.body.weight(.semibold))
                    Text("Invite a friend").font(.body.weight(.semibold))
                }
                .foregroundStyle(VipiDesign.onHighlight)
                .frame(maxWidth: .infinity, minHeight: 54).contentShape(Rectangle())
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
            }
            .buttonStyle(.plain)
            .disabled(creatingInvite)
            .accessibilityIdentifier("mambo-share")
            .sheet(item: $outgoingInvite) { draft in SystemInviteComposer(draft: draft) }
            if inviteFailed {
                Text("Couldn’t create an invitation. Try again.").font(.footnote)
            }
            Button("Continue") { advance() }
                .font(.body.weight(.medium)).frame(minHeight: 48)
                .accessibilityIdentifier("mambo-invite-continue")
        }
    }

    private var privacyPage: some View {
        fullPage {
            onboardingCopy(
                "Private by default",
                "Every chat—friend or group—is end-to-end encrypted with Signal Protocol. We can’t read them, and we don’t sell your data.",
                titleIdentifier: "mambo-privacy-title")
            Text("Start using a new language today. Questions? Contact us anytime.")
                .font(.body).foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 20)
            PrimaryButton(title: "Start using Vipi") { start() }
                .accessibilityIdentifier("mambo-start")
        }
    }

    private func start() {
        if authentication.session?.userID != nil { state.onboarding = .account } else { accountSheet = true }
    }

    private func advance() {
        guard page + 1 < MamboPage.allCases.count else {
            start()
            return
        }
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { page += 1 }
    }

    private func goBack() {
        guard page > 0 else { return }
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) { page -= 1 }
    }

    private func fullPage<Content: View>(@ViewBuilder content: @escaping () -> Content) -> some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 24) { content() }
                    .padding(.horizontal, 24).padding(.top, 12).padding(.bottom, 20)
                    .frame(minHeight: proxy.size.height, alignment: .top)
                    .frame(maxWidth: 560).frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
    }

    /// Chat examples share the production timeline's 18pt gutters and 644pt
    /// reading width so their bubbles align with real conversations.
    private func chatPage<Content: View>(@ViewBuilder content: @escaping () -> Content) -> some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 24) { content() }
                    .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 20)
                    .frame(minHeight: proxy.size.height, alignment: .top)
                    .frame(maxWidth: 644).frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
    }

    private func onboardingCopy(
        _ title: LocalizedStringKey, _ detail: LocalizedStringKey?,
        titleIdentifier: String
    ) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(title).font(.largeTitle.weight(.bold)).fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader).accessibilityIdentifier(titleIdentifier)
            if let detail {
                Text(detail).font(.body).foregroundStyle(VipiDesign.secondary).lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func languageField(
        _ label: LocalizedStringKey, code: String, identifier: String,
        choose: @escaping () -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.subheadline.weight(.medium)).foregroundStyle(VipiDesign.secondary)
            Button(action: choose) {
                HStack(spacing: 12) {
                    Text(VipiLanguage.named(code).localizedName).foregroundStyle(VipiDesign.ink)
                    Text(verbatim: VipiLanguage.named(code).localName).foregroundStyle(VipiDesign.secondary)
                    Spacer(minLength: 8)
                    Image(systemName: "chevron.down").font(.body.weight(.semibold)).foregroundStyle(
                        VipiDesign.secondary)
                }
                .font(.body).padding(.horizontal, 16).padding(.vertical, 14)
                .frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain).accessibilityLabel(label)
            .accessibilityValue(VipiLanguage.named(code).localizedName)
            .accessibilityIdentifier(identifier)
        }
    }

    private func languageSheet(_ kind: MamboLanguagePicker) -> some View {
        @Bindable var state = state
        let choices =
            kind == .known ? VipiLanguage.initial : VipiLanguage.initial.filter { $0.id != state.knownLanguage }
        let selection =
            kind == .known
            ? Binding(
                get: { state.knownLanguage },
                set: {
                    state.selectKnownLanguage($0)
                    pendingLanguageSelection = state.onboardingDownloadPair != nil
                })
            : Binding(
                get: { state.targetLanguage },
                set: {
                    state.targetLanguage = $0
                    pendingLanguageSelection = true
                })
        return NavigationStack {
            LanguageSelectionView(
                title: kind == .known ? "I speak" : "I’m learning", selection: selection,
                choices: choices, localName: kind == .target,
                practiceSource: kind == .target ? state.knownLanguage : nil
            )
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { picker = nil } } }
        }
    }
}

/// The link carries an unverified username. The signed-in picker still looks
/// up the friend, and opening or dismissing the link never sends a message.
struct PendingFriendInvitation: View {
    let username: String
    @Environment(AppState.self) private var state
    var body: some View {
        HStack {
            Text("Sign in to chat with @\(username).")
                .accessibilityIdentifier("pending-friend-invitation")
            Button {
                if state.invitationUsername == username { state.invitationUsername = nil }
            } label: {
                Image(systemName: "xmark.circle")
                    .font(.body).frame(minWidth: 44, minHeight: 44)
            }
            .accessibilityLabel("Dismiss invitation")
            .accessibilityIdentifier("dismiss-friend-invitation")
        }
    }
}

/// Shared signed-out account action. The wizard and the signed-out inbox use
/// the same explanation and native sign-in entry point.
struct OnboardingAccountSheet: View {
    var continueWithoutAccount: (() -> Void)?
    @Environment(\.dismiss) private var dismiss
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    VipiMark(size: 52, accessibleName: "Vipi")
                    Text("Create an account to chat with friends.")
                        .font(.title.bold()).fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                    Text("Messaging on Vipi is free. Sign in or create an account to invite friends and chat securely.")
                        .font(.body).foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if let error = authentication.errorMessage {
                        Text(error).font(.subheadline).foregroundStyle(VipiDesign.destructive)
                    }
                    PrimaryButton(title: "Sign in", busy: authentication.busy) { authentication.signIn() }
                        .disabled(authentication.busy)
                        .accessibilityIdentifier("mambo-create-account")
                    Button("Not now") {
                        dismiss()
                        continueWithoutAccount?()
                    }
                    .font(.body).foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .accessibilityIdentifier("mambo-not-now")
                    legalLinks
                }
                .padding(26).frame(maxWidth: 560).frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(VipiDesign.canvas)
            .navigationTitle("Account").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .presentationDetents(typeSize.isAccessibilitySize ? [.large] : [.medium, .large])
        .onChange(of: authentication.session?.userID) { _, user in if user != nil { dismiss() } }
    }

    private var legalLinks: some View {
        let layout =
            typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 12)) : AnyLayout(HStackLayout(spacing: 20))
        return layout {
            Link(destination: URL(string: "https://mambovipi.app/terms.html")!) {
                Text("Terms of Service")
                    .frame(minWidth: 48, minHeight: 48)
                    .contentShape(Rectangle())
            }
            Link(destination: URL(string: "https://mambovipi.app/privacy.html")!) {
                Text("Privacy Policy")
                    .frame(minWidth: 48, minHeight: 48)
                    .contentShape(Rectangle())
            }
        }.font(.subheadline)
    }
}
