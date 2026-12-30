import SwiftUI
import VipiCore

/// Fast SwiftUI Smart Destination Sheet presented inside the host app when draining a staged
/// `group.co.fallsoft.vipi.share` handoff.
struct ShareDestinationSheet: View {
    let manifest: StagedShareManifest
    let isSignedIn: Bool
    let isGuest: Bool
    let targets: [ShareTargetEntry]
    var personalDisplayName: String? = nil
    let onDismiss: () -> Void
    let onSelect: (ShareTargetEntry, ShareRouteDestination?, ShareEtiquetteMode) -> Void

    @State private var searchText = ""
    @State private var etiquette: ShareEtiquetteMode
    @State private var selectedDestination: ShareRouteDestination?

    init(
        manifest: StagedShareManifest,
        isSignedIn: Bool,
        isGuest: Bool,
        targets: [ShareTargetEntry],
        personalDisplayName: String? = nil,
        onDismiss: @escaping () -> Void,
        onSelect: @escaping (ShareTargetEntry, ShareRouteDestination?, ShareEtiquetteMode) -> Void
    ) {
        self.manifest = manifest
        self.isSignedIn = isSignedIn
        self.isGuest = isGuest
        self.targets = targets
        self.personalDisplayName = personalDisplayName
        self.onDismiss = onDismiss
        self.onSelect = onSelect
        _etiquette = State(initialValue: manifest.etiquette)
        _selectedDestination = State(initialValue: manifest.destination)
    }

    private var routing: ShareRoutingResult {
        ShareTargetCore.routeShare(
            items: manifest.items.map(\.descriptor),
            isGuest: isGuest,
            isSignedIn: isSignedIn
        )
    }

    private var activeDestination: ShareRouteDestination? {
        selectedDestination ?? manifest.destination ?? routing.primaryDestination
    }

    private var filteredTargets: [ShareTargetEntry] {
        let me = ShareTargetEntry(
            id: "me",
            displayName: PersonalFloorLabel.resolve(displayName: personalDisplayName),
            handle: nil,
            isGroup: false,
            isMe: true
        )
        var base = [me] + targets.filter { !$0.isMe }
        if let preselected = manifest.selectedTargetID,
            let idx = base.firstIndex(where: { $0.id.caseInsensitiveCompare(preselected) == .orderedSame })
        {
            let picked = base.remove(at: idx)
            base.insert(picked, at: 0)
        }
        guard !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return base }
        return base.filter {
            $0.displayName.localizedCaseInsensitiveContains(searchText)
                || ($0.handle?.localizedCaseInsensitiveContains(searchText) == true)
        }
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                contentBody
                Spacer()
            }
            .padding(20)
            .navigationTitle("Share to Vipi")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onDismiss)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    @ViewBuilder private var contentBody: some View {
        if routing.rejectedReason == "signed_out" {
            VipiBrandText(
                "Sign in to Vipi to share items.",
                font: .subheadline,
                baseFontSize: 15
            )
        } else if routing.rejectedReason == "guest_media_not_allowed" {
            Text("Create your account to share files or media.")
                .font(.subheadline)
        } else if routing.rejectedReason == "file_too_large" {
            Text("Files must be 32 MB or smaller.")
                .font(.subheadline)
        } else if manifest.items.isEmpty {
            VipiBrandText(
                "This file type can’t be shared to Vipi.",
                font: .subheadline,
                baseFontSize: 15
            )
        } else {
            if routing.truncatedCount > 0 {
                Text("Only the first 10 items were included.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            destinationChips
            etiquettePicker
            TextField("Search contacts or groups", text: $searchText)
                .textFieldStyle(.roundedBorder)
            targetList
        }
    }

    private var destinationChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(routing.availableDestinations, id: \.self) { dest in
                    let isSelected = activeDestination == dest
                    Button(Self.destinationLabel(dest)) {
                        selectedDestination = dest
                    }
                    .buttonStyle(.bordered)
                    .tint(isSelected ? .accentColor : .secondary)
                }
            }
        }
    }

    private var etiquettePicker: some View {
        Picker("Delivery", selection: $etiquette) {
            Text("Send now").tag(ShareEtiquetteMode.sendNow)
            Text("Quietly").tag(ShareEtiquetteMode.sendQuietly)
            Text("Next open").tag(ShareEtiquetteMode.nextOpenWindow)
        }
        .pickerStyle(.segmented)
    }

    private var targetList: some View {
        List(filteredTargets) { target in
            let isPreselected =
                manifest.selectedTargetID.map { $0.caseInsensitiveCompare(target.id) == .orderedSame } == true
            Button {
                onSelect(target, activeDestination, etiquette)
            } label: {
                HStack {
                    Text(target.displayName)
                    if let handle = target.handle {
                        Text("@\(handle)")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    if isPreselected {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(.tint)
                            .accessibilityLabel("Selected")
                    }
                }
            }
        }
        .listStyle(.plain)
    }

    private static func destinationLabel(_ destination: ShareRouteDestination) -> LocalizedStringKey {
        switch destination {
        case .immersionBrowser: "Open in Browser"
        case .translateGrammar: "Translate / Grammar"
        case .ocrPhoto: "Read Text (OCR)"
        case .chatMedia: "Send media"
        case .voiceMessage: "Send voice note"
        case .customSoundCandidate: "Use as sound"
        case .wayfind: "Wayfind"
        case .encryptedFile: "Send encrypted file"
        case .importHistory: "Import backup"
        case .importAvatarPack: "Import avatar pack"
        }
    }
}
